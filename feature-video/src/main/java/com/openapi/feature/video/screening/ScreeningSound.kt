package com.openapi.feature.video.screening

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.URI
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.PlaybackParameters
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.openapi.core.config.Constants
import com.openapi.core.db.FavoriteVo
import com.openapi.core.favorite.FavoriteUtil
import com.openapi.common.net.http.NetUtils
import com.openapi.common.util.android.PreferenceUtils
import com.openapi.core.model.RecommendVo
import com.openapi.common.util.android.ToastUtil
import com.openapi.speech.asr.VolcengineAsrConfig
import com.openapi.feature.video.subtitle.local.ScreeningCaption
import com.openapi.feature.video.subtitle.style.CaptionOverlay
import com.openapi.feature.video.subtitle.style.CaptionPosition
import com.openapi.feature.video.subtitle.style.captionPresets
import java.io.StringReader
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive

/**
 * 声音馆：频道列表 → 曲目列表 + 底栏播放器（MediaSessionService）。
 * 接口对齐 SoundChannleBodyFragment / SoundItemsMusicFragment。
 *
 * 取数状态挂在转场之上（对齐 [ScreeningGallery]、[ScreeningText]）：退回频道列表
 * 不重建曲目 pager、不重新取数；重取只由用户下拉触发。播放器也提到这一层——
 * 从曲目列表退回频道列表不该把正在播的歌掐断（旧页面就是这个行为）。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun ScreeningSound(
    store: ScreeningFeedStore,
    hubChannel: String?,
    onExit: () -> Unit,
) {
    // 频道参数是这套状态的归属（items 4）：换一张声音卡进来必须是新频道的
    // 「未选馆、未选曲」，不能恢复上一个频道的选择——所以 key 跟着 hubChannel 走。
    var hub by rememberSaveable(hubChannel) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()


    val context = LocalContext.current
    val hubs = remember(hubChannel) {
        FeedPager(scope) { start, _ -> store.soundChannelHub(hubChannel ?: "", start) }
    }
    val hubParam = hub
    val tracksPager = remember(hubParam) {
        FeedPager(scope) { start, keyword -> store.soundTracks(hubParam ?: "", start, keyword) }
    }
    val hubState = rememberLazyListState()
    val tracksState = rememberLazyListState()
    val hubSeen = remember { mutableSetOf<String>() }
    val trackSeen = remember { mutableSetOf<String>() }
    LaunchedEffect(hubs, hubChannel) { if (hubChannel != null) hubs.load() }
    LaunchedEffect(tracksPager, hubParam) { if (hubParam != null) tracksPager.load() }

    // 就地派生，别拿 pager 的 items 当 remember 的 key（A40 用户 2026-11-26「曲目列表是空的」）：
    // FeedPager.items 是同一个 mutableStateListOf、取数翻页都在原地增删，
    // remember 的 key 按实例比永远相等——派生表第一次算完再也不重算，列表空屏。
    // 读取 items 本身就在快照里，Compose 按内容自动重算这一行。
    val tracks = tracksPager.items.mapIndexedNotNull { i, e -> e.soundTrackRef(i) }
    var currentIndex by rememberSaveable(hubChannel) { mutableIntStateOf(-1) }
    val soundPreferences = remember(context) {
        context.getSharedPreferences("screening_sound", android.content.Context.MODE_PRIVATE)
    }
    var playbackMode by rememberSaveable {
        mutableStateOf(soundPlaybackMode(soundPreferences.getString("playback_mode", null)))
    }
    var playbackSpeed by rememberSaveable {
        mutableFloatStateOf(clampSoundPlaybackSpeed(soundPreferences.getFloat("playback_speed", 1f)))
    }
    LaunchedEffect(playbackMode) {
        soundPreferences.edit().putString("playback_mode", playbackMode.name).apply()
    }
    LaunchedEffect(playbackSpeed) {
        soundPreferences.edit().putFloat("playback_speed", playbackSpeed).apply()
    }
    var player by remember { mutableStateOf<MediaController?>(null) }
    var playerConnectionFailed by remember { mutableStateOf(false) }
    var playerConnectionAttempt by remember { mutableIntStateOf(0) }
    DisposableEffect(context, playerConnectionAttempt) {
        player = null
        playerConnectionFailed = false
        val token = SessionToken(context, ComponentName(context, ScreeningAudioService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        var disposed = false
        future.addListener(
            {
                if (!disposed) {
                    val connectedPlayer = runCatching { future.get() }.getOrNull()
                    if (connectedPlayer == null) {
                        playerConnectionFailed = true
                    } else {
                        player = connectedPlayer
                    }
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            disposed = true
            if (future.isDone && !future.isCancelled) {
                runCatching { future.get().release() }
            } else {
                future.cancel(true)
            }
        }
    }

    val motion = LocalScreeningMotion.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val slidePx = with(density) { motion.slideDistanceDp().dp.toPx() }

    // 通知栏换歌要的队列镜像（用户 2026-12-06「缺少了后一首」）：服务端的媒体键只认这一份。
    // 曲目表/选中项/模式一变就同步，界面退出后通知栏仍然能上一首/下一首。
    LaunchedEffect(tracks, currentIndex, playbackMode) {
        ScreeningSoundQueue.update(tracks, playbackMode, currentIndex)
    }
    // 通知栏换了歌：列表选中项跟过去（mediaId 就是服务端 fileUrl）。
    val latestTracks by rememberUpdatedState(tracks)
    DisposableEffect(player) {
        val active = player ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                val id = mediaItem?.mediaId ?: return
                val index = latestTracks.indexOfFirst { it.fileUrl == id }
                if (index >= 0) currentIndex = index
            }
        }
        active.addListener(listener)
        onDispose { active.removeListener(listener) }
    }

    Box(Modifier.fillMaxSize().background(Ink)) {
        ScreeningBackTransition(
            current = if (hub == null) 0 else 1,
            previous = if (hub != null) 0 else null,
            onBack = { hub = null },
        ) { level, back ->
            if (level == 0) {
                SoundHubPicker(
                    pager = hubs,
                    state = hubState,
                    seen = hubSeen,
                    seedChannel = hubChannel,
                    onExit = onExit,
                    onOpenHub = { hub = it },
                )
            } else {
                // 曲目列表不再被播放器连接挡住（用户点名 2026-11-25：「进入具体的声音馆的音乐列表
                // 没有加载出来」——2026-11-25 取证：items.json 请求与参数逐一对、服务端 30 行真数据，
                // 但 player==null 时整屏被换成「正在连接播放器…」，列表请求就算成功也看不见）。
                // 浏览与播放解耦：列表照常渲染、照常搜索；播放器状态只在顶部一条状态带里说明，
                // 连接失败给重试钮；点行播放时还没连上就按状态带提示（不静默）。
                SoundTrackHub(
                    store = store,
                    pager = tracksPager,
                    state = tracksState,
                    seen = trackSeen,
                    tracks = tracks,
                    player = player,
                    playerConnecting = soundPlayerConnectionState(hasPlayer = player != null, failed = playerConnectionFailed) == SoundPlayerConnectionState.CONNECTING,
                    playerFailed = playerConnectionFailed,
                    onRetryPlayer = { playerConnectionAttempt++ },
                    currentIndex = currentIndex,
                    playbackMode = playbackMode,
                    onPlaybackModeChange = { playbackMode = it },
                    playbackSpeed = playbackSpeed,
                    onPlaybackSpeedChange = { playbackSpeed = clampSoundPlaybackSpeed(it) },
                    onSelect = { currentIndex = it },
                    onBack = back,
                )
            }
        }
    }
}

internal fun RemoteEntry.soundListKey(): String? =
    param?.takeIf { it.isNotBlank() } ?: channelParam

internal data class SoundTrackRef(
    val index: Int,
    val title: String,
    val fileUrl: String,
    val subtitle: String,
    /** 服务端条目 id：歌词按它挂轨；老服务端没透出 id 的条目为 null。 */
    val serverId: Long? = null,
    /** 来源站：下载/播放请求的 Referer（items 2 的同一口径）。 */
    val baseurl: String? = null,
)

/**
 * 声音馆字幕数据源三级阶梯（契约 docs/design/sound-lyrics-contract-20261124.md §3.3）：
 * 服务端歌词 SRT → 实时 ASR（片⑥兜底）→ 无字幕。
 */
internal enum class SoundCaptionSource { SERVER, REALTIME, NONE }

internal fun soundCaptionSource(
    serverTrackLoaded: Boolean,
    realtimeConfigured: Boolean,
    urlUsable: Boolean,
): SoundCaptionSource = when {
    serverTrackLoaded -> SoundCaptionSource.SERVER
    realtimeConfigured && urlUsable -> SoundCaptionSource.REALTIME
    else -> SoundCaptionSource.NONE
}

internal fun SoundTrackRef.toSoundFavorite(): FavoriteVo {
    val recommend = RecommendVo().apply {
        title = this@toSoundFavorite.title
        actionUrl = this@toSoundFavorite.fileUrl
        dataType = RecommendVo.dataType_SOUND_CHANNEL
    }
    return recommend.tofavorite(Constants.FavoriteType.SOUND)
}

internal enum class SoundPlaybackMode(val label: String) {
    SINGLE("单曲循环"),
    LIST("列表循环"),
    SEQUENTIAL("顺序播放"),
    SHUFFLE("随机播放");

    fun nextMode(): SoundPlaybackMode = entries[(ordinal + 1) % entries.size]
}

internal fun soundPlaybackMode(savedName: String?): SoundPlaybackMode =
    SoundPlaybackMode.entries.firstOrNull { it.name == savedName } ?: SoundPlaybackMode.LIST

internal fun clampSoundPlaybackSpeed(speed: Float): Float = speed.coerceIn(0.25f, 3f)

/**
 * 播放时间文案（items 6「没有时长」）：`m:ss`；未知时长（服务端还没给 duration）
 * 一律 `--:--`，不拿 0:00 冒充。
 */
internal fun formatSoundTime(ms: Long): String {
    if (ms < 0L) return "--:--"
    val totalSeconds = ms / 1000L
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

/**
 * 进度条取值（items 6「快进速度也不对」）：时长未知时不画任何进度（滑条同时禁用），
 * 已知时夹在 0..1——拖动中的位置由调用方给（scrubMs），不让 200ms 轮询把它盖回去。
 */
internal fun soundProgressFraction(positionMs: Long, durationMs: Long): Float =
    if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

internal const val SOUND_SWITCH_DEFAULT_ENABLED = true

internal enum class SoundPlayerConnectionState { CONNECTING, CONNECTED, FAILED }

internal fun soundPlayerConnectionState(hasPlayer: Boolean, failed: Boolean): SoundPlayerConnectionState = when {
    hasPlayer -> SoundPlayerConnectionState.CONNECTED
    failed -> SoundPlayerConnectionState.FAILED
    else -> SoundPlayerConnectionState.CONNECTING
}

internal fun shouldPromptForSoundNetwork(
    isWifi: Boolean,
    soundSwitch: Boolean,
    sessionOverride: Boolean,
    isPlaying: Boolean,
): Boolean = isPlaying && !isWifi && !soundSwitch && !sessionOverride

internal fun screeningSubtitleMediaUrl(currentMediaUrl: String?, selectedTrackUrl: String?): String =
    currentMediaUrl?.takeIf { it.isNotBlank() } ?: selectedTrackUrl.orEmpty()

internal fun screeningSoundRealtimeUrl(currentMediaUrl: String?, selectedTrackUrl: String?): String? {
    val candidate = currentMediaUrl?.takeIf { it.isNotBlank() } ?: selectedTrackUrl?.takeIf { it.isNotBlank() }
        ?: return null
    val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
    return when (uri.scheme?.lowercase()) {
        "http", "https" -> candidate
        "file" -> candidate.takeIf { uri.path?.startsWith("/") == true }
        null -> candidate.takeIf { candidate.startsWith("/") }
        else -> null
    }
}

internal fun manualNextSoundTrackIndex(
    mode: SoundPlaybackMode,
    currentIndex: Int,
    trackCount: Int,
    chooseRandom: (List<Int>) -> Int = { it.random() },
): Int? {
    if (trackCount <= 0) return null
    val currentIsValid = currentIndex in 0 until trackCount
    if (!currentIsValid) return 0
    return when (mode) {
        SoundPlaybackMode.SINGLE, SoundPlaybackMode.SEQUENTIAL ->
            (currentIndex + 1).takeIf { it < trackCount }
        SoundPlaybackMode.LIST -> (currentIndex + 1) % trackCount
        SoundPlaybackMode.SHUFFLE -> {
            if (trackCount == 1) currentIndex
            else chooseRandom((0 until trackCount).filter { it != currentIndex })
        }
    }
}

internal fun previousSoundTrackIndex(currentIndex: Int, trackCount: Int): Int? =
    if (currentIndex in 1 until trackCount) currentIndex - 1 else null

internal fun nextSoundTrackIndex(
    mode: SoundPlaybackMode,
    currentIndex: Int,
    trackCount: Int,
    chooseRandom: (List<Int>) -> Int = { it.random() },
): Int? {
    if (trackCount <= 0) return null
    val currentIsValid = currentIndex in 0 until trackCount
    return when (mode) {
        SoundPlaybackMode.SINGLE -> if (currentIsValid) currentIndex else 0
        SoundPlaybackMode.LIST -> if (currentIsValid) (currentIndex + 1) % trackCount else 0
        SoundPlaybackMode.SEQUENTIAL -> when {
            !currentIsValid -> 0
            currentIndex < trackCount - 1 -> currentIndex + 1
            else -> null
        }
        SoundPlaybackMode.SHUFFLE -> {
            if (!currentIsValid) 0
            else if (trackCount == 1) currentIndex
            else chooseRandom((0 until trackCount).filter { it != currentIndex })
        }
    }
}

internal fun RemoteEntry.soundTrackRef(listIndex: Int): SoundTrackRef? {
    if (actionUrl.isBlank()) return null
    return SoundTrackRef(listIndex, title, actionUrl, description, serverId, baseurl)
}

@Composable
private fun SoundHubPicker(
    pager: FeedPager,
    state: LazyListState,
    seen: MutableSet<String>,
    seedChannel: String?,
    onExit: () -> Unit,
    onOpenHub: (String) -> Unit,
) {
    feedShouldLoadMore(state, pager)
    val rows = pager.items
    FeedListShell(
        pager = pager,
        state = state,
        title = "声音馆",
        onBack = onExit,
        detail = feedToolbarDetail(pager.loading, rows.size, "个频道"),
    ) {
        item {
            // 用户 20261125：首行大字不许硬折行、不许没用的文字。单句、限一行（台账 A29）。
            Text("戴上耳机，世界慢下来。", color = White, fontSize = ScreeningTypography.hero, lineHeight = ScreeningTypography.heroLineHeight,
                fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            FeedError(pager.error, pager::reload)
            if (seedChannel == null) {
                Text("没有频道参数，返回换一张声音卡试试。", Modifier.padding(14.dp), color = Muted)
            } else if (pager.loading && rows.isEmpty()) {
                ListSkeleton(Modifier.padding(top = 2.dp), rows = 3, rowHeight = 72.dp)
            }
        }
        items(rows.size) { index ->
            val entry = rows[index]
            val key = entry.soundListKey()
            Row(
                Modifier.fillMaxWidth()
                    .enterFeedItem(seen, entry.key, index)
                    .pressable(Tile) { if (key != null) onOpenHub(key) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.GraphicEq, null, tint = Peach, modifier = Modifier.padding(horizontal = 12.dp))
                Column(Modifier.weight(1f).padding(vertical = 14.dp)) {
                    Text(entry.title, color = White, fontSize = ScreeningTypography.item, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (entry.description.isNotBlank()) {
                        Text(entry.description, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item { FeedEndRow(pager.loading, pager.hasMore, pager::loadMore,
            pager.loading && rows.isEmpty(), empty = rows.isEmpty()) }
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun SoundTrackHub(
    store: ScreeningFeedStore,
    pager: FeedPager,
    state: LazyListState,
    seen: MutableSet<String>,
    tracks: List<SoundTrackRef>,
    /**
     * 播放器控制器；null = 还没连上（连接中或失败）。列表渲染不认它，只有播放动作认它——
     * 所有播控走 [withPlayer]。见调用点注释（用户点名「音乐列表没有加载出来」）。
     */
    player: Player?,
    /** 连接仍在路上：顶部状态带显示「正在连接播放器…」。 */
    playerConnecting: Boolean,
    /** 连接失败过：状态带给「重试」。 */
    playerFailed: Boolean,
    onRetryPlayer: () -> Unit,
    currentIndex: Int,
    playbackMode: SoundPlaybackMode,
    onPlaybackModeChange: (SoundPlaybackMode) -> Unit,
    playbackSpeed: Float,
    onPlaybackSpeedChange: (Float) -> Unit,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
) {
    var playbackEnded by remember(player) { mutableStateOf(false) }
    var pendingManualNextFromCount by remember(player) { mutableIntStateOf(-1) }
    /**
     * 控制器还没连上时点的那一首（items 3）：旧写法 `playAt` 直接 return，点行毫无反应。
     * 现在先记下来，控制器一就绪自动开播——连接慢的那几秒不再吃掉用户的点击。
     */
    var pendingPlayIndex by remember { mutableIntStateOf(-1) }
    /** 播放器报错（地址/网络/解码）：在播放条副标题里说清楚，不再静默。 */
    var playbackError by remember(player) { mutableStateOf<String?>(null) }
    var speedDialogOpen by rememberSaveable { mutableStateOf(false) }
    var networkDialogOpen by rememberSaveable { mutableStateOf(false) }
    var networkOverride by remember { mutableStateOf(false) }
    var pendingNetworkTrack by remember(player) { mutableIntStateOf(-1) }
    var resumeAfterNetworkConfirmation by remember(player) { mutableStateOf(false) }
    val context = LocalContext.current
    var isWifi by remember(context) { mutableStateOf(NetUtils.isWifi(context)) }
    val current = tracks.getOrNull(currentIndex)
    // 播控统一闸：player 没连上时不静默吞掉点击——状态带就在顶上，点行会把它指过去。
    fun withPlayer(action: (Player) -> Unit) {
        val active = player ?: return
        action(active)
    }
    val subtitleUrl = screeningSoundRealtimeUrl(
        player?.currentMediaItem?.localConfiguration?.uri?.toString(),
        current?.fileUrl,
    )
    val subtitleRunner = remember(context) { RealtimeSubtitleRunner(context) }
    var subtitlesVisible by remember(subtitleRunner) { mutableStateOf(false) }
    var subtitleText by remember(subtitleRunner) { mutableStateOf("") }
    var subtitleStatus by remember(subtitleRunner) { mutableStateOf("") }
    // 服务端歌词（契约 sound-lyrics-contract §2/§3）：条目有 id 才探轨；无轨 fire-and-forget
    // 触发按需生成，本次照常走实时 ASR——下次再进就有歌词。探轨失败≠无轨，不触发。
    val serverId = current?.serverId
    var lyricsTrack by remember(current?.fileUrl) { mutableStateOf<ScreeningCaption?>(null) }
    DisposableEffect(subtitleRunner) { onDispose { subtitleRunner.stop() } }
    LaunchedEffect(serverId) {
        lyricsTrack = null
        val id = serverId ?: return@LaunchedEffect
        val items = runCatching { store.soundSubtitles(id) }.getOrNull() ?: return@LaunchedEffect
        val first = items.firstOrNull()
        if (first == null) {
            runCatching { store.requestSoundSubtitleGeneration(id) }
            return@LaunchedEffect
        }
        val content = runCatching { store.soundSubtitleContent(first.id) }.getOrNull()
        if (content != null && looksLikeSubtitle(content)) {
            lyricsTrack = runCatching { ScreeningCaption(StringReader(content)) }.getOrNull()
        }
    }
    // 歌词轨在场：字幕开关打开后按播放位置取 cue（随进度高亮、seek 秒跟，无需重连）。
    val lyrics = lyricsTrack
    LaunchedEffect(subtitlesVisible, lyrics, player, current?.fileUrl) {
        if (!subtitlesVisible || lyrics == null) return@LaunchedEffect
        while (isActive) {
            val active = player ?: break
            subtitleText = lyrics.at(active.currentPosition.coerceAtLeast(0L), 0)
            delay(200)
        }
    }
    LaunchedEffect(current?.fileUrl, subtitleRunner) {
        subtitleRunner.stop()
        subtitlesVisible = false
        subtitleText = ""
        subtitleStatus = ""
    }
    LaunchedEffect(subtitlesVisible, subtitleUrl, player, playbackSpeed, lyrics) {
        subtitleRunner.stop()
        if (!subtitlesVisible) return@LaunchedEffect
        if (lyrics != null) return@LaunchedEffect // 服务端歌词优先——三级阶梯 SERVER > REALTIME
        val url = subtitleUrl ?: run {
            subtitleStatus = "当前片源无法用于实时识别。"
            return@LaunchedEffect
        }
        if (!VolcengineAsrConfig.load(context).isConfigured()) {
            subtitlesVisible = false
            ToastUtil.showShort(com.openapi.speech.R.string.volcano_asr_not_configured)
            return@LaunchedEffect
        }
        subtitleRunner.onLoading = { subtitleStatus = "正在连接识别服务…" }
        subtitleRunner.onText = { subtitleText = it; subtitleStatus = "" }
        subtitleRunner.onError = { subtitleStatus = "识别失败：$it" }
        subtitleRunner.onStopped = { if (subtitlesVisible) subtitleStatus = "识别已停止，可以重试。" }
        subtitleText = ""
        subtitleStatus = "正在连接识别服务…"
        val active = player ?: run {
            // 列表照常可浏览，字幕要真播放器才能取位置：状态带就在顶上，这里只说清原因。
            if (playerConnecting) subtitleStatus = "正在连接播放器，连上后可用字幕。"
            else if (playerFailed) subtitleStatus = "播放器没连上，先在上方重试。"
            return@LaunchedEffect
        }
        subtitleRunner.start(url, active.currentPosition.coerceAtLeast(0L), { active.isPlaying }, { active.currentPosition.coerceAtLeast(0L) })
        var previousPosition = active.currentPosition.coerceAtLeast(0L)
        var previousElapsed = SystemClock.elapsedRealtime()
        try {
            while (isActive) {
                delay(500)
                val position = active.currentPosition.coerceAtLeast(0L)
                val elapsed = SystemClock.elapsedRealtime()
                if (realtimeSeekJumped(previousPosition, position, previousElapsed, elapsed, playbackSpeed, active.isPlaying)) {
                    subtitleText = ""
                    subtitleRunner.start(url, position, { active.isPlaying }, { active.currentPosition.coerceAtLeast(0L) })
                }
                previousPosition = position
                previousElapsed = elapsed
            }
        } finally {
            subtitleRunner.stop()
        }
    }
    fun interruptPlaybackForNetwork(wifi: Boolean) {
        isWifi = wifi
        if (networkDialogOpen) return
        val active = player ?: return
        val shouldPrompt = shouldPromptForSoundNetwork(
            isWifi = wifi,
            soundSwitch = PreferenceUtils.getPrefBoolean(context, Constants.SOUND_SWITCH, SOUND_SWITCH_DEFAULT_ENABLED),
            sessionOverride = networkOverride,
            isPlaying = active.isPlaying,
        )
        if (shouldPrompt) {
            active.pause()
            pendingNetworkTrack = -1
            resumeAfterNetworkConfirmation = true
            networkDialogOpen = true
        }
    }
    val latestInterruptPlaybackForNetwork by rememberUpdatedState<(Boolean) -> Unit>({ wifi ->
        interruptPlaybackForNetwork(wifi)
    })
    DisposableEffect(context, player) {
        val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainExecutor.execute { latestInterruptPlaybackForNetwork(NetUtils.isWifi(context)) }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                mainExecutor.execute { latestInterruptPlaybackForNetwork(wifi) }
            }

            override fun onLost(network: Network) {
                mainExecutor.execute { latestInterruptPlaybackForNetwork(NetUtils.isWifi(context)) }
            }
        }
        connectivityManager.registerDefaultNetworkCallback(callback)
        onDispose { connectivityManager.unregisterNetworkCallback(callback) }
    }
    LaunchedEffect(player, playbackSpeed) {
        player?.setPlaybackParameters(PlaybackParameters(playbackSpeed, 1f))
    }
    fun startTrack(active: Player, index: Int) {
        val track = tracks.getOrNull(index) ?: return
        pendingNetworkTrack = -1
        playbackEnded = false
        pendingManualNextFromCount = -1
        playbackError = null
        active.setMediaItem(screeningAudioMediaItem(track.title, track.subtitle, track.fileUrl))
        active.prepare()
        active.play()
    }
    fun playAt(index: Int) {
        if (tracks.getOrNull(index) == null) return
        // 选中态先落：用户点的是哪一首，列表上就亮哪一行（连接慢也不改变这个事实）。
        onSelect(index)
        val active = player
        if (active == null) {
            // 没连上：进待播队列，控制器就绪那一刻自动开播（items 3）。
            pendingPlayIndex = index
            return
        }
        pendingPlayIndex = -1
        startTrack(active, index)
    }
    // 控制器就绪后补播用户刚才点的那一首。tracks.size 参与 key：曲目列表分页到位后
    // 待播索引可能才落进有效范围（点的是刚翻出来的最后一首）。
    LaunchedEffect(player, pendingPlayIndex, tracks.size) {
        val active = player ?: return@LaunchedEffect
        val index = pendingPlayIndex
        if (index < 0 || tracks.getOrNull(index) == null) return@LaunchedEffect
        pendingPlayIndex = -1
        startTrack(active, index)
    }
    fun playNextManually() {
        playbackEnded = false
        if (currentIndex == tracks.lastIndex && pager.hasMore) {
            pendingManualNextFromCount = tracks.size
            if (!pager.loading) pager.loadMore()
            return
        }
        manualNextSoundTrackIndex(playbackMode, currentIndex, tracks.size)?.let(::playAt)
    }
    fun playPreviousManually() {
        previousSoundTrackIndex(currentIndex, tracks.size)?.let(::playAt)
    }
    fun togglePlayback() {
        val active = player
        if (active == null) {
            // 连接中按播放键：把当前选中的那首排进待播队列（没有选中就什么都不做）。
            if (currentIndex >= 0) pendingPlayIndex = currentIndex
            return
        }
        if (active.isPlaying) active.pause() else active.play()
    }
    val latestPlayAt by rememberUpdatedState<(Int) -> Unit>({ index -> playAt(index) })
    DisposableEffect(player) {
        val active = player ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) playbackEnded = true
                if (playbackState == Player.STATE_READY) playbackError = null
            }

            override fun onPlayerError(error: PlaybackException) {
                // items 3：地址/网络/解码失败必须在播放条上说清楚，不能只是一片安静。
                playbackError = "播放失败：${error.message ?: "音源不可用"}"
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) interruptPlaybackForNetwork(isWifi)
            }
        }
        active.addListener(listener)
        onDispose { active.removeListener(listener) }
    }
    LaunchedEffect(playbackEnded, pendingManualNextFromCount, tracks, currentIndex, playbackMode, pager.hasMore, pager.loading) {
        if (pendingManualNextFromCount >= 0) {
            if (pager.loading) return@LaunchedEffect
            if (tracks.size > pendingManualNextFromCount) {
                val nextIndex = manualNextSoundTrackIndex(playbackMode, currentIndex, tracks.size)
                pendingManualNextFromCount = -1
                if (nextIndex != null) latestPlayAt(nextIndex)
            } else if (pager.hasMore) {
                pager.loadMore()
            } else {
                pendingManualNextFromCount = -1
            }
            return@LaunchedEffect
        }
        if (!playbackEnded) return@LaunchedEffect
        if (playbackMode != SoundPlaybackMode.SINGLE && currentIndex == tracks.lastIndex && pager.hasMore) {
            if (!pager.loading) pager.loadMore()
            return@LaunchedEffect
        }
        val nextIndex = nextSoundTrackIndex(playbackMode, currentIndex, tracks.size)
        if (nextIndex == null) playbackEnded = false else latestPlayAt(nextIndex)
    }
    feedShouldLoadMore(state, pager)
    var positionMs by remember { mutableLongStateOf(0L) }
    // 0 = 时长未知。Media3 的 C.TIME_UNSET 是负数、未 prepare 时也可能是 0——都归成 0，
    // 旧写法用 1L 兜底，一拖就 seek 到 ~0（items 6「快进速度不对」）。
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    // 真实波形（items 14）：解码完成前保留滑条；失败/老设备解不了也保留滑条，不拦播放。
    var waveform by remember(current?.fileUrl) { mutableStateOf<List<Float>?>(null) }
    LaunchedEffect(current?.fileUrl) {
        waveform = null
        val track = current ?: return@LaunchedEffect
        waveform = ScreeningWaveform.load(context, track.fileUrl, track.baseurl)
    }
    val playing = player?.isPlaying == true
    LaunchedEffect(player) {
        while (isActive) {
            val active = player ?: break
            positionMs = active.currentPosition.coerceAtLeast(0L)
            durationMs = active.duration.takeIf { it > 0L } ?: 0L
            delay(200)
        }
    }
    LaunchedEffect(current?.fileUrl) {
        // 换曲：拖动/错误态都归零，新曲从 0:00 起算。
        scrubbing = false
        scrubMs = 0L
        playbackError = null
    }
    val knownDuration = durationMs > 0L
    // 拖动中滑条跟手指走（scrubMs），松手才 seek——200ms 轮询在拖动期间不参与。
    val shownPositionMs = if (scrubbing) scrubMs else positionMs
    val progressFraction = soundProgressFraction(shownPositionMs, durationMs)
    // 进度交互提到这里：底部播放条和全屏播放页共用同一套 scrub 语义。
    val scrubTo: (Float) -> Unit = { fraction ->
        scrubbing = true
        scrubMs = (durationMs * fraction).toLong()
    }
    val commitScrub: () -> Unit = {
        val target = scrubMs
        scrubbing = false
        withPlayer { it.seekTo(target) }
    }
    // 播放页（用户 2026-12-06）：点右下角的旋转唱片打开；返回后唱片还在原位。
    var playerPageOpen by rememberSaveable { mutableStateOf(false) }
    // 播放条实测高度：唱片浮在条的正上方，不挤占标题行，也不盖住倍速/下载。
    var barHeightPx by remember { mutableIntStateOf(0) }
    var isFavorite by remember(current?.fileUrl) { mutableStateOf(false) }
    LaunchedEffect(current?.fileUrl) {
        val fileUrl = current?.fileUrl ?: return@LaunchedEffect
        FavoriteUtil.getFavoriteAsync(context, fileUrl) { favorite -> isFavorite = favorite != null }
    }
    fun toggleFavorite() {
        val track = current ?: return
        FavoriteUtil.modLocalFavoritesAsync(context, track.toSoundFavorite()) {
            FavoriteUtil.getFavoriteAsync(context, track.fileUrl) { favorite -> isFavorite = favorite != null }
        }
    }
    // 列表外壳自带安全区；外层 Column 不再垫 insets（会双重），播放条自己贴底。
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
        FeedListShell(
            pager = pager,
            state = state,
            title = "曲目",
            onBack = onBack,
            detail = feedToolbarDetail(pager.loading, tracks.size, "首"),
            // 搜索（用户点名）：对齐旧 SoundItemsMusicFragment——keyword 直传 sound/items.json。
            searchable = true,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            item {
                // 播放器状态带（解耦后唯一交代播放器的地方）：列表照常浏览，
                // 连不上时顶上一条说清「能看不能播」，失败给重试——不再整屏挡列表。
                if (player == null) {
                    Row(
                        Modifier.fillMaxWidth().clip(Tile).background(Lift)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (playerFailed) "播放器没连上，可以点列表浏览，播放暂不可用。"
                            else "正在连接播放器…列表可以先看。",
                            color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f),
                        )
                        if (playerFailed) TextButton(onClick = onRetryPlayer) { Text("重试") }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                FeedError(pager.error, pager::reload)
                if (pager.loading && tracks.isEmpty()) ListSkeleton(rowHeight = 56.dp)
            }
            if (!pager.loading && tracks.isEmpty()) {
                // 空态按搜索态分支（用户 2026-11-26：搜 0 结果仍印列表口径，看不出是「没搜到」）。
                item { Text(feedEmptyCopy(pager.keyword, "这个频道还没有音频。"), Modifier.padding(14.dp), color = Muted) }
            }
            items(tracks.size) { index ->
                val track = tracks[index]
                val selected = index == currentIndex
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (selected) Lift else Ink)
                        .enterFeedItem(seen, "sound:$index", index)
                        .pressable(Tile) { playAt(index) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(14.dp)) {
                        Text(track.title, color = if (selected) Mint else White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (track.subtitle.isNotBlank()) {
                            Text(track.subtitle, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    // 正在播放这一行尾部的音符跳动（用户 2026-12-06「效果没有了」）。
                    if (selected) {
                        NowPlayingEqualizer(playing = playing, modifier = Modifier.padding(end = 16.dp))
                    }
                }
            }
            item { FeedEndRow(pager.loading, pager.hasMore, pager::loadMore, empty = tracks.isEmpty()) }
        }
        if (current != null) {
            // 业界通用三层播放条（items 5/6）：
            // ① 身份 + 次级动作（收藏/分享/字幕，48dp 触控靶）；
            // ② 当前时间 — 进度条 — 总时长；
            // ③ 模式 / 上一首 / 播放（56dp 主键）/ 下一首 / 倍速。
            // 旧写法 8 个控件挤一行 SpaceEvenly，最右的「下一首」直接被裁掉，IconButton 与
            // TextButton 混排大小不一。播放条在列表壳之外，自己垫导航条（同旧写法）。
            Column(
                Modifier.fillMaxWidth().safeDrawingPadding().background(Lift)
                    .onSizeChanged { barHeightPx = it.height }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(current.title, color = White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val status = playbackError ?: listOfNotNull(
                            current.subtitle.takeIf { it.isNotBlank() },
                            if (pendingPlayIndex >= 0) "播放器连上后自动播放" else null,
                        ).joinToString(" · ").takeIf { it.isNotBlank() }
                        if (status != null) {
                            Text(status, color = if (playbackError != null) Peach else Muted, fontSize = 11.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(onClick = { toggleFavorite() }) {
                        Icon(
                            if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isFavorite) "取消收藏" else "收藏",
                            tint = if (isFavorite) Peach else White,
                        )
                    }
                    // 分享（A40 用户 2026-11-26）：与收藏并排，发这条曲目的身份地址
                    // （服务端 fileUrl，不是播放器临时地址）；没有地址不出现按钮。
                    if (current.fileUrl.isNotBlank()) {
                        IconButton(onClick = {
                            com.openapi.common.ui.share.ShareKit.shareText(context, current.fileUrl, subject = current.title)
                        }) {
                            Icon(Icons.AutoMirrored.Filled.Send, "分享", tint = White)
                        }
                    }
                    TextButton(onClick = { subtitlesVisible = !subtitlesVisible }) {
                        Text(if (subtitlesVisible) "字幕中" else "字幕",
                            color = if (subtitlesVisible) Mint else White, fontSize = 12.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(formatSoundTime(shownPositionMs), color = Muted, fontSize = 11.sp,
                        textAlign = TextAlign.End, modifier = Modifier.width(42.dp))
                    val wave = waveform
                    if (wave != null && knownDuration) {
                        // items 14：真实波形取代滑条（同一套 seek 语义，同一个 scrub 状态）。
                        SoundWaveform(
                            peaks = wave,
                            progress = progressFraction,
                            onScrub = scrubTo,
                            onScrubEnd = commitScrub,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                    } else {
                        Slider(
                            value = progressFraction,
                            onValueChange = scrubTo,
                            onValueChangeFinished = commitScrub,
                            enabled = knownDuration && player != null,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        )
                    }
                    Text(if (knownDuration) formatSoundTime(durationMs) else "--:--", color = Muted,
                        fontSize = 11.sp, modifier = Modifier.width(42.dp))
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { onPlaybackModeChange(playbackMode.nextMode()) }) {
                        Text(playbackMode.label, color = Mint, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { playPreviousManually() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.SkipPrevious, "上一首", tint = White)
                        }
                        FilledIconButton(
                            onClick = { togglePlayback() },
                            modifier = Modifier.padding(horizontal = 10.dp).size(56.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = Mint, contentColor = Ink),
                        ) {
                            Icon(
                                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                "播放", modifier = Modifier.size(28.dp),
                            )
                        }
                        IconButton(onClick = { playNextManually() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.SkipNext, "下一首", tint = White)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // 下载当前曲目（items 10）：mp3 直链 + 来源站 Referer；进度/速度就地显示。
                        // 放操作行而不是身份行：身份行已有收藏/分享/字幕三个 48dp 靶，
                        // 再塞一个会把曲名挤到 8 个字以内（item 5 刚修完的拥挤不再回来）。
                        DownloadAction(
                            id = current.fileUrl,
                            url = current.fileUrl,
                            title = current.title,
                            referer = current.baseurl,
                            kind = ScreeningDownloadKind.AUDIO,
                        )
                        TextButton(onClick = { speedDialogOpen = true }) {
                            Text("${playbackSpeed}×", color = Mint, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        }
        if (subtitleText.isNotEmpty()) {
            val subtitleStyle = captionPresets.first().style
            CaptionOverlay(
                subtitleText,
                subtitleStyle,
                Modifier.align(
                    when (subtitleStyle.position) {
                        CaptionPosition.BOTTOM -> Alignment.BottomCenter
                        CaptionPosition.MIDDLE -> Alignment.Center
                        CaptionPosition.TOP -> Alignment.TopCenter
                    },
                ).padding(horizontal = 12.dp, vertical = 20.dp),
            )
        }
        if (subtitlesVisible && subtitleStatus.isNotEmpty() && subtitleText.isEmpty()) {
            Text(subtitleStatus, Modifier.align(Alignment.BottomCenter).padding(16.dp), color = White, fontSize = 12.sp)
        }
        // 右下角旋转唱片（用户 2026-12-06）：播放时匀速转、暂停停住，外圈是进度环。
        // hover/长按弹出上一首/播放/下一首，单击打开全屏播放页。
        if (current != null && !playerPageOpen) {
            Box(
                Modifier.align(Alignment.BottomEnd)
                    .padding(end = 14.dp)
                    .padding(bottom = with(androidx.compose.ui.platform.LocalDensity.current) { barHeightPx.toDp() } + 8.dp),
            ) {
                SoundDiscButton(
                    playing = playing,
                    progress = progressFraction,
                    title = current.title,
                    onOpen = { playerPageOpen = true },
                    onPrevious = { playPreviousManually() },
                    onTogglePlay = { togglePlayback() },
                    onNext = { playNextManually() },
                )
            }
        }
        // 全屏播放页（用户 2026-12-06）：直接读当前曲目和当前进度，天然定位到正在播的那首。
        if (playerPageOpen && current != null) {
            SoundPlayerPage(
                track = current,
                playing = playing,
                progress = progressFraction,
                positionMs = shownPositionMs,
                durationMs = durationMs,
                waveform = waveform,
                playbackMode = playbackMode,
                playbackSpeed = playbackSpeed,
                isFavorite = isFavorite,
                subtitlesVisible = subtitlesVisible,
                onBack = { playerPageOpen = false },
                onTogglePlay = { togglePlayback() },
                onPrevious = { playPreviousManually() },
                onNext = { playNextManually() },
                onScrub = scrubTo,
                onScrubEnd = commitScrub,
                onPlaybackModeChange = onPlaybackModeChange,
                onSpeedClick = { speedDialogOpen = true },
                onFavorite = { toggleFavorite() },
                onSubtitles = { subtitlesVisible = !subtitlesVisible },
            )
        }
    }
    if (speedDialogOpen) {
        AlertDialog(
            onDismissRequest = { speedDialogOpen = false },
            title = { Text("播放倍速") },
            text = {
                Column {
                    Text("${playbackSpeed}×", color = White)
                    Slider(
                        value = playbackSpeed,
                        onValueChange = onPlaybackSpeedChange,
                        valueRange = 0.25f..3f,
                        steps = 54,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { speedDialogOpen = false }) { Text("完成") }
            },
        )
    }
    if (networkDialogOpen) {
        AlertDialog(
            onDismissRequest = {
                networkDialogOpen = false
                pendingNetworkTrack = -1
                resumeAfterNetworkConfirmation = false
            },
            title = { Text("非 Wi-Fi 网络播放音频？") },
            text = { Text("当前使用移动网络，继续播放可能消耗流量。") },
            dismissButton = {
                TextButton(onClick = {
                    networkDialogOpen = false
                    pendingNetworkTrack = -1
                    resumeAfterNetworkConfirmation = false
                }) { Text("取消") }
            },
            confirmButton = {
                TextButton(onClick = {
                    val trackIndex = pendingNetworkTrack
                    val shouldResume = resumeAfterNetworkConfirmation
                    networkOverride = true
                    networkDialogOpen = false
                    pendingNetworkTrack = -1
                    resumeAfterNetworkConfirmation = false
                    if (shouldResume) withPlayer { it.play() } else if (trackIndex >= 0) playAt(trackIndex)
                }) { Text("继续播放") }
            },
        )
    }
}

/**
 * 正在播放曲目行尾的「音符跳动」（用户 2026-12-06：这个效果没有了）。
 * 三根 3dp 的薄荷柱，播放中按不同周期上下跳；暂停时收成静态低柱，不装忙。
 */
@Composable
private fun NowPlayingEqualizer(playing: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "nowPlaying")
    val bars = (0 until 3).map { index ->
        transition.animateFloat(
            initialValue = 0.2f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 340 + index * 130, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bar$index",
        )
    }
    Row(
        modifier.height(16.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEachIndexed { index, bar ->
            val height = if (playing) bar.value else 0.18f + index * 0.08f
            Box(Modifier.width(3.dp).fillMaxHeight(height).background(Mint, RoundedCornerShape(2.dp)))
        }
    }
}

/**
 * 播放条右端的旋转唱片（用户 2026-12-06 第 5 点）：播放时匀速转、暂停停住，外圈是进度环。
 * 触屏没有 hover：hover（鼠标/触控笔）或长按弹出上一首/播放暂停/下一首，单击打开播放页。
 */
@Composable
private fun SoundDiscButton(
    playing: Boolean,
    progress: Float,
    title: String,
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    LaunchedEffect(hovered) { if (hovered) expanded = true }
    // 弹出后一段时间没人碰就收回，不一直挡着列表右侧。
    LaunchedEffect(expanded) {
        if (expanded) {
            delay(4000)
            expanded = false
        }
    }
    Column(horizontalAlignment = Alignment.End) {
        if (expanded) {
            Row(
                Modifier.clip(RoundedCornerShape(22.dp)).background(Ink.copy(alpha = .94f))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DiscAction(Icons.Default.SkipPrevious, "上一首") { expanded = false; onPrevious() }
                DiscAction(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, "播放暂停") { expanded = false; onTogglePlay() }
                DiscAction(Icons.Default.SkipNext, "下一首") { expanded = false; onNext() }
            }
            Spacer(Modifier.height(6.dp))
        }
        Box(
            Modifier.size(48.dp)
                .hoverable(interaction)
                .combinedClickable(onClick = onOpen, onLongClick = { expanded = !expanded })
                .semantics { contentDescription = "打开播放页，正在播放 $title" },
            contentAlignment = Alignment.Center,
        ) {
            RotatingDisc(playing = playing, progress = progress, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun DiscAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Icon(icon, label, tint = White, modifier = Modifier.size(20.dp))
    }
}

/**
 * 唱片：黑胶盘面 + 沟槽 + 中心标签，播放中每 8 秒一圈；外圈薄荷进度环。
 * 用 `withFrameNanos` 自己积分角度——暂停时角度停在原地，恢复播放从原角度继续。
 */
@Composable
private fun RotatingDisc(
    playing: Boolean,
    progress: Float,
    modifier: Modifier = Modifier,
    label: String = "",
) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        var last = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now ->
                val dt = (now - last) / 1_000_000_000f
                if (playing) angle = (angle + dt * 45f) % 360f
                last = now
            }
        }
    }
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val radius = size.minDimension / 2f
            drawCircle(Color(0xFF0B0C14), radius = radius)
            for (groove in 1..4) {
                drawCircle(
                    color = Color.White.copy(alpha = .05f),
                    radius = radius * (0.38f + groove * 0.13f),
                    style = Stroke(width = radius * 0.02f),
                )
            }
        }
        Canvas(Modifier.matchParentSize().graphicsLayer { rotationZ = angle }) {
            val radius = size.minDimension / 2f
            // 一道固定高光：盘面转起来像真的在转。
            drawArc(
                color = Color.White.copy(alpha = .16f),
                startAngle = -40f,
                sweepAngle = 46f,
                useCenter = false,
                topLeft = Offset(size.width * 0.06f, size.height * 0.06f),
                size = Size(size.width * 0.88f, size.height * 0.88f),
                style = Stroke(width = radius * 0.10f),
            )
            drawCircle(Brush.radialGradient(listOf(Peach, Mint), center = center, radius = radius * 0.32f), radius = radius * 0.32f)
        }
        if (label.isNotBlank()) {
            Text(
                label.take(1),
                color = Ink,
                fontSize = (maxWidth.value / 5f).sp,
                fontWeight = FontWeight.Black,
            )
        }
        Canvas(Modifier.matchParentSize()) {
            val radius = size.minDimension / 2f
            val ring = 2.5.dp.toPx()
            drawCircle(Color.White.copy(alpha = .10f), radius = radius - ring, style = Stroke(ring))
            if (progress > 0f) {
                drawArc(
                    color = Mint,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(ring, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/**
 * 全屏播放页（用户 2026-12-06 第 5 点）：大唱片 + 真实波形 + 全套播控。
 * 直接读当前曲目与当前进度，所以从任何地方打开都定位在正在播放的那一首、那个位置。
 */
@Composable
private fun SoundPlayerPage(
    track: SoundTrackRef,
    playing: Boolean,
    progress: Float,
    positionMs: Long,
    durationMs: Long,
    waveform: List<Float>?,
    playbackMode: SoundPlaybackMode,
    playbackSpeed: Float,
    isFavorite: Boolean,
    subtitlesVisible: Boolean,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    onPlaybackModeChange: (SoundPlaybackMode) -> Unit,
    onSpeedClick: () -> Unit,
    onFavorite: () -> Unit,
    onSubtitles: () -> Unit,
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Ink, Color(0xFF1A1E31), Lift))),
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.KeyboardArrowDown, "收起播放页", tint = White)
                }
                Text("正在播放", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        if (isFavorite) "取消收藏" else "收藏",
                        tint = if (isFavorite) Peach else White,
                    )
                }
            }
            Spacer(Modifier.weight(0.6f))
            RotatingDisc(
                playing = playing,
                progress = progress,
                modifier = Modifier.align(Alignment.CenterHorizontally).size(232.dp),
                label = track.title,
            )
            Spacer(Modifier.weight(0.45f))
            Text(
                track.title, color = White, fontSize = 22.sp, fontWeight = FontWeight.Black,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (track.subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(track.subtitle, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(formatSoundTime(positionMs), color = Muted, fontSize = 11.sp, modifier = Modifier.width(42.dp))
                if (waveform != null && durationMs > 0L) {
                    SoundWaveform(
                        peaks = waveform,
                        progress = progress,
                        onScrub = onScrub,
                        onScrubEnd = onScrubEnd,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    )
                } else {
                    Slider(
                        value = progress,
                        onValueChange = onScrub,
                        onValueChangeFinished = onScrubEnd,
                        enabled = durationMs > 0L,
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    )
                }
                Text(
                    if (durationMs > 0L) formatSoundTime(durationMs) else "--:--",
                    color = Muted, fontSize = 11.sp, textAlign = TextAlign.End, modifier = Modifier.width(42.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevious, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipPrevious, "上一首", tint = White, modifier = Modifier.size(32.dp))
                }
                FilledIconButton(
                    onClick = onTogglePlay,
                    modifier = Modifier.padding(horizontal = 20.dp).size(68.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Mint, contentColor = Ink),
                ) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (playing) "暂停" else "播放", modifier = Modifier.size(34.dp),
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                    Icon(Icons.Default.SkipNext, "下一首", tint = White, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = { onPlaybackModeChange(playbackMode.nextMode()) }) {
                    Text(playbackMode.label, color = Mint, fontSize = 12.sp)
                }
                TextButton(onClick = onSpeedClick) { Text("${playbackSpeed}×", color = Mint, fontSize = 12.sp) }
                TextButton(onClick = onSubtitles) {
                    Text(if (subtitlesVisible) "字幕中" else "字幕", color = if (subtitlesVisible) Mint else White, fontSize = 12.sp)
                }
                if (track.fileUrl.isNotBlank()) {
                    IconButton(onClick = {
                        com.openapi.common.ui.share.ShareKit.shareText(context, track.fileUrl, subject = track.title)
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Send, "分享", tint = White)
                    }
                }
                DownloadAction(
                    id = track.fileUrl,
                    url = track.fileUrl,
                    title = track.title,
                    referer = track.baseurl,
                    kind = ScreeningDownloadKind.AUDIO,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
