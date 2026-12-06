package com.openapi.feature.video.screening

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.openapi.common.net.glide.CoverRequestHeaders

@androidx.annotation.OptIn(UnstableApi::class)
class ScreeningAudioService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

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
        mediaSession = MediaSession.Builder(this, player).build()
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
