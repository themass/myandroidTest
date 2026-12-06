package com.openapi.feature.video.screening

import java.net.URLDecoder

/**
 * 服务端推荐位 → 放映场数据的映射规则。
 *
 * 这些全是纯函数：不碰 Android、不碰 `RecommendVo`（那个类连着 `:core` 的 DB 模型，
 * JVM 单测里加载不了），入参一律是拆出来的普通字段，所以能直接跑 JVM 单测。
 */

/** 一个服务端推荐位（频道卡 / 视频 / 图片通用形状）。 */
internal data class RemoteEntry(
    /** 稳定 id：优先服务端 id，没有就用 actionUrl，用来存进度、分弹幕窗口。 */
    val key: String,
    val title: String,
    val description: String,
    val imageUrl: String?,
    val ratio: Float,
    val actionUrl: String,
    /** 播放地址要先问一次 `/video/item/url.json` 才知道。 */
    val needsLazyUrl: Boolean,
    /** `channel=` 参数，从 actionUrl 里取；视频内页靠它继续取数。 */
    val channelParam: String?,
    /**
     * 服务端下发的 `param` 字段。图集内页要拿它当 `channel=`（旧页面
     * `ImgChannelImgListFragment.getUrl` 用的就是 `vo.param`，不是 actionUrl 里那个），
     * 所以两者要分开存，不能混成一个。
     */
    val param: String? = null,
    /**
     * 服务端下发的 `baseurl`（来源站点）。播放请求的 Referer 用它——旧页面
     * `VideoUtil.headersForRecommend` 的口径就是 `vo.baseurl`（见 kernel/PlayHeaders）。
     */
    val baseurl: String? = null,
    val isImageCard: Boolean,
    /** 服务端条目 id（声音馆歌词按它挂轨）；服务端没下发的条目为 null。 */
    val serverId: Long? = null,
)

/**
 * 稳定 id 的前缀：一眼看出这条是服务端给的、还是我们退化成地址/序号的。
 * [com.openapi.feature.video.screening.ScreeningFeedStore.playUrl] 靠 `srv:` 取服务端 id。
 */
internal const val SERVER_KEY_PREFIX = "srv:"
private const val URL_KEY_PREFIX = "url:"
private const val INDEX_KEY_PREFIX = "idx:"

/** 服务端 `rate` 存的是 长/宽，卡片要的是 宽/高；极端比例会把瀑布流撑坏，这里夹住。 */
internal fun feedRatio(rate: Float): Float = if (rate > 0f) (1f / rate).coerceIn(0.5f, 2.5f) else 1f

/**
 * 从 `actionUrl` 里取 `channel=` 参数。
 *
 * 服务端下发形如 `videoList1://video/list?channel=movie_1&keyword=`、`img://channel/list?channel=img_night`，
 * 旧的 [com.openapi.feature.content.config.ConfigActionJump] 也是把 query 原样拷进 `CONFIG_PARAM`，
 * 所以这里跟它取同一个值，两边看到的才是同一个频道。
 */
internal fun channelParamOf(actionUrl: String?): String? {
    if (actionUrl.isNullOrEmpty()) return null
    val query = actionUrl.substringAfter('?', "")
    if (query.isEmpty()) return null
    return query.split('&').firstNotNullOfOrNull { part ->
        val name = part.substringBefore('=').trim()
        if (name != "channel") return@firstNotNullOfOrNull null
        part.substringAfter('=', "").let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            .takeIf { it.isNotBlank() }
    }
}

/** `video://`、`img://`、`videoList://`、`videoList1://` 这类自定义 scheme 的宿主。 */
internal fun schemeOf(actionUrl: String?): String? =
    actionUrl?.substringBefore("://", "")?.takeIf { it.isNotEmpty() && it != actionUrl }?.lowercase()

/**
 * actionUrl 是普通网页链接。原逻辑（`ConfigActionJump.configMap`）把 `http`/`https`
 * 一律路由到 WebView；放映场以前没有这一分支，外链卡被塞进播放器或直接发空
 * `channel=` 给 items.json（服务端查不到频道直接报错）。
 */
internal fun isWebAction(actionUrl: String?): Boolean =
    schemeOf(actionUrl) == "http" || schemeOf(actionUrl) == "https"

/**
 * 可播的媒体文件后缀（放映场内核认的格式；FLV/AVI 这类 Media3 不认的故意不收，
 * 让它们继续走 WEB，比进播放器黑屏强）。比较时去掉 query 和大小写。
 */
private val PLAYABLE_SUFFIXES = listOf(".m3u8", ".mp4", ".mkv", ".ts")

/**
 * http(s) 且路径直接落在可播媒体文件上（ddys 片单的 actionUrl 就是裸 `…/index.m3u8`）。
 * 这类卡不该进 WebView（网页壳不播 HLS，点了就是黑屏），要走放映场内核直接播。
 */
internal fun isPlayableMediaUrl(actionUrl: String?): Boolean {
    if (!isWebAction(actionUrl)) return false
    val path = actionUrl!!.substringBefore('?').lowercase()
    return PLAYABLE_SUFFIXES.any { path.endsWith(it) }
}

/**
 * 第一层要列子频道（channel.json）的配置频道 scheme。原路由（`ConfigActionJump.configMap`）
 * 把 `video://` 交 `VideoChannleActivity`、`teleplay://` 交 `TeleplayActivity`（内部同一个
 * VideoChannleBodyFragment）、`movie://` 交 `MovieChannleActivity`——三者先 `/video/channel.json`
 * 列子频道、下一层才 items.json 取片单。放映场以前只认 `video://`，teleplay/movie 的
 * channel 值（channelType 列）被直接发去 items.json，查不到行（errno/0 行）——就是「点进去没内容」。
 */
// video_item_user 旧路由也交 VideoChannleActivity（ConfigActionJump 注册表），
// 第一层同一个 channel.json——不注册的话这种卡会被发 items.json（channelType 查空）。
private val SUBCHANNEL_SCHEMES = setOf("video", "teleplay", "movie", "video_item_user")
internal fun isConfigAction(actionUrl: String?): Boolean =
    schemeOf(actionUrl) in SUBCHANNEL_SCHEMES && !channelParamOf(actionUrl).isNullOrEmpty()

/** `text://config?channel=` → /text/channel.json。 */
internal fun isTextConfigAction(actionUrl: String?): Boolean =
    schemeOf(actionUrl) == "text" && !channelParamOf(actionUrl).isNullOrEmpty()

/** `sound://config?channel=` → /sound/channel.json。 */
internal fun isSoundConfigAction(actionUrl: String?): Boolean =
    schemeOf(actionUrl) == "sound" && !channelParamOf(actionUrl).isNullOrEmpty()

/** @deprecated 放映场已不再把 sound/text 交回 ConfigActionJump；保留给单测兼容命名。 */
internal fun isLegacyOnlyAction(actionUrl: String?): Boolean = false

/**
 * 放映场已经接住的协议族（routeOf 的分层判定只对它们成立）。
 * 对照旧分发器注册表 `ConfigActionJump.configMap`：其余注册项——browser→浏览器页、
 * local_chat→首页、local_sound→本地播放器——放映场没有对应 Compose 页；
 * pic/video_item/local 压根没注册（旧行为就是「版本太低」提示）。
 * 这些一律交回 WEB 原路由，不许拿 param 当频道 key、更不许落到 PLAY 兜底（黑屏）。
 */
private val ABSORBED_SCHEMES = SUBCHANNEL_SCHEMES +
    setOf("videolist", "videolist1", "sound", "text", "img", "http", "https")

internal fun isForeignScheme(actionUrl: String?): Boolean =
    schemeOf(actionUrl)?.let { it !in ABSORBED_SCHEMES } ?: true

/**
 * 视频频道内页取数用的 key。原页面 `VideoChannelListFragment.getUrl` 传的是 `vo.param`：
 * 服务端真实频道行（如 `param='se8成人动漫'`）的 actionUrl 是外链、不带 `channel=`，
 * 真正的频道标识只在 param 里。param 没有才退回 actionUrl 解析值（`videoList1://…?channel=`）。
 *
 * param 本身是 http(s) 地址的不算频道 key：探针实测片单条目行（items.json 的 rows）
 * param 常是这条的网页地址（`https://bad.news/t/5806345`），说的是「它的网页在哪」，
 * 不是「这是个频道」。拿它去发 items.json 只会查到 0 行，还会让外链条目被误判成频道入口。
 */
internal fun RemoteEntry.videoChannelKey(): String? =
    param?.takeIf { it.isNotBlank() && !isWebAction(it) } ?: channelParam

/**
 * 内页吸收外链频道卡（B 线）后的退路：频道 key 在 items.json 查不到片单时，
 * 页面给一个「在网页里打开」，回到这类卡原来的 WebView 去处。
 * 只有本来就是 http(s) 的卡有退路；videoList1:// 这类内部频道没有网页，返回 null，
 * 页面就不画按钮（不许拿 actionUrl 硬塞 WebView）。
 */
internal fun RemoteEntry.webFallbackUrl(): String? =
    actionUrl.takeIf { isWebAction(it) }

/**
 * 稳定 id：进度、收藏、弹幕分窗都要用它。
 * 服务端 id 最优先（换地址不变），其次 actionUrl（地址就是它的身份），最后退到序号。
 */
internal fun feedKey(id: Long?, actionUrl: String?, fallbackIndex: Int): String = when {
    id != null && id > 0L -> "$SERVER_KEY_PREFIX$id"
    !actionUrl.isNullOrEmpty() -> "$URL_KEY_PREFIX$actionUrl"
    else -> "$INDEX_KEY_PREFIX$fallbackIndex"
}

/** 把一条推荐位组装成 [RemoteEntry]；`img` / `baseurl` 已由调用方拼成绝对地址。 */
internal fun remoteEntry(
    id: Long?,
    index: Int,
    title: String?,
    description: String?,
    imageUrl: String?,
    rate: Float,
    actionUrl: String?,
    needsLazyUrl: Boolean,
    dataType: Int,
    param: String? = null,
    baseurl: String? = null,
): RemoteEntry? {
    if (actionUrl.isNullOrEmpty()) return null
    return RemoteEntry(
        key = feedKey(id, actionUrl, index),
        title = title.orEmpty().ifBlank { "未命名" },
        description = description.orEmpty().trim(),
        imageUrl = imageUrl,
        ratio = feedRatio(rate),
        actionUrl = actionUrl,
        needsLazyUrl = needsLazyUrl,
        channelParam = channelParamOf(actionUrl),
        param = param?.takeIf { it.isNotBlank() },
        baseurl = baseurl?.takeIf { it.isNotBlank() },
        // 6 = RecommendVo.dataType_IMG_CHANNEL；scheme 兜底给没标 dataType 的老数据
        isImageCard = dataType == DATA_TYPE_IMG_CHANNEL || schemeOf(actionUrl) == "img",
    )
}

private const val DATA_TYPE_IMG_CHANNEL = 6

/**
 * 声音馆频道行（`sound/channel.json`）。真机 2026-11-25「0 个频道」的修复：
 *
 * 服务端这些行**没有 actionUrl 字段**（探针实测行 keys=title/img/rate/id/param/baseurl…），
 * 走 [remoteEntry] 的「空地址行丢掉」规则会把整页丢光。旧页面（`SoundChannleBodyFragment`
 * → `SoundItemsMusicFragment`）从来不看 actionUrl——直接拿 `vo.param` 当 items.json 的
 * channel=。所以 hub 层的身份是 param：param 为空的行点开也没意义，照丢。
 */
internal fun soundHubEntry(
    id: Long?,
    index: Int,
    title: String?,
    description: String?,
    imageUrl: String?,
    rate: Float,
    param: String?,
    baseurl: String? = null,
): RemoteEntry? {
    val key = param?.takeIf { it.isNotBlank() } ?: return null
    return RemoteEntry(
        key = feedKey(id, null, index),
        title = title.orEmpty().ifBlank { "未命名" },
        description = description.orEmpty().trim(),
        imageUrl = imageUrl,
        ratio = feedRatio(rate),
        // hub 行没有可点开的地址，也没有可播的东西：路由和取数都不从 actionUrl 走，
        // 点开的行为在 ScreeningSound 的 hub 层里由 soundListKey()=param 决定。
        actionUrl = "",
        needsLazyUrl = false,
        channelParam = null,
        param = key,
        baseurl = baseurl?.takeIf { it.isNotBlank() },
        isImageCard = false,
    )
}
