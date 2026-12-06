package com.openapi.feature.video.screening

import android.content.Context
import com.openapi.common.net.http.BaseService
import com.openapi.common.net.awaitGet
import com.openapi.common.net.awaitInfoList
import com.openapi.common.net.awaitPostOk
import com.openapi.common.net.request.InfoListVo
import com.openapi.core.config.Constants
import com.openapi.core.model.RecommendUrl
import com.openapi.core.model.RecommendVo

/**
 * 放映场的数据来源：真实服务端接口。取不到就抛给调用方（页面显示错误 + 重试），
 * 这里没有随包样例兜底。
 *
 * 走的是 app 自己的网络层（`BaseService` + `awaitInfoList`），不自己拼 OkHttp：
 * 服务端返回体是 AES 加密的、密钥来自请求自己的 User-Agent（见 `BaseRequest.authkey`），
 * 绕开 `BaseRequest`/`GsonRequest` 根本解不出来。接口、参数、模型都跟旧频道页同一套
 * （旧 `GSYAutoVideoListFragment` 那一族；`LegacyChannelEntries` 已随正式化删除），
 * 所以这里取到的就是首页那批真实数据。
 *
 * 只读：不改任何现有页面，也不往现有页面写状态。
 */
internal class ScreeningFeedStore(context: Context) {

    private val service = BaseService().also { it.setup(context) }

    /** 一次取数的结果。 */
    data class Page<T>(
        val items: List<T>,
        /** 下一页的 start；没有更多时为 null。 */
        val nextStart: Int?,
        val hasMore: Boolean,
    )

    /** 首页的频道列表（电影 / 夜色 / 自定义）。 */
    suspend fun channels(category: FeedCategory, start: Int = 0): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(category.api, start))

    /** 频道里的视频列表；`channel` 取自频道卡 actionUrl 里的 `channel=` 参数。 */
    suspend fun videos(channelParam: String, start: Int = 0, keyword: String = ""): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_VIDEO_CHANNEL_LIST_URL, start, channelParam, screeningKeywordParam(keyword)))

    /**
     * 配置频道的子频道列表（`video/channel.json`）。夜色配置频道卡（hsex_all 这类）
     * 发 items.json 查不到片单，旧页面 VideoChannleActivity 是先在这里列出「18禁 / hsex.men」
     * 再下钻的；内页吸收这批卡后走的是同一个接口。
     */
    suspend fun subchannels(channelParam: String, start: Int = 0): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_VIDEO_CHANNLE_URL, start, channelParam))

    /** 用户维度片单索引（/video/user.json），对齐 VideoChannelUserListFragment。 */
    suspend fun videoUsers(channelParam: String, start: Int = 0, keyword: String = ""): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_VIDEO_USER_URL, channelParam, screeningKeywordParam(keyword), start))

    /** 某用户的视频列表（/video/user/items.json），actionUrl 即 userId。 */
    suspend fun videoUserItems(userId: String, start: Int = 0, keyword: String = ""): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_VIDEO_USER_ITEM_URL, start, userId, screeningKeywordParam(keyword)))


    /** 文字馆频道列表（text/channel.json），对齐 TextChannleBodyFragment。 */
    suspend fun textChannelHub(channelParam: String, start: Int = 0): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_TEXT_CHANNLE_URL, start, channelParam))

    /** 文字馆文章列表（text/items.json），channel 用 vo.param。 */
    suspend fun textArticles(channelParam: String, start: Int = 0, keyword: String = ""): Page<RemoteEntry> =
        textItemsPage(channelParam, start, keyword).let { raw ->
            Page(
                items = raw.items.mapIndexed { index, vo -> vo.toTextListEntry(index) },
                nextStart = raw.nextStart,
                hasMore = raw.hasMore,
            )
        }

    /** 正文 HTML（text/item.json），对齐 TextItemsFragment。 */
    suspend fun textArticleBody(id: Long): String? {
        val fetched = service.awaitGet(
            Constants.getUrlWithParam(Constants.API_TEXT_ITEM_URL, id.toString()),
            TextItemVo::class.java, NET_TAG,
        )
        return fetched.file
    }

    private suspend fun textItemsPage(channelParam: String, start: Int, keyword: String): Page<TextItemsVo> {
        val url = Constants.getUrlWithParam(Constants.API_TEXT_ITEMS_URL, start, channelParam, screeningKeywordParam(keyword))
        val raw: InfoListVo<*>? = service.awaitInfoList(url, TextItemsVo::class.java, NET_TAG)
        @Suppress("UNCHECKED_CAST")
        val items = (raw?.voList as? List<TextItemsVo>).orEmpty()
        val more = raw?.hasMore == true
        return Page(items, nextStart = if (more) raw!!.pageNum else null, hasMore = more)
    }

    /**
     * 声音馆频道（sound/channel.json）。
     *
     * 不能走通用 [page]：这些行没有 actionUrl（服务端 VO 里就没这个字段），
     * 通用规则「空地址行丢掉」会把整页丢光（真机 2026-11-25 报「0 个频道」）。
     * 旧页面拿 `vo.param` 当 items.json 的 channel=，所以这里按 [soundHubEntry]
     * 以 param 为身份组装。
     */
    suspend fun soundChannelHub(channelParam: String, start: Int = 0): Page<RemoteEntry> =
        hubPage(Constants.getUrlWithParam(Constants.API_SOUND_CHANNLE_URL, start, channelParam))

    /** 声音馆曲目（sound/items.json），channel 用 vo.param。 */
    suspend fun soundTracks(channelParam: String, start: Int = 0, keyword: String = ""): Page<RemoteEntry> =
        soundItemsPage(channelParam, start, keyword).let { raw ->
            Page(
                items = raw.items.mapIndexed { index, vo -> vo.toSoundListEntry(index) },
                nextStart = raw.nextStart,
                hasMore = raw.hasMore,
            )
        }

    private suspend fun soundItemsPage(channelParam: String, start: Int, keyword: String): Page<SoundItemsVo> {
        val url = Constants.getUrlWithParam(Constants.API_SOUND_ITEMS_URL, start, channelParam, screeningKeywordParam(keyword))
        val raw: InfoListVo<*>? = service.awaitInfoList(url, SoundItemsVo::class.java, NET_TAG)
        @Suppress("UNCHECKED_CAST")
        val items = (raw?.voList as? List<SoundItemsVo>).orEmpty()
        val more = raw?.hasMore == true
        return Page(items, nextStart = if (more) raw!!.pageNum else null, hasMore = more)
    }

    /** 图集列表（图片频道）。 */
    suspend fun albums(channelParam: String, start: Int = 0): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_IMG_CHANNLE_URL, start, channelParam))

    /** 图集内的条目（img/items/img.json 带 keyword，对齐 ImgChannelImgListFragment）；
     *  行是 `vpn.imgitems` 的一「篇」：img=封面，actionUrl=文章页，原图另取 [imageItemPage]。 */
    suspend fun albumImages(channelParam: String, start: Int = 0, keyword: String = ""): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_IMG_ITEMS_IMG_URL, start, channelParam, screeningKeywordParam(keyword)))

    /** 一条条目的原图页（img/item/page.json）：itemUrl 取条目的 actionUrl（旧 ImgItemFragment 同款）。
     *  服务端把这些行的 img 与 actionUrl 都写成 `vpn.imgitems_item.picUrl`。 */
    suspend fun imageItemPage(itemUrl: String, start: Int = 0): Page<RemoteEntry> =
        page(Constants.getUrlWithParam(Constants.API_IMG_ITEM_PAGE_URL, start, itemUrl))

    /**
     * 懒播放地址：`needLazyUrl` 的条目要再问一次才拿到真正可播的地址。
     * 与 `VideoShowActivityLazyUrl` 用同一份接口、同一条兜底（问不到就用原 actionUrl）。
     *
     * 一并带回 Referer 来源站（旧页面 `VideoUtil.headersForRecommend` 用 `vo.baseurl`；
     * 懒取响应里有 baseurl 就用响应里的——它和播放地址同源，口径最准）。
     */
    suspend fun playUrl(item: RemoteEntry): Pair<String, String?> {
        val id = item.key.substringAfter(SERVER_KEY_PREFIX, "")
        if (!item.needsLazyUrl || id.isBlank()) return item.actionUrl to item.baseurl
        val resolved = runCatching {
            val fetched = service.awaitGet(
                Constants.getUrlWithParam(Constants.API_VIDEO_ITEM_URL, id), RecommendVo::class.java, NET_TAG,
            )
            RecommendUrl.resolve(fetched.baseurl, fetched.actionUrl) to
                (fetched.baseurl?.takeIf { it.isNotBlank() } ?: item.baseurl)
        }.getOrNull()
        return resolved?.let { (url, referer) ->
            (url.takeIf { it.isNotBlank() } ?: item.actionUrl) to referer
        } ?: (item.actionUrl to item.baseurl)
    }

    /**
     * 取一页并映射。返回空就是空，失败就抛——页面对此负责（空态/错误+重试），
     * 这里不再拿随包样例填空，屏幕上的每张卡都必须真来自服务端。
     */
    private suspend fun page(url: String): Page<RemoteEntry> {
        val raw: InfoListVo<*>? = service.awaitInfoList(url, RecommendVo::class.java, NET_TAG)
        val items = raw?.rows().orEmpty().mapIndexedNotNull { index, vo ->
            if (vo.dataType == RecommendVo.dataType_ADS || vo.actionUrl.isNullOrEmpty()) null
            else remoteEntry(
                id = vo.id,
                index = index,
                title = vo.title,
                description = vo.desc,
                // 服务端常把 img/actionUrl 写成相对路径，真正的站点在 baseurl
                imageUrl = RecommendUrl.resolve(vo.baseurl, vo.img),
                rate = vo.rate,
                actionUrl = RecommendUrl.resolve(vo.baseurl, vo.actionUrl),
                needsLazyUrl = vo.needLazyUrl == true,
                dataType = vo.dataType,
                param = vo.param,
                // 来源站（items 2）：封面按条目带 Referer，播放沿用同一条口径。
                // 旧代码把 baseurl 解析进地址后就丢了，源站防盗链时封面只能 403。
                baseurl = vo.baseurl,
            )
        }
        // 排查「频道点进去取不到数」用：每张卡的原始字段和路由判定都打出来。
        // 上线口径：默认零输出，只在本机 setprop log.tag.screening_feed DEBUG 后显形
        // （和 ScreeningPlayback 的 ScreeningDbg 同一套路），release 装了也不刷屏。
        if (android.util.Log.isLoggable(NET_TAG, android.util.Log.DEBUG)) {
            items.forEach { e ->
                android.util.Log.d(NET_TAG, "card url=$url title=${e.title} param=${e.param} " +
                    "channelParam=${e.channelParam} img=${e.isImageCard} " +
                    "route=${routeOf(e)} actionUrl=${e.actionUrl}")
            }
        }
        val more = raw?.hasMore == true
        return Page(items, nextStart = if (more) raw!!.pageNum else null, hasMore = more)
    }

    /** [page] 的同款取数，但按 [soundHubEntry] 组装（hub 行的身份是 param，不是 actionUrl）。 */
    private suspend fun hubPage(url: String): Page<RemoteEntry> {
        val raw: InfoListVo<*>? = service.awaitInfoList(url, RecommendVo::class.java, NET_TAG)
        val items = raw?.rows().orEmpty().mapIndexedNotNull { index, vo ->
            if (vo.dataType == RecommendVo.dataType_ADS) null
            else soundHubEntry(
                id = vo.id,
                index = index,
                title = vo.title,
                description = vo.desc,
                imageUrl = RecommendUrl.resolve(vo.baseurl, vo.img),
                rate = vo.rate,
                param = vo.param,
                baseurl = vo.baseurl,
            )
        }
        if (android.util.Log.isLoggable(NET_TAG, android.util.Log.DEBUG)) {
            items.forEach { e ->
                android.util.Log.d(NET_TAG, "hub-row url=$url title=${e.title} param=${e.param} key=${e.key}")
            }
        }
        val more = raw?.hasMore == true
        return Page(items, nextStart = if (more) raw!!.pageNum else null, hasMore = more)
    }

    /**
     * 某个视频的服务端字幕列表。失败由调用方兜底展示，这里不吞：
     * 字幕是锦上添花，拉不到要能让页面说清「没取到」而不是装作没有。
     */
    suspend fun subtitles(videoId: String): List<SubtitleItem> {
        val raw: InfoListVo<SubtitleVo> = service.awaitInfoList(
            Constants.getUrlWithParam(Constants.API_SUBTITLE_LIST_URL, 0, videoId), SubtitleVo::class.java, NET_TAG,
        )
        return raw.voList.orEmpty().filter { it.id > 0L }.map { it.toSubtitleItem() }
    }

    /**
     * 某个声音条目的服务端歌词列表（契约 sound-lyrics-contract §2 Phase 1）。
     * 无轨=空列表（服务端不报错），调用方据此走实时 ASR 兜底并可触发按需生成。
     */
    suspend fun soundSubtitles(soundItemId: Long): List<SubtitleItem> {
        val raw: InfoListVo<SubtitleVo> = service.awaitInfoList(
            Constants.getUrlWithParam(Constants.API_SOUND_SUBTITLE_LIST_URL, soundItemId.toString()),
            SubtitleVo::class.java, NET_TAG,
        )
        return raw.voList.orEmpty().filter { it.id > 0L }.map { it.toSubtitleItem() }
    }

    /** 声音馆歌词正文（SRT）。信封/解密与视频字幕同一条链路。 */
    suspend fun soundSubtitleContent(subtitleId: Long): String? {
        val fetched = service.awaitGet(
            Constants.getUrlWithParam(Constants.API_SOUND_SUBTITLE_CONTENT_URL, subtitleId),
            SubtitleContentVo::class.java, NET_TAG,
        )
        return fetched.content
    }

    /**
     * 无轨条目的按需生成请求（契约 §2 Phase 2）：服务端按条目去重，
     * 端上 fire-and-forget——本次播放照常走实时 ASR，下次再进就有歌词。失败静默。
     */
    suspend fun requestSoundSubtitleGeneration(soundItemId: Long): Boolean =
        service.awaitPostOk(
            Constants.getUrlWithParam(Constants.API_SOUND_SUBTITLE_GENERATE_URL, soundItemId.toString()),
            null, NET_TAG,
        )

    private fun SubtitleVo.toSubtitleItem(): SubtitleItem = SubtitleItem(
        id = id,
        title = title?.takeIf { it.isNotBlank() } ?: "字幕 $id",
        langLabel = subtitleLangLabel(lang),
        formatLabel = subtitleFormat(format, title),
        sizeLabel = subtitleSizeLabel(size),
    )

    /** 整份字幕文本（SRT / VTT）。内容字段在 JSON 信封里，过现有解密链路。 */
    suspend fun subtitleContent(subtitleId: Long): String? {
        val fetched = service.awaitGet(
            Constants.getUrlWithParam(Constants.API_SUBTITLE_CONTENT_URL, subtitleId),
            SubtitleContentVo::class.java, NET_TAG,
        )
        return fetched.content
    }

    private companion object {
        const val NET_TAG = "screening_feed"
    }
}

/** 服务端字幕列表项（Gson 直接映射，字段名即 JSON key）。 */
internal class SubtitleVo {
    @JvmField var id: Long = 0
    @JvmField var title: String? = null
    @JvmField var lang: String? = null
    @JvmField var format: String? = null
    @JvmField var size: Long = 0
}

/** 字幕内容接口的返回体。 */
internal class SubtitleContentVo {
    @JvmField var id: Long = 0
    @JvmField var content: String? = null
}

/**
 * `InfoListVo<RecommendVo>` 的解包：泛型在运行时拿不到具体元素类型，
 * 只在这里 cast 一次，调用方看到的始终是 `List<RecommendVo>`。
 */
@Suppress("UNCHECKED_CAST")
private fun InfoListVo<*>.rows(): List<RecommendVo> = voList as List<RecommendVo>


/** Gson：`text/items.json` 行。 */
internal class TextItemsVo {
    @JvmField var id: Int? = null
    @JvmField var name: String? = null
    @JvmField var channel: String? = null
    @JvmField var fileDate: String? = null
    @JvmField var fileUrl: String? = null
}

internal class TextItemVo {
    @JvmField var name: String? = null
    @JvmField var channel: String? = null
    @JvmField var file: String? = null
}

internal fun TextItemsVo.toTextListEntry(index: Int): RemoteEntry {
    val itemId = id ?: index
    val url = fileUrl.orEmpty()
    return RemoteEntry(
        key = "text:item:$itemId",
        title = name.orEmpty().ifBlank { "未命名" },
        description = fileDate.orEmpty().trim(),
        imageUrl = null,
        ratio = 1f,
        actionUrl = url,
        needsLazyUrl = false,
        channelParam = channel,
        param = channel,
        isImageCard = false,
    )
}

internal fun RemoteEntry.textArticleRef(): TextArticleRef? {
    val itemId = key.removePrefix("text:item:").toLongOrNull() ?: return null
    return TextArticleRef(itemId, title, actionUrl)
}


/** Gson：sound/items.json 行（字段对齐 [com.openapi.core.model.SoundItemsVo]）。 */
internal class SoundItemsVo {
    /** 服务端 2026-11-24 起透出；老服务端没有这个字段，缺省 null=该条目无法挂歌词轨。 */
    @JvmField var id: Int? = null
    @JvmField var name: String? = null
    @JvmField var file: String? = null
    @JvmField var fileDate: String? = null
}

internal fun SoundItemsVo.toSoundListEntry(index: Int): RemoteEntry {
    val url = file.orEmpty()
    return RemoteEntry(
        key = "sound:item:$index:$url",
        title = name.orEmpty().ifBlank { "未命名" },
        description = fileDate.orEmpty().trim(),
        imageUrl = null,
        ratio = 1f,
        actionUrl = url,
        needsLazyUrl = false,
        channelParam = null,
        param = null,
        isImageCard = false,
        serverId = id?.takeIf { it > 0 }?.toLong(),
    )
}

/**
 * 搜索词进 URL 前的编码（用户 2026-11-26：中文/&/= 原样拼进 query 会打坏请求）。
 * 旧注释说「服务端按原样收中文」——那只对无保留字符的词成立；词里一带 `&`
 * 后面的参数就被劫持了。走 HttpUtils.encoderParam（与 generateGetUrl 同一条编码路），
 * 编码失败退回空串（宁可不带词，也不发一个坏 URL）。
 */
internal fun screeningKeywordParam(keyword: String): String {
    val trimmed = keyword.trim()
    if (trimmed.isEmpty()) return ""
    return com.openapi.common.net.http.HttpUtils.encoderParam(trimmed) ?: ""
}
