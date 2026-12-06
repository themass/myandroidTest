package com.openapi.feature.video.screening

import android.annotation.SuppressLint
import android.util.Log
import android.widget.Toast
import com.google.gson.JsonParser
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import com.openapi.common.net.http.HttpUtils
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 文字馆原生页：频道列表 → 文章列表 → 正文（HTML）。
 *
 * 接口与旧 [com.openapi.feature.content.text.TextChannleBodyFragment] /
 * [com.openapi.feature.content.text.TextChannelListFragment] /
 * [com.openapi.feature.content.text.TextItemsFragment] 一致。
 *
 * 取数状态（pager、滚动位置）挂在转场之上，对齐 [ScreeningGallery]：进正文、退回目录
 * 拆掉的只是展示的那一层，pager 活着、列表原样在——回到目录不再自动重新取数
 * （用户点名「不是进入列表页都要刷新」）。数据重取只由用户下拉触发（[FeedPager.refresh]），
 * 触底续页仍是 loadMore。
 */
@Composable
internal fun ScreeningText(
    store: ScreeningFeedStore,
    /** 首页文字卡 actionUrl 里的 channel=；null 则首屏空态。 */
    hubChannel: String?,
    onExit: () -> Unit,
    /** 条目 fileUrl 以 .html 结尾时交回 WebView（旧 TextChannelListFragment 分支）。 */
    onOpenWeb: (String, String) -> Unit,
    /** 「和角色聊这篇」：标题 + 正文摘录交给陪伴对话，由用户确认后发送。 */
    onChatAboutArticle: ((title: String, excerpt: String) -> Unit)? = null,
) {
    // 与声音馆同理（items 4）：馆与正文的归属是频道参数，换频道进来必须从「未选馆」开始。
    var hub by rememberSaveable(hubChannel) { mutableStateOf<String?>(null) }
    var article by rememberSaveable(hubChannel) { mutableStateOf<TextArticleRef?>(null) }
    val scope = rememberCoroutineScope()

    BlockAncestorBackOverlay(article != null)
    BackHandler(enabled = article != null) { article = null }

    // 两层列表的 pager 都建在这一层：AnimatedContent 换层拆的是展示组件，不是取数状态。
    val hubs = remember(hubChannel) {
        FeedPager(scope) { start, _ -> store.textChannelHub(hubChannel ?: "", start) }
    }
    val hubParam = hub
    val articles = remember(hubParam) {
        FeedPager(scope) { start, keyword -> store.textArticles(hubParam ?: "", start, keyword) }
    }
    val hubState = rememberLazyListState()
    val articlesState = rememberLazyListState()
    val hubSeen = remember { mutableSetOf<String>() }
    val articleSeen = remember { mutableSetOf<String>() }
    // 首屏只在 pager 新建立刻取一次；load() 自带「已取过不再取」的闸。
    LaunchedEffect(hubs, hubChannel) { if (hubChannel != null) hubs.load() }
    LaunchedEffect(articles, hubParam) { if (hubParam != null) articles.load() }

    val motion = LocalScreeningMotion.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val slidePx = with(density) { motion.slideDistanceDp().dp.toPx() }

    Box(Modifier.fillMaxSize().background(Ink)) {
        ScreeningBackTransition(
            current = if (hub != null) 1 else 0,
            previous = if (hub != null && article == null) 0 else null,
            onBack = { hub = null },
        ) { level, back ->
            when (level) {
                0 -> TextHubPicker(
                    pager = hubs,
                    state = hubState,
                    seen = hubSeen,
                    seedChannel = hubChannel,
                    onExit = onExit,
                    onOpenHub = { hub = it },
                )
                1 -> TextArticleList(
                    pager = articles,
                    state = articlesState,
                    seen = articleSeen,
                    onBack = back,
                    onOpenBody = { entry ->
                        val ref = entry.textArticleRef() ?: return@TextArticleList
                        if (ref.fileUrl.endsWith("html", ignoreCase = true)) {
                            onOpenWeb(ref.fileUrl, ref.title)
                        } else {
                            article = ref
                        }
                    },
                )
                else -> Unit
            }
        }
        // The reader is removed immediately on exit so its WebView is released promptly.
        article?.let { ref ->
            TextArticleReader(store = store, ref = ref, onBack = { article = null }, onChatAboutArticle = onChatAboutArticle)
        }
    }
}

/** 对齐 TextChannelListFragment：列表分页 key 用 vo.param。 */
internal fun RemoteEntry.textListKey(): String? =
    param?.takeIf { it.isNotBlank() } ?: channelParam

internal data class TextArticleRef(
    val id: Long,
    val title: String,
    val fileUrl: String,
) : java.io.Serializable

@Composable
private fun TextHubPicker(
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
        title = "文字馆",
        onBack = onExit,
        detail = feedToolbarDetail(pager.loading, rows.size, "个频道"),
    ) {
        item {
            // 同声音馆：单句限一行，不硬折行（台账 A29）。
            Text("一屏一故事，换一盏灯。", color = White, fontSize = ScreeningTypography.hero, lineHeight = ScreeningTypography.heroLineHeight,
                fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            FeedError(pager.error, pager::reload)
            if (seedChannel == null) {
                Text("没有频道参数，返回换一张文字卡试试。", Modifier.padding(14.dp), color = Muted)
            } else if (pager.loading && rows.isEmpty()) {
                ListSkeleton(Modifier.padding(top = 2.dp), rows = 3, rowHeight = 72.dp)
            }
        }
        items(rows.size) { index ->
            val entry = rows[index]
            val key = entry.textListKey()
            Row(
                Modifier.fillMaxWidth()
                    .enterFeedItem(seen, entry.key, index)
                    .pressable(Tile) { if (key != null) onOpenHub(key) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.MenuBook, null, tint = Mint, modifier = Modifier.padding(horizontal = 12.dp))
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

@Composable
private fun TextArticleList(
    pager: FeedPager,
    state: LazyListState,
    seen: MutableSet<String>,
    onBack: () -> Unit,
    onOpenBody: (RemoteEntry) -> Unit,
) {
    feedShouldLoadMore(state, pager)
    val rows = pager.items
    FeedListShell(
        pager = pager,
        state = state,
        title = "目录",
        onBack = onBack,
        detail = feedToolbarDetail(pager.loading, rows.size, "篇"),
        // 搜索（用户点名）：对齐旧 TextChannelListFragment——keyword 直传，服务端 text mapper 按 name like。
        searchable = true,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
    ) {
        item {
            FeedError(pager.error, pager::reload)
            if (pager.loading && rows.isEmpty()) ListSkeleton(rowHeight = 56.dp)
        }
        if (!pager.loading && rows.isEmpty()) {
            // 空态按搜索态分支（用户 2026-11-26：搜 0 结果仍印列表口径，看不出是「没搜到」）。
            item { Text(feedEmptyCopy(pager.keyword, "这个频道还没有文章。"), Modifier.padding(14.dp), color = Muted) }
        }
        items(rows.size) { index ->
            val entry = rows[index]
            Column {
                Row(
                    Modifier.fillMaxWidth()
                        .enterFeedItem(seen, entry.key, index)
                        .pressable(Tile) { onOpenBody(entry) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(14.dp)) {
                        Text(entry.title, color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        // 上线口径不展示裸 fileUrl（旧开发期留下的调试行）：有日期就标日期。
                        if (entry.description.isNotBlank()) {
                            Text(entry.description, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                // AD3：这条就是旧 TextChannelListItemsViewAdapter.java:77-91 的 rv_ads 槽，
                // 位置表/类别不变，宿主换成 Compose（台账 §4.3）。
                FeedRowAdSlot(index)
            }
        }
        item { FeedEndRow(pager.loading, pager.hasMore, pager::loadMore, empty = rows.isEmpty()) }
    }
}

/**
 * 正文页。取数失败必须留下日志（id + 原因）再给文案：这一层把异常吞成一句话是排查
 * 「正文没加载出来」最大的黑洞——服务端到底回了什么，只有 logcat 知道。
 */
@Composable
private fun TextArticleReader(
    store: ScreeningFeedStore,
    ref: TextArticleRef,
    onBack: () -> Unit,
    onChatAboutArticle: ((title: String, excerpt: String) -> Unit)? = null,
) {
    val retryScope = rememberCoroutineScope()
    val context = LocalContext.current
    var bodyView by remember(ref.id) { mutableStateOf<WebView?>(null) }
    var selectedExcerpt by rememberSaveable(ref.id) { mutableStateOf<String?>(null) }
    var scrollY by rememberSaveable(ref.id) { mutableIntStateOf(0) }
    var html by remember(ref.id) { mutableStateOf<String?>(null) }
    var err by remember(ref.id) { mutableStateOf<String?>(null) }
    var loading by remember(ref.id) { mutableStateOf(true) }
    suspend fun fetch() {
        loading = true
        err = null
        val result = runCatching { store.textArticleBody(ref.id) }
        loading = false
        val failure = result.exceptionOrNull()
        when {
            failure != null -> {
                Log.w(TAG_BODY, "正文取数失败 id=${ref.id} url=${ref.fileUrl}: ${failure.message}", failure)
                err = friendlyFeedError(failure)
            }
            result.getOrNull().isNullOrBlank() -> {
                Log.w(TAG_BODY, "正文取回为空 id=${ref.id}（服务端回了解析成功的空 file）")
                err = "这篇服务端没给正文，点重试再试一次"
            }
            else -> {
                html = result.getOrNull()
                Log.i(TAG_BODY, "正文取回 id=${ref.id} len=${html?.length}")
            }
        }
    }
    LaunchedEffect(ref.id) { fetch() }
    // 用户 2026-12-06「文字详情页 title 重合了」：阅读层是叠在目录页之上的一层，
    // 但它自己没有底色——目录页的工具条标题从下面透上来，和这里的标题叠成一团。
    // 阅读层是一整页：根容器必须不透明（深色底 = 放映场的页面色），骨架/错误态也在同一底色上。
    Column(Modifier.fillMaxSize().safeDrawingPadding().background(Ink)) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回目录") }
            Text(ref.title, Modifier.weight(1f), color = White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (onChatAboutArticle != null && html != null) {
                TextButton(onClick = {
                    val view = bodyView
                    if (view == null) {
                        Toast.makeText(context, "请先选中要讨论的文字", Toast.LENGTH_SHORT).show()
                    } else {
                        view.evaluateJavascript("window.getSelection().toString()") { value ->
                            if (bodyView === view && view.isAttachedToWindow) {
                                val selection = decodeArticleSelection(value)
                                if (selection == null) {
                                    Toast.makeText(context, "请先选中要讨论的文字", Toast.LENGTH_SHORT).show()
                                } else {
                                    selectedExcerpt = selection
                                }
                            }
                        }
                    }
                }) {
                    Text("和角色聊这篇", color = White, fontSize = 13.sp)
                }
            }
        }
        // 标题行与正文之间一条比底稍亮的分界：滚到顶时能看出工具条的边界（与 FeedListShell 同款）。
        Box(Modifier.fillMaxWidth().height(1.dp).background(Lift))
        when {
            loading -> ListSkeleton(rows = 4, rowHeight = 120.dp)
            err != null -> FeedError(err, { retryScope.launch { fetch() } })
            html != null -> TextHtmlBody(
                html!!, onSwipeBack = onBack, onViewChanged = { bodyView = it },
                initialScrollY = scrollY, onScrollYChanged = { scrollY = it },
            )
        }
    }
    selectedExcerpt?.let { excerpt ->
        AlertDialog(
            onDismissRequest = { selectedExcerpt = null },
            title = { Text("聊聊《${ref.title}》") },
            text = {
                OutlinedTextField(
                    value = excerpt,
                    onValueChange = { selectedExcerpt = it },
                    label = { Text("选中的文字") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = excerpt.isNotBlank(),
                    onClick = {
                        selectedExcerpt = null
                        onChatAboutArticle?.invoke(ref.title, excerpt)
                    },
                ) { Text("继续") }
            },
            dismissButton = { TextButton(onClick = { selectedExcerpt = null }) { Text("取消") } },
        )
    }
}

internal fun decodeArticleSelection(value: String?): String? = runCatching {
    val json = JsonParser.parseString(value ?: return null)
    if (!json.isJsonPrimitive || !json.asJsonPrimitive.isString) null
    else json.asString.takeUnless { it.isBlank() }
}.getOrNull()

private const val TAG_BODY = "ScreeningTextBody"

/**
 * 正文纸面色：旧文章页是浅色背景图（`boob_bg2`）+ 黑字，不是纯白——深色放映场里
 * 纯白会刺眼，这里取同一档柔和纸白。CSS 与 Compose 兜底共用这一个值，别漂移。
 */
private const val PAPER_RGB = 0xFFFFFDF8

/**
 * 正文 HTML 的纸面包装——用户点名「背景是黑的，文字也是黑的，全都看不见」。
 *
 * 根因：服务端 `item.json` 回的 `file` 是论坛帖子片段（Discuz `t_msgfontfix` 一类的 `<div>`），
 * 它没带任何颜色声明，天生按白底黑字写。旧文章页
 * （[com.openapi.feature.content.text.TextItemsFragment] + [com.openapi.common.ui.widget.MyWebView]）
 * 之所以读得出来：`layout_textitems.xml` 整页是浅色背景图（`boob_bg2`），WebView 透明、
 * `textColor=base_black`，黑字压在浅底上。放映场整屏深色（Ink），WebView 再透明就是黑字压黑底。
 *
 * 修法照旧页的观感来：正文区自带浅色纸面 + 显式字色（不再靠底下那层颜色碰巧是对的），
 * 顺带把旧 `loadHtmlBody` 的 viewport 与图片自适应一起补齐——帖子内容原样，不加工不删减。
 */
internal fun articleBodyHtml(body: String): String =
    "<html><head>" +
        "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1," +
        "minimum-scale=1,maximum-scale=1,user-scalable=no\" />" +
        "<style>" +
        "html,body{margin:0;padding:0;background:#FFFDF8;color:#1A1A1A;}" +
        "body{padding:16px 14px;word-wrap:break-word;word-break:break-word;" +
        "font-size:17px;line-height:1.7;}" +
        "video,iframe{max-width:100%;height:auto;}" +
        // 长截图/连图不设上限会把整页撑成巨幅滚动面（大图卡顿、解码内存峰值的根源之一），
        // 70vh 封顶后 Chromium 按 CSS 替换元素规则等比缩，不变形。
        "img{max-width:100%;max-height:70vh;height:auto;}" +
        "a{color:#0B5CAB;}" +
        "table{max-width:100%;}" +
        "</style>" +
        "</head><body>" + lazyLoadImages(normalizeBodyImages(body)) + "</body></html>"

/**
 * 正文图片地址归一化（A40「文章页图片经常没有」用户 2026-11-26；2026-12-07 用户再问
 * 「文章详情页的 webview 为什么没有正确展示图片」，第三条根因补在这里）：
 *
 * ① **懒加载**：Discuz 帖子的图把真地址藏在 `data-src`，`src` 是占位
 *   （`static/image/common/blank.gif` 一类）。旧文章页靠论坛自带的懒加载 JS 把
 *   data-src 换进 src；1312b454 把 JS 一刀切关掉后，图片就只剩占位图。
 *   这里端上先把 data-src 顶替成 src——不再依赖页面脚本才显形。
 * ② **明文**：帖子存的绝对地址是 `http://`，而 network_security_config 全局禁明文，
 *   Chromium 发起请求前就被系统掐掉（logcat 里连失败响应都没有）。非白名单域一律
 *   升级 https；白名单只有 `www.ok123find.top`（还没配 https，配置文件里单独放行明文），
 *   对它的地址升级反而会握手失败——所以那一条必须不动。
 * ③ **Discuz 附件**：老论坛帖的图不是 `<img src>`，而是
 *   `<img src="images/common/none.gif" file="https://cdn…/x.jpg">`——真地址在 `file`
 *   属性里，src 只是占位（生产库 906/5253 篇正文是这种写法）。旧页开着论坛脚本才换图，
 *   原生正文页没有那段脚本，满篇只剩占位——这正是「图片没有正确展示」的主因。
 *
 * 占位图（none/attachimg/表情）处理完之后如果 `src` 还是相对路径，在正文站点根
 * （[TEXT_BODY_BASE_URL]）下必然 404，留着只会画破图图标：整条 `<img>` 删掉，
 * 文字与链接原样保留。
 */
internal fun normalizeBodyImages(body: String): String =
    IMG_TAG.replace(body) { match ->
        var tag = match.value
        // ① 真址顶替占位 src：data-src（懒加载）优先，其次是 Discuz 附件的 file 属性。
        val real = listOf(DATA_SRC_ATTR, FILE_ATTR).firstNotNullOfOrNull { rx ->
            rx.find(tag)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        }
        if (real != null) {
            tag = if (SRC_ATTR.containsMatchIn(tag)) {
                tag.replace(SRC_ATTR) { """src="$real"""" }
            } else {
                IMG_OPEN.find(tag)?.let { m ->
                    tag.substring(0, m.range.last + 1) + """ src="$real"""" + tag.substring(m.range.last + 1)
                } ?: tag
            }
        }
        // ② 值以 http:// 开头的图片地址升级 https（白名单域除外）。
        tag = HTTP_VALUE.replace(tag) { m ->
            val url = m.groupValues[1]
            if (cleartextAllowedHost(url)) m.value else "\"https://" + url.substring("http://".length) + "\""
        }
        // ③ 仍是相对地址的图（占位图/表情）解析不到真站点，删掉而不是画破图。
        val src = SRC_ATTR.find(tag)?.groupValues?.get(1)?.trim()
        if (src != null && src.isNotEmpty() && !ABSOLUTE_IMG_SRC.containsMatchIn(src)) "" else tag
    }

/** 放行明文的域：与 `app/src/main/res/xml/network_security_config.xml` 的 domain-config 逐字对齐（includeSubdomains=false，所以精确匹配）。 */
private const val CLEARTTEXT_ALLOWED_HOST = "www.ok123find.top"

private fun cleartextAllowedHost(url: String): Boolean =
    url.substringAfter("://", "").substringBefore('/', "") == CLEARTTEXT_ALLOWED_HOST

/**
 * 正文的 baseUrl：帖子 HTML 里的相对地址（`/data/attachment/…`、`static/…`）没有 base
 * 就解析不出来——`loadDataWithBaseURL(null, …)` 等于告诉 Chromium「这页不属于任何站点」，
 * 相对图片请求直接被丢弃（A40 图片缺失的另一条根因；旧页面走真实 URL 加载才没这问题）。
 * 论坛站点根就是这些相对路径的家；该域在网络安全配置里单独放行明文（只有 http）。
 */
internal val TEXT_BODY_BASE_URL = com.openapi.core.config.CommonConstants.MAIN_URL

private val IMG_TAG = Regex("(?i)<img\\b[^>]*>")
private val IMG_OPEN = Regex("(?i)<img\\b")
private val LOADING_ATTR = Regex("(?i)\\bloading\\s*=")

/** 懒加载真址：`data-src="…"`。 */
private val DATA_SRC_ATTR = Regex("""(?i)\bdata-src\s*=\s*"([^"]*)"""")

/**
 * Discuz 附件的真址：`file="https://…"`（src 只是占位）。lookbehind 排除 `-`/字母，
 * `zoomfile`、`data-file` 这类别的属性不会被当成附件地址。
 */
private val FILE_ATTR = Regex("""(?i)(?<![\w-])file\s*=\s*"([^"]*)"""")

/** 真正的 src——lookbehind 排除 `data-src`（`-` 也算词边界，不加就会误伤）。 */
private val SRC_ATTR = Regex("""(?i)(?<!data-)\bsrc\s*=\s*"([^"]*)"""")

/** 能直接请求的图片地址：带 scheme，或协议相对的 `//host/…`。 */
private val ABSOLUTE_IMG_SRC = Regex("""^\s*(?:[a-zA-Z][\w+.-]*:|//)""")

/** 属性值里的明文 URL。 */
private val HTTP_VALUE = Regex(""""(http://[^"]*)"""")

/**
 * 连图懒加载：帖子正文里的 `<img>` 一律补 `loading="lazy"`（WebView 即 Chromium，
 * 认这个属性），已有 `loading=` 的标签原样——「大量图片」的页面里，屏外图不再
 * 一次性下载解码，首屏和滚动都只处理视口附近的图。
 */
internal fun lazyLoadImages(body: String): String =
    IMG_TAG.replace(body) { match ->
        val tag = match.value
        if (LOADING_ATTR.containsMatchIn(tag)) tag
        else IMG_OPEN.find(tag)?.let { m ->
            // 在 `<img` 之后立刻插入属性，其余原样
            tag.substring(0, m.range.last + 1) + " loading=\"lazy\"" + tag.substring(m.range.last + 1)
        } ?: tag
    }

internal class ArticleScrollRestore(private val savedY: Int) {
    private var ready = false

    fun onPageReady(): Int? {
        if (ready) return null
        ready = true
        return savedY.coerceAtLeast(0)
    }

    fun onScroll(y: Int): Int? = if (ready) y.coerceAtLeast(0) else null
}

@Composable
private fun TextHtmlBody(
    html: String,
    onSwipeBack: () -> Unit,
    onViewChanged: (WebView?) -> Unit,
    initialScrollY: Int,
    onScrollYChanged: (Int) -> Unit,
) {
    val context = LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    // 右滑关闭的阈值从 dp 换算成 px，判定本身是纯函数（articleSwipeCloses）。
    val minDistancePx = with(density) { ARTICLE_SWIPE_MIN_DP.dp.toPx() }
    key(html) { AndroidView(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(PAPER_RGB))
            .pointerInput(html) {
                detectSwipeBack(minDistancePx, minVelocityPx = MIN_FLING_PX_PER_S, onSwipe = onSwipeBack)
            },
        factory = {
            val scrollRestore = ArticleScrollRestore(initialScrollY)
            object : WebView(context) {
                override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
                    super.onScrollChanged(left, top, oldLeft, oldTop)
                    scrollRestore.onScroll(top)?.let(onScrollYChanged)
                }
            }.apply {
                // 纸面白而不是透明：深色屏幕上透明=黑底，而帖子正文没声明颜色（天生黑字）。
                setBackgroundColor(PAPER_RGB.toInt())
                // JS 开回来（A40「文章页图片经常没有」，修 1312b454 的一刀切）：
                // 1312b454 为去「论坛脚本噪音」把 JS 整个关了，顺带把 Discuz 懒加载脚本也关了——
                // 帖子图的真地址在 data-src，靠页面脚本换进 src，关掉后满页只剩 blank 占位图。
                // 噪音的另一半（相对地址、明文 http）已在 normalizeBodyImages/TEXT_BODY_BASE_URL
                // 端上修掉，脚本报错少了；再出声就按 console 过滤，而不是把显示功能陪葬。
                @SuppressLint("SetJavaScriptEnabled")
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                // DOM storage 开着：论坛懒加载/表情脚本会用到；正文 WebView 不进历史、
                // 不共享给别的页面，风险面仅限这一个数据目录。
                settings.domStorageEnabled = true
                // 大量图片的正文页：保留 Chromium 默认磁盘缓存（不设 LOAD_NO_CACHE），
                // 重复进同一篇不再重新下载图片。
                settings.userAgentString = settings.userAgentString + " " + HttpUtils.getUserAgentSuffix(context)
                // 正文里的链接点击一律吞掉：帖子链接指向论坛/外链，喂给外部浏览器既跳走
                // 又可能带上本机标识；锚点跳转同样不影响（页面内容是自包含的）。
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        val restore = {
                            view.post {
                                if (view.isAttachedToWindow) {
                                    scrollRestore.onPageReady()?.let { view.scrollTo(0, it) }
                                }
                            }
                            Unit
                        }
                        if (android.os.Build.VERSION.SDK_INT >= 23) {
                            view.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
                                override fun onComplete(requestId: Long) = restore()
                            })
                        } else {
                            restore()
                        }
                    }
                }
                // 只在创建时加载，确认框等状态变化不能重置选区和滚动位置。
                loadDataWithBaseURL(TEXT_BODY_BASE_URL, articleBodyHtml(html), "text/html", "utf-8", null)
                onViewChanged(this)
            }
        },
        // 离页时把 WebView 从窗口解绑再销毁：只靠 GC 收 WebView 会在「大量文字+图片」
        // 的页面上留驻渲染内存（反复进出文章页后崩溃的正路之一）。
        onRelease = { view ->
            onViewChanged(null)
            view.stopLoading()
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            view.destroy()
        },
    ) }
}

/** 右滑关闭文章页的滑动阈值：横向位移至少这么多 dp。 */
internal const val ARTICLE_SWIPE_MIN_DP = 60f

/** 最低横向速度（px/s）：慢蹭的横移多半是误触，不给关页。 */
private const val MIN_FLING_PX_PER_S = 600f

/**
 * 右滑是否应关闭文章页（纯函数，ScreeningTextBodyTest 钉桩）：
 * 终点相对起点横移超过 [minDistancePx] 且平均速度超过 [minVelocityPx] 才算。
 * 用户口径：「只有文章页右滑是关闭文章页」——整页右滑都算，不限左缘起手。
 */
internal fun articleSwipeCloses(
    dx: Float,
    velocityPxPerS: Float,
    minDistancePx: Float,
    minVelocityPx: Float,
): Boolean = dx >= minDistancePx && velocityPxPerS >= minVelocityPx

/**
 * 手势侦测（挂在 pointerInput 的 PointerInputScope 上）：把 pointer 事件里的
 * 横移/速度喂给 [articleSwipeCloses]。WebView 自己的纵向滚动不受影响——
 * 只在「明显横向」时判定关闭一次。用 Initial pass 观察即可：
 * 不与 WebView 子 view 争消费权，判定只看不吃事件。
 */
private suspend fun PointerInputScope.detectSwipeBack(
    minDistancePx: Float,
    minVelocityPx: Float,
    onSwipe: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
        var downX = down.position.x
        var downTime = System.nanoTime()
        var fired = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.none { it.pressed }) break
            if (fired) continue
            val change = event.changes.firstOrNull() ?: break
            val dx = change.position.x - downX
            val dtSeconds = (System.nanoTime() - downTime) / 1_000_000_000f
            val velocity = if (dtSeconds > 0f) dx / dtSeconds else 0f
            // 只有明显横向（位移+速度都达标）才判关闭；纯竖滑 dx 不够，永远不会触发。
            if (articleSwipeCloses(dx, velocity, minDistancePx, minVelocityPx)) {
                fired = true
                onSwipe()
            }
        }
    }
}

/**
 * 正文摘录：只取可读文字，交给对话当草稿。用户发送前能看到并编辑，
 * 所以这里不做摘要也不截断成半句——去掉标签、折叠空白，最多 [max] 字。
 */
internal fun htmlExcerpt(html: String, max: Int = 240): String {
    val text = html
        .replace(Regex("""(?is)<(script|style)[^>]*>.*?</\1>"""), " ")
        .replace(Regex("""(?s)<[^>]+>"""), " ")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace(Regex("""\s+"""), " ")
        .trim()
    return if (text.length <= max) text else text.take(max).trimEnd() + "…"
}
