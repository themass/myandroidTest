package com.openapi.feature.video.screening

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.openapi.common.net.glide.CoverRequestHeaders
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 音乐播放的真实波形（用户 2026-12-06 item 14：「他的音频的波形 ui 特别好，我们能实现
 * 这个效果来作为音乐播放效果」）。
 *
 * 不是装饰性的假波动：用 `MediaExtractor + MediaCodec` 把曲目**离线解码**成 PCM，
 * 按 50ms 窗口算 RMS 包络，再压成 [WAVEFORM_BARS] 根柱子。已播部分亮、未播压暗，
 * 点/拖波形即 seek——和进度条同一套语义。
 *
 * 包络按曲目地址缓存（内存 + 磁盘）：同一首再进来直接出波形，不重复解码。
 * 解码失败（老设备解不了某个编码、源站连不上）就退回普通滑条，不拦播放。
 */

internal const val WAVEFORM_BARS = 96

/**
 * PCM → 包络：每 [windowSamples] 个样点取一次 RMS（多声道先平均）。
 * [samples] 是交错排列的 16bit PCM。纯函数，JVM 单测。
 */
internal fun waveformEnvelope(samples: ShortArray, channels: Int, windowSamples: Int): FloatArray {
    if (samples.isEmpty() || channels <= 0 || windowSamples <= 0) return FloatArray(0)
    val out = ArrayList<Float>(samples.size / channels / windowSamples + 1)
    var sum = 0.0
    var count = 0
    var i = 0
    while (i + channels <= samples.size) {
        var mixed = 0f
        for (c in 0 until channels) mixed += samples[i + c] / 32768f
        mixed /= channels
        sum += (mixed * mixed).toDouble()
        count++
        if (count >= windowSamples) {
            out += sqrt(sum / count).toFloat()
            sum = 0.0
            count = 0
        }
        i += channels
    }
    if (count > 0) out += sqrt(sum / count).toFloat()
    return out.toFloatArray()
}

/**
 * 包络 → 固定根数的柱高（0..1）。取平方根压缩动态范围：有声书/播客里轻声段也能看见，
 * 不会因为一个爆音把其余柱子压成一条线。
 */
internal fun waveformBuckets(envelope: FloatArray, buckets: Int): List<Float> {
    if (buckets <= 0) return emptyList()
    if (envelope.isEmpty()) return List(buckets) { 0f }
    var peak = 0f
    for (v in envelope) if (v > peak) peak = v
    val out = ArrayList<Float>(buckets)
    for (b in 0 until buckets) {
        val start = (b.toLong() * envelope.size / buckets).toInt()
        val end = (((b + 1).toLong() * envelope.size / buckets).toInt()).coerceAtLeast(start + 1)
        var sum = 0.0
        var n = 0
        for (i in start until minOf(end, envelope.size)) {
            sum += envelope[i]
            n++
        }
        val avg = if (n == 0) 0f else (sum / n).toFloat()
        out += if (peak <= 0f) 0f else sqrt((avg / peak).coerceIn(0f, 1f))
    }
    return out
}

/** 已播到第几根柱子（进度 0..1）。 */
internal fun waveformPlayedBars(progress: Float, bars: Int): Int =
    (progress.coerceIn(0f, 1f) * bars).toInt()

/**
 * 波形缓存：内存 → 磁盘 → 现解码。
 *
 * `MediaExtractor` 直接吃 http(s) 地址（带 App 的 UA/Referer，和播放器同一条口径），
 * 不先把整首 mp3 下到本地——30 分钟的有声书解码也只留包络。
 */
internal object ScreeningWaveform {

    private val memory = ConcurrentHashMap<String, List<Float>>()

    /** 取一首曲目的柱高；任何失败都返回 null（调用方保留滑条）。 */
    suspend fun load(context: Context, url: String, referer: String?): List<Float>? =
        withContext(Dispatchers.IO) {
            memory[url]?.let { return@withContext it }
            val cached = readCache(context, url)
            if (cached != null) {
                memory[url] = cached
                return@withContext cached
            }
            val decoded = runCatching { decode(context, url, referer) }.getOrNull() ?: return@withContext null
            memory[url] = decoded
            runCatching { writeCache(context, url, decoded) }
            decoded
        }

    private fun cacheFile(context: Context, url: String): File =
        File(File(context.cacheDir, "waveform"), (url.hashCode().toUInt()).toString() + ".txt")

    private fun readCache(context: Context, url: String): List<Float>? = runCatching {
        val file = cacheFile(context, url)
        if (!file.exists()) return null
        file.readText().split(',')
            .mapNotNull { it.trim().toFloatOrNull() }
            .takeIf { it.size == WAVEFORM_BARS }
    }.getOrNull()

    private fun writeCache(context: Context, url: String, peaks: List<Float>) {
        val file = cacheFile(context, url)
        file.parentFile?.mkdirs()
        file.writeText(peaks.joinToString(","))
    }

    private fun decode(context: Context, url: String, referer: String?): List<Float>? {
        val headers = CoverRequestHeaders.build(context).toMutableMap()
        referer?.takeIf { it.isNotBlank() }?.let { headers["Referer"] = it }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, Uri.parse(encodeMediaUrl(url)), headers)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = candidate
                    break
                }
            }
            val source = format ?: return null
            if (trackIndex < 0) return null
            extractor.selectTrack(trackIndex)
            val sampleRate = source.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = source.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val mime = source.getString(MediaFormat.KEY_MIME) ?: return null
            val window = (sampleRate / 20).coerceAtLeast(256) // 50ms
            val envelope = ArrayList<Float>(1024)
            var sum = 0.0
            var count = 0

            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(source, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    if (!inputDone) {
                        val inIndex = codec.dequeueInputBuffer(10_000)
                        if (inIndex >= 0) {
                            val buffer = codec.getInputBuffer(inIndex) ?: continue
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                    if (outIndex >= 0) {
                        val out = codec.getOutputBuffer(outIndex)
                        if (out != null && info.size > 0) {
                            out.position(info.offset)
                            out.limit(info.offset + info.size)
                            val shorts = out.asShortBuffer()
                            while (shorts.hasRemaining()) {
                                var mixed = 0f
                                var got = 0
                                while (got < channels && shorts.hasRemaining()) {
                                    mixed += shorts.get() / 32768f
                                    got++
                                }
                                if (got == 0) break
                                mixed /= got
                                sum += (mixed * mixed).toDouble()
                                count++
                                if (count >= window) {
                                    envelope += sqrt(sum / count).toFloat()
                                    sum = 0.0
                                    count = 0
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
            if (count > 0) envelope += sqrt(sum / count).toFloat()
            return waveformBuckets(envelope.toFloatArray(), WAVEFORM_BARS)
        } finally {
            runCatching { extractor.release() }
        }
    }
}
