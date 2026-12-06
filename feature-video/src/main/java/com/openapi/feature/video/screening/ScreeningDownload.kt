package com.openapi.feature.video.screening

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.os.SystemClock
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.openapi.common.net.glide.CoverRequestHeaders
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * 放映场下载中心（用户 2026-12-06 items 10/13：「缺少了下载按钮」「最好能增加下载速度」）。
 *
 * 三类都能下：
 * - 图片（图集全屏）：原图直链，带来源站 Referer；
 * - 音频（声音馆）：mp3 直链；
 * - 视频（电影）：实测片源全是 m3u8。系统 DownloadManager 只会存播放列表本身，
 *   所以这里自己解析 HLS（[parseHlsMedia]）逐段下载、按序拼接成一个 `.ts`/`.mp4`。
 *
 * 进度与速度是真实字节：直链按 Content-Length 算百分比，HLS 按已完成分段数算百分比；
 * 速度取 ~250ms 窗口的字节增量做平滑（[SpeedMeter]）。前台服务保活，退到后台不断。
 *
 * 落盘：Android 10+ 走 MediaStore 公共 Downloads/Screening（相册/文件管理器可见）；
 * Android 9 退到 App 专属外部目录（公共目录需要存储权限，不为此弹权限框）。
 */

internal enum class ScreeningDownloadKind(val fallbackExt: String, val mime: String) {
    IMAGE("jpg", "image/jpeg"),
    AUDIO("mp3", "audio/mpeg"),
    VIDEO("ts", "video/mp2t"),
}

/** 一次下载的对外状态。`id` 用条目地址（同一地址重复点不会并行下两份）。 */
internal data class ScreeningDownloadState(
    val id: String,
    val title: String = "",
    val bytes: Long = 0L,
    /** 直链的 Content-Length；未知为 0。 */
    val totalBytes: Long = 0L,
    val segmentsDone: Int = 0,
    val segmentsTotal: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val done: Boolean = false,
    val failed: String? = null,
    /** 完成的文件地址（MediaStore content://）；打不开的旧系统为 null。 */
    val uri: Uri? = null,
    val mime: String = "application/octet-stream",
)

/** 下载百分比；拿不到可靠分母（直链无长度、还没读到分段列表）时为 null。 */
internal fun downloadPercent(state: ScreeningDownloadState): Int? = when {
    state.segmentsTotal > 0 -> (state.segmentsDone * 100 / state.segmentsTotal).coerceIn(0, 100)
    state.totalBytes > 0 -> ((state.bytes * 100) / state.totalBytes).toInt().coerceIn(0, 100)
    else -> null
}

/** 速度文案：B/s / KB/s / MB/s 一位小数，读起来和系统下载器一致。 */
internal fun formatDownloadSpeed(bytesPerSec: Long): String = when {
    bytesPerSec <= 0L -> ""
    bytesPerSec < 1024L -> "$bytesPerSec B/s"
    bytesPerSec < 1024L * 1024L -> "%.1f KB/s".format(bytesPerSec / 1024.0)
    else -> "%.1f MB/s".format(bytesPerSec / (1024.0 * 1024.0))
}

/**
 * 落盘文件名：标题去掉非法字符，扩展名优先取地址自身的后缀（`.jpg/.mp3/.mkv`），
 * HLS 按解析结果给 `.ts/.mp4`。纯函数，JVM 单测钉住。
 */
internal fun screeningDownloadFileName(title: String, url: String, ext: String): String {
    val safe = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .trim()
        .trim('.', ' ')
        .take(60)
        .ifBlank { "screening" }
    val cleanExt = ext.trim().trimStart('.').lowercase().ifBlank { "bin" }
    return "$safe.$cleanExt"
}

/** 地址自身能认出的扩展名（query 不参与）；认不出用调用方兜底。 */
internal fun screeningDownloadExt(url: String, fallback: String): String {
    val tail = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
    val ext = tail.substringAfterLast('.', "")
    return ext.takeIf {
        it.length in 2..5 && it.all { c -> c.isLetterOrDigit() }
    }?.lowercase() ?: fallback
}

/** 下载中/已完成/失败三态的统一入口（Compose 侧 collectAsState）。 */
internal object ScreeningDownloads {

    private val _states = MutableStateFlow<Map<String, ScreeningDownloadState>>(emptyMap())
    val states: StateFlow<Map<String, ScreeningDownloadState>> = _states.asStateFlow()

    /** 同一 id 正在跑的服务任务；服务进程内共享。 */
    internal val jobs = ConcurrentHashMap<String, Job>()

    fun enqueue(
        context: Context,
        id: String,
        url: String,
        title: String,
        referer: String?,
        kind: ScreeningDownloadKind,
    ) {
        if (url.isBlank()) return
        val existing = _states.value[id]
        if (existing?.done == true || jobs.containsKey(id)) return
        publish(ScreeningDownloadState(id = id, title = title))
        val intent = Intent(context, ScreeningDownloadService::class.java).apply {
            action = ScreeningDownloadService.ACTION_START
            putExtra(ScreeningDownloadService.EXTRA_ID, id)
            putExtra(ScreeningDownloadService.EXTRA_URL, url)
            putExtra(ScreeningDownloadService.EXTRA_TITLE, title)
            putExtra(ScreeningDownloadService.EXTRA_REFERER, referer)
            putExtra(ScreeningDownloadService.EXTRA_KIND, kind.name)
        }
        androidx.core.content.ContextCompat.startForegroundService(context, intent)
    }

    fun cancel(context: Context, id: String) {
        jobs.remove(id)?.cancel()
        _states.update { it - id }
        context.startService(
            Intent(context, ScreeningDownloadService::class.java).apply {
                action = ScreeningDownloadService.ACTION_CANCEL
                putExtra(ScreeningDownloadService.EXTRA_ID, id)
            },
        )
    }

    internal fun publish(state: ScreeningDownloadState) {
        _states.update { it + (state.id to state) }
    }

    internal fun forget(id: String) {
        _states.update { it - id }
    }
}

/**
 * 前台服务：承载下载协程并给用户一条进度通知。
 * 所有下载都跑在服务里，退出放映场/切后台不会中断；全部结束自动收掉前台通知。
 */
class ScreeningDownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                intent.getStringExtra(EXTRA_ID)?.let { ScreeningDownloads.jobs.remove(it)?.cancel() }
                if (ScreeningDownloads.jobs.isEmpty()) stopSelf()
            }
            ACTION_START -> {
                val id = intent.getStringExtra(EXTRA_ID) ?: return START_NOT_STICKY
                if (ScreeningDownloads.jobs.containsKey(id)) return START_NOT_STICKY
                ensureChannel()
                goForeground("正在下载…")
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                val referer = intent.getStringExtra(EXTRA_REFERER)
                val kind = runCatching {
                    ScreeningDownloadKind.valueOf(intent.getStringExtra(EXTRA_KIND) ?: "")
                }.getOrDefault(ScreeningDownloadKind.VIDEO)
                val job = scope.launch {
                    runCatching { perform(id, url, title, referer, kind) }
                        .onFailure { error ->
                            if (error is kotlinx.coroutines.CancellationException) {
                                // 用户取消：状态在 cancel() 里已经清掉，别再落一个「失败」回来。
                                ScreeningDownloads.forget(id)
                            } else {
                                ScreeningDownloads.publish(
                                    ScreeningDownloads.states.value[id]?.copy(
                                        failed = error.message ?: "下载失败",
                                    ) ?: ScreeningDownloadState(
                                        id = id, title = title, failed = error.message ?: "下载失败",
                                    ),
                                )
                            }
                        }
                    ScreeningDownloads.jobs.remove(id)
                    if (ScreeningDownloads.jobs.isEmpty()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
                ScreeningDownloads.jobs[id] = job
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ---- 下载主体 ----

    private suspend fun perform(
        id: String,
        url: String,
        title: String,
        referer: String?,
        kind: ScreeningDownloadKind,
    ) {
        val headers = CoverRequestHeaders.build(this).toMutableMap()
        referer?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }
        val response = get(url, headers)
        response.use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val contentType = resp.header("Content-Type").orEmpty()
            val isHls = hlsIsPlaylist(url) || contentType.contains("mpegurl", ignoreCase = true)
            if (isHls) {
                val playlistText = resp.body?.string() ?: error("播放列表为空")
                downloadHls(id, url, title, headers, playlistText, kind)
            } else {
                downloadDirect(id, url, title, headers, resp, kind)
            }
        }
    }

    private suspend fun downloadDirect(
        id: String,
        url: String,
        title: String,
        headers: Map<String, String>,
        response: Response,
        kind: ScreeningDownloadKind,
    ) {
        val body = response.body ?: error("响应为空")
        val total = body.contentLength().takeIf { it > 0 } ?: 0L
        val ext = screeningDownloadExt(url, kind.fallbackExt)
        val fileName = screeningDownloadFileName(title, url, ext)
        val mime = response.header("Content-Type")?.substringBefore(';')?.trim()
            ?.takeIf { it.startsWith("image/") || it.startsWith("audio/") || it.startsWith("video/") }
            ?: kind.mime
        val sink = createSink(fileName, mime)
        val meter = SpeedMeter()
        var bytes = 0L
        body.byteStream().use { input ->
            sink.stream.use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    bytes += read
                    val speed = meter.sample(bytes)
                    if (speed > 0) publish(id, title, bytes, total, speed)
                }
            }
        }
        val uri = sink.finish()
        ScreeningDownloads.publish(
            ScreeningDownloadState(
                id = id, title = title, bytes = bytes, totalBytes = total,
                done = true, uri = uri, mime = mime,
            ),
        )
    }

    private suspend fun downloadHls(
        id: String,
        url: String,
        title: String,
        headers: Map<String, String>,
        playlistText: String,
        kind: ScreeningDownloadKind,
    ) {
        // 主列表 → 选最高码率；媒体列表直接用。
        val variant = parseHlsMaster(playlistText, url).maxByOrNull { it.bandwidth }
        val mediaUrl: String
        val mediaText: String
        if (variant != null) {
            mediaUrl = variant.url
            mediaText = get(mediaUrl, headers).use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                resp.body?.string() ?: error("播放列表为空")
            }
        } else {
            mediaUrl = url
            mediaText = playlistText
        }
        val playlist = parseHlsMedia(mediaText, mediaUrl)
        if (playlist.segments.isEmpty()) error("播放列表里没有分段")

        val ext = if (playlist.isFragmentedMp4) "mp4" else kind.fallbackExt
        val mime = if (playlist.isFragmentedMp4) "video/mp4" else kind.mime
        val fileName = screeningDownloadFileName(title, url, ext)

        // 分段先落到缓存目录（并发下各自成文件，最后按序拼接，避免乱序写同一个流）。
        val workDir = File(cacheDir, "hls_" + id.hashCode().toUInt()).apply { mkdirs() }
        val keyCache = ConcurrentHashMap<String, ByteArray>()
        val doneBytes = java.util.concurrent.atomic.AtomicLong(0)
        val doneSegments = java.util.concurrent.atomic.AtomicInteger(0)
        val meter = SpeedMeter()
        try {
            val initFile = playlist.initSegment?.let { initUrl ->
                File(workDir, "init").also { file ->
                    downloadSegment(
                        HlsSegment(initUrl, 0.0, key = null, sequence = 0L),
                        headers, keyCache, file,
                    )
                }
            }
            // 4 路并发：每路顺序下自己那一段，减少等待又不给源站压力。
            kotlinx.coroutines.coroutineScope {
                playlist.segments.withIndex().chunked(4).map { chunk ->
                    async(Dispatchers.IO) {
                        for ((index, segment) in chunk) {
                            currentCoroutineContext().ensureActive()
                            val file = File(workDir, "seg_%06d".format(index))
                            downloadSegment(segment, headers, keyCache, file)
                            doneBytes.addAndGet(file.length())
                            doneSegments.incrementAndGet()
                            ScreeningDownloads.publish(
                                ScreeningDownloadState(
                                    id = id,
                                    title = title,
                                    bytes = doneBytes.get(),
                                    segmentsDone = doneSegments.get(),
                                    segmentsTotal = playlist.segments.size,
                                    speedBytesPerSec = meter.sample(doneBytes.get()),
                                    mime = mime,
                                ),
                            )
                        }
                    }
                }.awaitAll()
            }

            val sink = createSink(fileName, mime)
            sink.stream.use { output ->
                initFile?.inputStream()?.use { it.copyTo(output) }
                for (index in playlist.segments.indices) {
                    currentCoroutineContext().ensureActive()
                    File(workDir, "seg_%06d".format(index)).inputStream().use { it.copyTo(output) }
                }
            }
            val uri = sink.finish()
            ScreeningDownloads.publish(
                ScreeningDownloadState(
                    id = id, title = title, bytes = doneBytes.get(),
                    segmentsDone = playlist.segments.size, segmentsTotal = playlist.segments.size,
                    done = true, uri = uri, mime = mime,
                ),
            )
        } finally {
            workDir.deleteRecursively()
        }
    }

    /**
     * 下一段到文件：不加密直接流式落盘；`AES-128` 先取密钥（按地址缓存，整部片子只取一次）、
     * 整段读回内存解密（分段 2~4 秒，几 MB，内存开销可接受）。
     */
    private suspend fun downloadSegment(
        segment: HlsSegment,
        headers: Map<String, String>,
        keyCache: MutableMap<String, ByteArray>,
        target: File,
    ) {
        get(segment.url, headers).use { resp ->
            if (!resp.isSuccessful) error("分段 HTTP ${resp.code}")
            val body = resp.body ?: error("分段响应为空")
            val key = segment.key
            if (key != null && key.method.equals("AES-128", ignoreCase = true) && key.uri != null) {
                val secret = keyCache[key.uri] ?: get(key.uri, headers).use { keyResp ->
                    if (!keyResp.isSuccessful) error("密钥 HTTP ${keyResp.code}")
                    (keyResp.body?.bytes() ?: error("密钥为空")).also { keyCache[key.uri] = it }
                }
                val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(secret, "AES"),
                    IvParameterSpec(hlsAesIv(key.ivHex, segment.sequence)),
                )
                target.writeBytes(cipher.doFinal(body.bytes()))
            } else {
                target.outputStream().use { out -> body.byteStream().copyTo(out) }
            }
        }
    }

    private fun get(url: String, headers: Map<String, String>): Response {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) -> builder.header(name, value) }
        return client.newCall(builder.build()).execute()
    }

    // ---- 落盘 ----

    private class Sink(
        val uri: Uri?,
        val stream: OutputStream,
        private val resolver: android.content.ContentResolver?,
    ) {
        fun finish(): Uri? {
            runCatching { stream.flush() }
            runCatching { stream.close() }
            val target = uri
            val res = resolver
            if (target != null && res != null) {
                runCatching {
                    res.update(
                        target,
                        ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                        null, null,
                    )
                }
            }
            return uri
        }
    }

    private fun createSink(fileName: String, mime: String): Sink {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/Screening",
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                val out = contentResolver.openOutputStream(uri)
                if (out != null) return Sink(uri, out, contentResolver)
                runCatching { contentResolver.delete(uri, null, null) }
            }
        }
        // Android 9：公共 Downloads 要存储权限，不为一次下载弹权限框，落 App 专属目录。
        val dir = File(
            getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir,
            "Screening",
        ).apply { mkdirs() }
        val file = File(dir, fileName)
        return Sink(null, file.outputStream(), null)
    }

    private fun publish(id: String, title: String, bytes: Long, total: Long, speed: Long) {
        ScreeningDownloads.publish(
            ScreeningDownloads.states.value[id]?.copy(
                bytes = bytes, totalBytes = total, speedBytesPerSec = speed,
            ) ?: ScreeningDownloadState(
                id = id, title = title, bytes = bytes, totalBytes = total, speedBytesPerSec = speed,
            ),
        )
        updateNotification()
    }

    // ---- 通知 ----

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "放映场下载", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    private fun goForeground(text: String) {
        val notification = buildNotification(text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification() {
        runCatching {
            (getSystemService(NOTIFICATION_SERVICE) as? NotificationManager)
                ?.notify(NOTIFICATION_ID, buildNotification(notificationText()))
        }
    }

    private fun notificationText(): String {
        val running = ScreeningDownloads.states.value.values.filter { !it.done && it.failed == null }
        if (running.isEmpty()) return "正在下载…"
        val bytes = running.sumOf { it.bytes }
        val speed = running.sumOf { it.speedBytesPerSec }
        val speedText = formatDownloadSpeed(speed)
        return buildString {
            append(running.size).append(" 个下载 · ")
            append("%.1f MB".format(bytes / (1024.0 * 1024.0)))
            if (speedText.isNotEmpty()) append(" · ").append(speedText)
        }
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("放映场下载")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .build()

    companion object {
        internal const val ACTION_START = "com.openapi.feature.video.screening.DOWNLOAD_START"
        internal const val ACTION_CANCEL = "com.openapi.feature.video.screening.DOWNLOAD_CANCEL"
        internal const val EXTRA_ID = "id"
        internal const val EXTRA_URL = "url"
        internal const val EXTRA_TITLE = "title"
        internal const val EXTRA_REFERER = "referer"
        internal const val EXTRA_KIND = "kind"
        private const val CHANNEL_ID = "screening_download"
        private const val NOTIFICATION_ID = 61002
    }
}

/**
 * 速度计：250ms 窗口的字节增量 + 指数平滑。窗口内的多次采样复用上一次速度，
 * 避免进度回调比窗口还密时把速度算成 0。
 */
private class SpeedMeter {
    private var lastTime = SystemClock.elapsedRealtime()
    private var lastBytes = 0L
    private var smoothed = 0.0

    fun sample(totalBytes: Long): Long {
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastTime
        if (elapsed < 250L) return smoothed.toLong()
        val instant = (totalBytes - lastBytes) * 1000.0 / elapsed
        smoothed = if (smoothed <= 0.0) instant else smoothed * 0.7 + instant * 0.3
        lastTime = now
        lastBytes = totalBytes
        return smoothed.toLong()
    }
}
