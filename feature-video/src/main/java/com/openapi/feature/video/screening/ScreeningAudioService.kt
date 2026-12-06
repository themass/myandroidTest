package com.openapi.feature.video.screening

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.openapi.common.net.glide.CoverRequestHeaders

@androidx.annotation.OptIn(UnstableApi::class)
class ScreeningAudioService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    /**
     * 通知栏三键（用户 2026-12-06「缺少了后一首」）：上一首 / 播放暂停 / 下一首。
     * 上一首、下一首必须走自定义命令——播放器里永远只有一首 MediaItem，
     * 标准的 SEEK_TO_NEXT/PREVIOUS 不可用，默认通知就会把「下一首」整颗省掉。
     */
    private val sessionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val result = super.onConnect(session, controller)
            val commands = result.availableSessionCommands.buildUpon()
                .add(SessionCommand(SCREENING_SOUND_ACTION_NEXT, Bundle.EMPTY))
                .add(SessionCommand(SCREENING_SOUND_ACTION_PREVIOUS, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .setAvailablePlayerCommands(result.availablePlayerCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            val played = when (customCommand.customAction) {
                SCREENING_SOUND_ACTION_NEXT -> playFromQueue(session.player, ScreeningSoundQueue.next())
                SCREENING_SOUND_ACTION_PREVIOUS -> playFromQueue(session.player, ScreeningSoundQueue.previous())
                else -> return super.onCustomCommand(session, controller, customCommand, args)
            }
            return Futures.immediateFuture(
                SessionResult(if (played) SessionResult.RESULT_SUCCESS else SessionResult.RESULT_ERROR_INVALID_STATE),
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        // 服务端的音频站（mmssxs1.com 一类）与 API 同一条口径：按 UA 放行、按 Referer 认来源。
        // 播放器原来用默认数据源，一个身份头都不带；加上超时，避免一个挂死的连接占住播放。
        val http = DefaultHttpDataSource.Factory()
            // UA/Referer 与 API、封面同一条生成逻辑（CoverRequestHeaders 里带 UA + 默认站点 Referer）。
            .setDefaultRequestProperties(CoverRequestHeaders.build(this))
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build()
        mediaSession = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
            .setMediaButtonPreferences(notificationButtons())
            .build()
    }

    private fun notificationButtons(): List<CommandButton> = listOf(
        CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setSessionCommand(SessionCommand(SCREENING_SOUND_ACTION_PREVIOUS, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_BACK)
            .setDisplayName("上一首")
            .build(),
        // 中央键：通知提供方按 isPlaying 自己画播放/暂停图形，这里只给 PLAY 图标占位。
        CommandButton.Builder(CommandButton.ICON_PLAY)
            .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
            .setSlots(CommandButton.SLOT_CENTRAL)
            .setDisplayName("播放/暂停")
            .build(),
        CommandButton.Builder(CommandButton.ICON_NEXT)
            .setSessionCommand(SessionCommand(SCREENING_SOUND_ACTION_NEXT, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_FORWARD)
            .setDisplayName("下一首")
            .build(),
    )

    /** 由队列镜像换曲；界面不在了也能工作（队列是进程内的同一份）。 */
    private fun playFromQueue(player: Player, track: SoundTrackRef?): Boolean {
        if (track == null) return false
        player.setMediaItem(screeningAudioMediaItem(track.title, track.subtitle, track.fileUrl))
        player.prepare()
        player.play()
        return true
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.let { session ->
            session.player.release()
            session.release()
        }
        mediaSession = null
        super.onDestroy()
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun screeningAudioMediaItem(title: String, subtitle: String, fileUrl: String): MediaItem =
    MediaItem.Builder()
        // mediaId 保留服务端原值（进度/收藏/歌词都按它挂轨）；交给数据源的 URI 必须是
        // 编码后的——服务端曲目路径带原始中文与空格，原样交给 DefaultHttpDataSource 建连即失败。
        .setMediaId(fileUrl)
        .setUri(Uri.parse(encodeMediaUrl(fileUrl)))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(subtitle)
                .build(),
        )
        .build()
