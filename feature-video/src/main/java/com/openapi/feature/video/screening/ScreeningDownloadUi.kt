package com.openapi.feature.video.screening

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 统一的下载控件（items 10/13）：静止 → 下载键；下载中 → 进度环 + 实时速度胶囊（点它取消）；
 * 完成 → 对勾（点开文件）；失败 → 重试键（桃色提示）。
 *
 * 三处复用同一个状态源 [ScreeningDownloads]：图集全屏、声音馆播放条、电影播放页。
 * 同一地址只会有一份下载，离开页面再回来继续显示同一个进度。
 */
@Composable
internal fun DownloadAction(
    id: String,
    url: String?,
    title: String,
    referer: String?,
    kind: ScreeningDownloadKind,
    tint: Color = White,
    modifier: Modifier = Modifier,
) {
    if (url.isNullOrBlank()) return
    val context = LocalContext.current
    val states by ScreeningDownloads.states.collectAsState()
    val state = states[id]
    when {
        state?.done == true -> IconButton(
            onClick = {
                val uri = state.uri ?: return@IconButton
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW)
                            .setDataAndType(uri, state.mime)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
            modifier = modifier.size(48.dp),
        ) {
            Icon(Icons.Default.DownloadDone, "已下载，点开查看", tint = Mint)
        }
        state != null && state.failed == null -> {
            // 下载中：进度环 + 速度（items 13）。整颗胶囊就是取消键。
            val percent = downloadPercent(state)
            val speed = formatDownloadSpeed(state.speedBytesPerSec)
            Row(
                modifier
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Lift)
                    .clickable { ScreeningDownloads.cancel(context, id) }
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { (percent ?: 0) / 100f },
                        modifier = Modifier.fillMaxSize(),
                        strokeWidth = 2.dp,
                        color = Mint,
                        trackColor = White.copy(alpha = .16f),
                        strokeCap = StrokeCap.Round,
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    buildString {
                        if (percent != null) append("$percent%")
                        if (speed.isNotEmpty()) {
                            if (isNotEmpty()) append(" · ")
                            append(speed)
                        }
                    }.ifBlank { "下载中" },
                    color = Muted,
                    fontSize = 10.sp,
                )
            }
        }
        else -> IconButton(
            onClick = { ScreeningDownloads.enqueue(context, id, url, title, referer, kind) },
            modifier = modifier.size(48.dp),
        ) {
            val failed = state?.failed != null
            Icon(
                if (failed) Icons.Default.Refresh else Icons.Default.Download,
                if (failed) "下载失败，点此重试" else "下载",
                tint = if (failed) Peach else tint,
            )
        }
    }
}
