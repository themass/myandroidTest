package com.openapi.feature.video.screening

/**
 * 通知栏换歌要的队列镜像（用户 2026-12-06「音乐播放 service 的 ui 不对，缺少了后一首」）。
 *
 * 系统通知的媒体键由 [androidx.media3.session.MediaSession] 的播放器能力决定：声音馆每次只
 * `setMediaItem` 一首，`COMMAND_SEEK_TO_NEXT` 不可用，通知里就只剩上一首和播放键。
 * 所以服务端显式给通知三个键，上一首/下一首走自定义 [androidx.media3.session.SessionCommand]，
 * 由这里按 App 自己的播放模式算目标曲目——界面退出后通知栏仍然能换歌。
 *
 * Compose 层随曲目表/选中项/模式变化更新；服务端只读。
 */
internal object ScreeningSoundQueue {

    @Volatile
    private var tracks: List<SoundTrackRef> = emptyList()

    @Volatile
    private var mode: SoundPlaybackMode = SoundPlaybackMode.LIST

    /** 当前曲目在 [tracks] 里的下标；-1 = 还没选曲。 */
    @Volatile
    var index: Int = -1
        private set

    fun update(tracks: List<SoundTrackRef>, mode: SoundPlaybackMode, index: Int) {
        this.tracks = tracks
        this.mode = mode
        this.index = index
    }

    /** 下一首（按 App 的播放模式）；到列表末尾且顺序播放时返回 null。 */
    fun next(): SoundTrackRef? {
        val list = tracks
        val next = manualNextSoundTrackIndex(mode, index, list.size) ?: return null
        index = next
        return list.getOrNull(next)
    }

    /** 上一首；队首返回 null。 */
    fun previous(): SoundTrackRef? {
        val list = tracks
        val prev = previousSoundTrackIndex(index, list.size) ?: return null
        index = prev
        return list.getOrNull(prev)
    }

    fun currentTrack(): SoundTrackRef? = tracks.getOrNull(index)
}

/** 媒体通知自定义键：下一首。 */
internal const val SCREENING_SOUND_ACTION_NEXT = "com.openapi.screening.action.NEXT"

/** 媒体通知自定义键：上一首。 */
internal const val SCREENING_SOUND_ACTION_PREVIOUS = "com.openapi.screening.action.PREVIOUS"
