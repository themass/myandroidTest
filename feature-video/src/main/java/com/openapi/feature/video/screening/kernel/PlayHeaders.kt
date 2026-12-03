package com.openapi.feature.video.screening.kernel

import com.openapi.core.config.CommonConstants

/**
 * 播放请求要带的 HTTP 头（Referer + User-Agent）。
 *
 * 旧页面（`VideoUtil.headersForRecommend` → `setHttpHeaders`）一直在带这两个头；
 * 放映场的新内核（Exo/IJK/VLC/系统）以前**全部裸发**——同一个地址，旧页能播、
 * 新页失败时没有任何可解释的差异。真机取证（2026-12-03 logcat + 本机 curl 对照）：
 * - `cdn.hdcdn.store`（hsex 一条）：Exo 收到非 m3u8 内容（`ParserException: Input does
 *   not start with the #EXTM3U header`），而同一地址从 Mac 不带任何头能取到真播单——
 *   CDN 按请求头/链路决定回播单还是网页壳，补齐头至少与旧页口径一致；
 * - `s1.1080pzy.co`（邵氏）：任何头组合都是 **HTTP 200 + 0 字节**——源站当前不给内容，
 *   换任何内核都救不了，UI 必须说实话，不能把源失效说成内核问题。
 *
 * 所以头要在**每个内核**上补齐（对齐旧页），而不是只补 Exo。
 */
internal data class PlayHeaders(val referer: String?, val userAgent: String)

/**
 * 按播放地址组装请求头。
 *
 * referer 优先用服务端给的来源站（条目 `baseurl`，同旧页面
 * `headersForRecommend` 的口径：`vo.baseurl` 有就用它，否则退回 actionUrl）；
 * 两个都没有就按播放地址自身的站点根构造——CDN 认的是「这一跳从哪个站来」，
 * 用播放地址自己的根至少是同站 Referer。UA 恒带浏览器串（旧页 USER_AGENT_DEF）。
 */
internal fun headersForPlay(playUrl: String, baseurl: String?): PlayHeaders =
    PlayHeaders(referer = playReferer(playUrl, baseurl), userAgent = CommonConstants.USER_AGENT_DEF)

/**
 * referer 选择：来源站优先（补尾斜杠，旧页给的就是站点根）；否则取播放地址的
 * `scheme://host/`。非 http(s)（file/content）没有 referer 概念，返回 null。
 */
internal fun playReferer(playUrl: String, baseurl: String?): String? {
    if (!playUrl.startsWith("http", ignoreCase = true)) return null
    baseurl?.takeIf { it.startsWith("http", ignoreCase = true) }?.let {
        return if (it.endsWith("/")) it else "$it/"
    }
    val schemeEnd = playUrl.indexOf("://")
    if (schemeEnd < 0) return null
    val pathStart = playUrl.indexOf('/', schemeEnd + 3)
    return if (pathStart < 0) "$playUrl/" else playUrl.substring(0, pathStart + 1)
}
