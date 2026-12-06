package com.openapi.feature.video.screening

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 图集原生页，三层：频道封面 → 册内条目网格 → 原图阅览。
 *
 * 数据来自真接口，跟旧 View 链逐层对齐：
 * - 频道：`API_IMG_CHANLE_URL`（`vpn.imgchannel`，旧 `ImgChannleBodyFragment`）；
 * - 册内条目：`API_IMG_ITEMS_IMG_URL`（`vpn.imgitems`，旧 `ImgChannelImgListFragment`，
 *   `channel=` 取服务端的 `param` 字段）；
 * - 原图：`API_IMG_ITEM_PAGE_URL?itemUrl=<条目的 actionUrl>`（`vpn.imgitems_item`，旧 `ImgItemFragment`）。
 * 没通就报错误 + 重试，通了没数据就是空——这里没有任何随包样例数据。
 *
 * 与设计稿一致的点：
 * - 封面用三列受控瀑布流（按各自的宽高比），不是等高卡片；
 * - 册内是规则三列网格，点某一条即选中并进它的原图页，返回还在原来的滚动位置（列表状态由
 *   `rememberLazyListState` 持有，没有被重建）；
 * - 原图支持左右滑动、双指缩放、位置计数；缩放后拖动查看细节。
 */
@Composable
internal fun ScreeningGallery(
    store: ScreeningFeedStore,
    /** 从首页图片卡进来时带的频道；null 就直说没有可看的频道，不演样例。 */
    channelParam: String?,
    onExit: () -> Unit,
) {
    var album by remember { mutableStateOf<RemoteEntry?>(null) }
    val coverState = rememberLazyListState()


    val pagerScope = rememberCoroutineScope()
    val covers = remember(channelParam) {
        // 图集列表级不带搜索：旧 ImgChannleBodyFragment 的 URL 就没有 keyword 槽位，
        // 服务端这个接口也从没按 keyword 查过——搜索只接在真正支持的四个列表页上。
        FeedPager(pagerScope, fetch = { start, _ -> store.albums(channelParam ?: "", start) })
    }
    val selected = album
    // items 8（2026-12-06「图集详情页，默认选中第一张」）：进册默认第 1 张带选中描边，
    // 点任意一张即选中并全屏；从全屏回来保留选中态。索引按行号算术，不再 indexOf（重复条目会永远命中第一处）。
    var selectedShot by remember(selected?.key) { mutableIntStateOf(0) }
    // 被点开的那一条（图集库里的「一篇」）。旧 ImgItemFragment 拿它的 actionUrl 当
    // itemUrl 再去取原图页——列表行自己的 actionUrl 是文章页（/htm/[*].html），不是图片。
    var openedPost by remember(selected) { mutableStateOf<RemoteEntry?>(null) }
    val shots = remember(selected) {
        FeedPager(pagerScope, fetch = { start, keyword ->
            // 册内列表只走 img/items/img.json（带词搜索也在这条链上）。
            store.albumImages(selected?.imageListKey() ?: "", start, keyword)
        })
    }
    // 详情页的原图：img/item/page.json?itemUrl=<被点开那条的 actionUrl>。
    // 服务端（DataImgServiceImpl.getImgItem）把这些行写成 actionUrl=img=picUrl。
    val postImages = remember(openedPost) {
        val itemUrl = openedPost?.actionUrl?.takeIf { it.isNotBlank() }
        FeedPager(pagerScope, fetch = { start, _ ->
            if (itemUrl == null) ScreeningFeedStore.Page(emptyList(), nextStart = null, hasMore = false)
            else store.imageItemPage(itemUrl, start)
        })
    }
    // 没有频道参数或没有册子参数就没有可请求的 key：不发无意义的请求，直接给空态
    LaunchedEffect(covers, channelParam) { if (channelParam != null) covers.load() }
    LaunchedEffect(shots, selected) { if (selected?.imageListKey() != null) shots.load() }
    LaunchedEffect(postImages, openedPost) { if (openedPost != null) postImages.load() }

    val gridScroll = remember(selected) { LazyListState() }
    // 详情页的浏览样式（收纳盒 / 瀑布流 / 大图滑动）：用户返工明确「改的是图片详情页」，
    // 列表页保持迁移时的三列网格。偏好按设备记住。
    val context = androidx.compose.ui.platform.LocalContext.current
    val modePrefs = remember(context) {
        context.getSharedPreferences(GALLERY_PREFS_NAME, android.content.Context.MODE_PRIVATE)
    }
    var detailMode by remember {
        mutableStateOf(galleryDisplayMode(modePrefs.getString(GALLERY_MODE_PREF_KEY, null)))
    }
    val changeDetailMode: (GalleryDisplayMode) -> Unit = { next ->
        if (next != detailMode) {
            detailMode = next
            modePrefs.edit().putString(GALLERY_MODE_PREF_KEY, next.name).apply()
        }
    }
    // 从详情退回列表时，列表要滚到刚才看的那张所在行（用户 2026-12-06「选中的图片坐标应该跟着动」）。
    var scrollToShot by remember { mutableIntStateOf(-1) }
    LaunchedEffect(scrollToShot, gridScroll) {
        val target = scrollToShot
        if (target >= 0) {
            scrollToShot = -1
            // 列表第 0 项是册头（封面/骨架），之后一行三张。
            gridScroll.animateScrollToItem(1 + target / ALBUM_COVER_COLUMNS)
        }
    }
    val level = when {
        selected == null -> 0
        openedPost != null -> 2
        else -> 1
    }
    ScreeningBackTransition(
        current = level,
        previous = (level - 1).takeIf { it >= 0 },
        onBack = { if (level == 2) openedPost = null else album = null },
    ) { page, back ->
        when (page) {
            0 -> AlbumCovers(covers, coverState, onOpen = { album = it }, onExit = onExit)
            1 -> selected?.let { book ->
                AlbumContents(
                    book, shots, gridScroll,
                    selectedIndex = selectedShot,
                    onBack = back,
                    onSelect = { index -> selectedShot = index },
                    onOpen = { index ->
                        selectedShot = index
                        openedPost = shots.items.getOrNull(index)
                    },
                )
            }
            2 -> openedPost?.let { post ->
                PostImageViewer(
                    post = post,
                    pager = postImages,
                    mode = detailMode,
                    onModeChange = changeDetailMode,
                    onClose = {
                        scrollToShot = selectedShot
                        openedPost = null
                    },
                )
            }
        }
    }
}

/**
 * 首页图片频道卡 → 图集列表的分页参数。
 * 旧页面 `ImgChannleBodyFragment` 用的就是 actionUrl query 里的 `channel=`，跟它取同一个值。
 */
internal fun RemoteEntry.galleryChannelParam(): String? = channelParam

/**
 * 一册图集 → 册内图片的分页参数。
 * 旧页面 `ImgChannelImgListFragment.getUrl` 传的是 `vo.param`，不是 actionUrl 里那个 `channel=`，
 * 所以优先 [RemoteEntry.param]，没有才退回 actionUrl 的参数。
 */
internal fun RemoteEntry.imageListKey(): String? = param ?: channelParam

/**
 * 详情页的图片地址键：服务端把 `imgitems_item.picUrl`（真正的图片）同时写进
 * `RecommendVo.img` 与 `RecommendVo.actionUrl`（见 testserverV
 * `DataImgServiceImpl.getImgItem(url, param)`）；而**列表行**（`img/items/img.json`）
 * 只有 `img` 是图片，`actionUrl` 是文章页路径（`/htm/[*].html`），只能当 itemUrl 用。
 * 所以图片一律先取 [RemoteEntry.imageUrl]，actionUrl 仅在 img 缺失时兜底。
 */
internal fun lightboxImageUrl(shot: RemoteEntry): String? =
    shot.imageUrl?.takeIf { it.isNotBlank() } ?: shot.actionUrl?.takeIf { it.isNotBlank() }

/**
 * 封面瀑布流的列数。旧 View 版图集（`ImgChannleBodyFragment` 那条链）网格 span 本来就是 3，
 * Compose 迁移时手写瀑布流写成 2 列，和旧版、和同 App 其它图集页都对不上（台账 A27）。
 * 抽成常量 + [albumCoverColumn] 纯函数：列分配是纯索引算术，能被 JVM 单测钉住。
 */
internal const val ALBUM_COVER_COLUMNS = 3

/** 第 [index] 个封面落在哪一列：按列轮转，列内保持服务端返回顺序。 */
internal fun albumCoverColumn(index: Int): Int = index % ALBUM_COVER_COLUMNS

/** 第 [column] 列的封面（保持原顺序）。[items] 为服务端返回的完整列表。 */
internal fun <T> albumCoverColumnItems(items: List<T>, column: Int): List<T> =
    items.filterIndexed { index, _ -> albumCoverColumn(index) == column }

@Composable
private fun AlbumCovers(pager: FeedPager, state: LazyListState, onOpen: (RemoteEntry) -> Unit, onExit: () -> Unit) {
    val listState = state
    val seen = remember { mutableSetOf<String>() }
    feedShouldLoadMore(listState, pager)
    val shown = pager.items
    FeedListShell(
        pager = pager,
        state = listState,
        title = "图集",
        onBack = onExit,
        detail = feedToolbarDetail(pager.loading, shown.size, "本"),
    ) {
        item {
            // 同声音馆：单句限一行，不硬折行（台账 A29）。
            Text("一册一地方，翻到末页。", color = White, fontSize = ScreeningTypography.hero, lineHeight = ScreeningTypography.heroLineHeight,
                fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            FeedError(pager.error, pager::reload)
            Spacer(Modifier.height(12.dp))
            // 首屏加载只留扫光骨架一种信号，不再叠转圈（用户点过名）
            if (pager.loading && shown.isEmpty()) {
                ListSkeleton(Modifier.padding(top = 2.dp), rows = 2, rowHeight = 170.dp)
            }
        }
        if (!pager.loading && shown.isEmpty()) {
            item { Text("这里还没有图集，返回换个频道试试。", Modifier.padding(14.dp), color = Muted) }
        }
        if (shown.isNotEmpty()) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(ALBUM_COVER_COLUMNS) { column ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        albumCoverColumnItems(shown, column).forEachIndexed { index, book ->
                            Column(Modifier.enterFeedItem(seen, book.key, index).pressable(Tile) { onOpen(book) }) {
                                Box(Modifier.fillMaxWidth().aspectRatio(book.ratio.coerceIn(0.6f, 1.7f))) {
                                    EntryCover(book, Modifier.matchParentSize())
                                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33141729), Ink))))
                                    // 三列后列宽只有原来的 2/3：徽标和标题都要收一档，
                                    // 否则 11.sp 徽标加 19.sp 标题会挤在 1/3 屏宽里互相顶掉。
                                    if (book.description.isNotBlank()) {
                                        Text(
                                            book.description,
                                            Modifier.align(Alignment.TopEnd).padding(6.dp)
                                                .background(Ink.copy(alpha = .72f), RoundedCornerShape(5.dp))
                                                .padding(horizontal = 5.dp, vertical = 2.dp),
                                            fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Column(Modifier.align(Alignment.BottomStart).padding(9.dp)) {
                                        Text(book.title, color = White, fontSize = ScreeningTypography.item, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item { FeedEndRow(pager.loading, pager.hasMore, pager::loadMore,
            pager.loading && shown.isEmpty(), empty = shown.isEmpty()) }
    }
}

@Composable
private fun AlbumContents(
    book: RemoteEntry,
    pager: FeedPager,
    state: LazyListState,
    selectedIndex: Int,
    onBack: () -> Unit,
    onSelect: (Int) -> Unit,
    onOpen: (Int) -> Unit,
) {
    val seen = remember { mutableSetOf<String>() }
    feedShouldLoadMore(state, pager)
    val shots = pager.items
    FeedListShell(
        pager = pager,
        state = state,
        title = book.title,
        onBack = onBack,
        detail = feedToolbarDetail(pager.loading, shots.size, "张"),
        // 搜索（用户点名）：对齐旧 ImgChannelImgListFragment——img/items/img.json 带 keyword。
        searchable = true,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp),
    ) {
        item {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 11f).clip(RoundedCornerShape(12.dp, 32.dp, 12.dp, 12.dp))) {
                EntryCover(book, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Ink))))
                Column(Modifier.align(Alignment.BottomStart).padding(19.dp)) {
                    Text(book.title, color = White, fontSize = ScreeningTypography.featureTitle, lineHeight = ScreeningTypography.featureTitleLineHeight, fontWeight = FontWeight.Black,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (book.description.isNotBlank()) Text(book.description, color = Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            FeedError(pager.error, pager::reload)
            // 同列表页：首屏等待只留扫光骨架，不叠第二个转圈
            if (pager.loading && shots.isEmpty()) {
                ListSkeleton(rows = 2, rowHeight = 120.dp)
            }
        }
        // 空态按搜索态分支（用户 2026-11-26：搜 0 结果仍印列表口径，看不出是「没搜到」）。
        if (!pager.loading && shots.isEmpty()) item { Text(feedEmptyCopy(pager.keyword, "这一册还没有图片，返回换一册。"), Modifier.padding(14.dp), color = Muted) }
        // 列表页固定为迁移时的三列网格（用户 2026-12-06：「图片列表页不改」）；
        // 收纳盒 / 瀑布流 / 大图滑动的选择属于详情页，见 [Lightbox]。
        itemsIndexed(shots.chunked(ALBUM_COVER_COLUMNS)) { rowIndex, row ->
            val rowStart = rowIndex * ALBUM_COVER_COLUMNS
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEachIndexed { column, shot ->
                        val index = rowStart + column
                        val selected = index == selectedIndex
                        Column(Modifier.weight(1f).enterFeedItem(seen, shot.key, column)) {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(1f)
                                    // items 8：选中描边（默认第一张）。clip 在 border 之前，
                                    // 描边跟着缩略图的圆角走，不会露出直角。
                                    .clip(RoundedCornerShape(7.dp))
                                    .then(
                                        if (selected) Modifier.border(2.dp, Mint, RoundedCornerShape(7.dp))
                                        else Modifier,
                                    )
                                    .pressable(RoundedCornerShape(7.dp)) { onSelect(index); onOpen(index) },
                            ) {
                                EntryCover(shot, Modifier.matchParentSize())
                                if (shot.title.isNotBlank()) {
                                    Text(
                                        shot.title,
                                        Modifier.align(Alignment.BottomStart).fillMaxWidth()
                                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3141729))))
                                            .padding(horizontal = 6.dp, vertical = 5.dp),
                                        color = White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            // items 9（用户 2026-12-06「图片下展示图片URL吧」）：每张图下方一行原始地址，
                            // 用户能判断「是没图 / 是地址坏了 / 是网络到不了那个站」。可长按选中复制。
                            // 只展示真正的图片键（img）；服务端图集条目目前多为空 pic，就如实写「无图片地址」。
                            ShotUrlCaption(shot.imageUrl)
                        }
                    }
                    repeat(ALBUM_COVER_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
                // AD3：图集正文列表此前无槽（旧 native 通路早已注释停用，台账 §4.2）。
                if (row.isNotEmpty()) FeedGridAdSlot(rowStart + row.size - 1)
            }
            Spacer(Modifier.height(10.dp))
        }
        item { FeedEndRow(pager.loading, pager.hasMore, pager::loadMore, empty = shots.isEmpty()) }
    }
}

/** 缩略图下方的一行原始图片地址（items 9）。可选中复制，方便用户/客服核对源站。 */
@Composable
private fun ShotUrlCaption(url: String?) {
    androidx.compose.foundation.text.selection.SelectionContainer {
        Text(
            text = url?.takeIf { it.isNotBlank() } ?: "无图片地址",
            color = Muted,
            fontSize = 9.sp,
            lineHeight = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 3.dp),
        )
    }
}

/**
 * 图片详情页的数据入口（用户 2026-12-07「详情页加载图片的 url 用错了 key」）。
 *
 * 目录层（`img/items/img.json`）的每一行是图库里的一「篇」（`vpn.imgitems`）：
 * `img` = 封面，`actionUrl` = 文章页 `/htm/[*].html`。真正的大图在
 * `vpn.imgitems_item.picUrl`，由 `img/item/page.json?itemUrl=<actionUrl>` 下发，
 * 服务端把它同时写进 `img` 与 `actionUrl` ——旧 ImgItemFragment 也是先取这一页再全屏。
 * 上一版直接拿列表行的 actionUrl 当图片地址，等于让 Glide 去解一个 HTML 页。
 */
@Composable
private fun PostImageViewer(
    post: RemoteEntry,
    pager: FeedPager,
    mode: GalleryDisplayMode,
    onModeChange: (GalleryDisplayMode) -> Unit,
    onClose: () -> Unit,
) {
    val images = pager.items
    if (images.isNotEmpty()) {
        Lightbox(
            shots = images,
            start = 0,
            mode = mode,
            onModeChange = onModeChange,
            title = post.title,
            onClose = { onClose() },
            onTail = { pager.loadMore() },
        )
        return
    }
    Box(Modifier.fillMaxSize().background(Ink)) {
        BackHandler { onClose() }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (pager.loading) {
                CircularProgressIndicator(color = Mint)
                Spacer(Modifier.height(12.dp))
                Text("正在取这一册的原图…", color = Muted, fontSize = 13.sp)
            } else {
                Text(
                    pager.error ?: "这一册没有可看的原图。",
                    color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (pager.error != null) TextButton({ pager.reload() }) { Text("重试", color = Mint) }
                    TextButton({ onClose() }) { Text("返回", color = White) }
                }
            }
        }
    }
}

/**
 * 图片详情页（用户 2026-12-06 返工）：**样式选择在这里**，列表页保持三列网格。
 * 三种样式同一份数据：
 * - 收纳盒：横向 Pager，当前一张完整、左右露邻张；
 * - 瀑布流：竖向满宽滚动，滑到哪张就选中哪张；
 * - 大图滑动：全屏横向 Pager（默认），双指缩放。
 * 退出时把当前页号交给调用方，列表据此选中并滚到对应行——「选中的图片坐标跟着动」。
 */
@Composable
internal fun Lightbox(
    shots: List<RemoteEntry>,
    start: Int,
    mode: GalleryDisplayMode,
    onModeChange: (GalleryDisplayMode) -> Unit,
    onClose: (Int) -> Unit,
    onTail: (RemoteEntry) -> Unit,
    /** 原图页的标题（列表行的条目名）；原图行自己的 title 是空的。 */
    title: String = "",
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pager = rememberPagerState(initialPage = start.coerceIn(shots.indices)) { shots.size }
    val waterfallState = rememberLazyListState(initialFirstVisibleItemIndex = start.coerceIn(shots.indices))
    val waterfallCurrent by remember { derivedStateOf { waterfallState.firstVisibleItemIndex.coerceIn(shots.indices) } }
    val current = if (mode == GalleryDisplayMode.WATERFALL) waterfallCurrent else pager.currentPage.coerceIn(shots.indices)
    var chrome by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    // 换张归位缩放；滑到末尾通知调用方续取（收纳盒/大图滑动看 pager，瀑布流看首项）。
    LaunchedEffect(pager.currentPage) {
        zoom = 1f
        pan = Offset.Zero
    }
    LaunchedEffect(current, mode) {
        if (current == shots.lastIndex) shots.lastOrNull()?.let(onTail)
    }
    BackHandler { onClose(current) }
    val scope = rememberCoroutineScope()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when (mode) {
            GalleryDisplayMode.WATERFALL -> WaterfallDetail(
                shots = shots,
                state = waterfallState,
                onTap = { index ->
                    // 点图放大：切到大图滑动并定位到这一张（旧页「点击都支持放大」）。
                    scope.launch { pager.scrollToPage(index) }
                    onModeChange(GalleryDisplayMode.SWIPE)
                    chrome = true
                },
            )
            GalleryDisplayMode.BOXED -> BoxedDetail(
                shots = shots,
                pager = pager,
                onOpen = { index ->
                    scope.launch { pager.scrollToPage(index) }
                    onModeChange(GalleryDisplayMode.SWIPE)
                    chrome = true
                },
            )
            GalleryDisplayMode.SWIPE -> SwipeDetail(
                shots = shots,
                pager = pager,
                zoom = zoom,
                pan = pan,
                onZoom = { zoom = it },
                onPan = { pan = it },
                onToggleChrome = { chrome = !chrome },
            )
        }

        if (chrome) {
            Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .72f), Color.Transparent)))
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onClose(current) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "收起", tint = White)
                    }
                    Column(Modifier.weight(1f)) {
                        val shot = shots[current]
                        Text(title.ifBlank { shot.title }, color = White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${current + 1} / ${shots.size}", color = Muted, fontSize = 12.sp)
                    }
                    if (zoom > 1.01f) TextButton({ zoom = 1f; pan = Offset.Zero }) { Text("还原", color = Mint) }
                }
                // 样式切换条（详情页）：三个等高胶囊，薄荷底表示当前样式。
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GalleryDisplayMode.entries.forEach { option ->
                        val selected = option == mode
                        TextButton(
                            onClick = { onModeChange(option) },
                            shape = RoundedCornerShape(18.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = if (selected) Mint else Color.White.copy(alpha = .14f),
                                contentColor = if (selected) Ink else White,
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 36.dp),
                        ) {
                            Text(
                                option.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .78f))))
                    .navigationBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 下载（items 10）：当前这张的原图直链，带来源站 Referer；
                // 进度/速度就地显示，完成点开系统图库。
                val downloadShot = shots.getOrNull(current)
                val downloadUrl = downloadShot?.let { lightboxImageUrl(it) }
                if (!downloadUrl.isNullOrBlank() && downloadShot != null) {
                    DownloadAction(
                        id = downloadUrl,
                        url = downloadUrl,
                        title = downloadShot.title,
                        referer = downloadShot.baseurl,
                        kind = ScreeningDownloadKind.IMAGE,
                    )
                }
                Spacer(Modifier.weight(1f))
                // 分享（A40 用户 2026-11-26）：发当前这一张的身份地址；没有地址不出现按钮。
                val shareShot = shots.getOrNull(current)
                val shareUrl = shareShot?.let { lightboxImageUrl(it) }
                if (!shareUrl.isNullOrBlank() && shareShot != null) {
                    IconButton(onClick = {
                        com.openapi.common.ui.share.ShareKit.shareText(
                            context, shareUrl, subject = shareShot.title,
                        )
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Send, "分享", tint = White)
                    }
                }
                Text(
                    when (mode) {
                        GalleryDisplayMode.SWIPE -> "双指缩放 · 左右滑动"
                        GalleryDisplayMode.BOXED -> "左右滑动 · 点按放大"
                        GalleryDisplayMode.WATERFALL -> "上下滚动 · 点按放大"
                    },
                    color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

/** 大图滑动：全屏横向 Pager + 双指缩放（原有全屏语义）。 */
@Composable
private fun SwipeDetail(
    shots: List<RemoteEntry>,
    pager: androidx.compose.foundation.pager.PagerState,
    zoom: Float,
    pan: Offset,
    onZoom: (Float) -> Unit,
    onPan: (Offset) -> Unit,
    onToggleChrome: () -> Unit,
) {
    HorizontalPager(
        state = pager,
        userScrollEnabled = zoom <= 1.01f,
        modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onToggleChrome() } },
    ) { page ->
        val shot = shots[page]
        Box(Modifier.fillMaxSize().pointerInput(shot.key) {
            // 用户 2026-12-04「图集页图片不能访问，但应该支持滑动，现在无法滑动」。
            // 根因：以前这页挂的是**变换手势检测器**——它把任何拖动（含单指）都
            // 消费掉，外层 HorizontalPager 在 Main pass 收不到事件，翻页整条是死的
            // （与图片能否访问无关，迁源集起就吞翻页）。改成：单指让给 pager 翻页，
            // 双指才做缩放；放大后单指平移（那时 pager 的 userScrollEnabled 已关）。
            awaitEachGesture {
                awaitFirstDown(pass = PointerEventPass.Main, requireUnconsumed = false)
                var spread = 0f
                var centroid = Offset.Zero
                var lastCount = 0
                while (true) {
                    val event = awaitPointerEvent()
                    val pressed = event.changes.filter { it.pressed }
                    if (pressed.isEmpty()) break
                    if (pressed.size >= 2) {
                        val a = pressed[0].position
                        val b = pressed[1].position
                        val nextSpread = (a - b).getDistance()
                        val nextCentroid = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
                        // lastCount>=2：抬手再落不算新一帧的比例（旧 spread 对新距离
                        // 会算出荒谬倍率，缩放会跳）。
                        if (lastCount >= 2 && spread > 0f && nextSpread > 0f) {
                            onZoom((zoom * (nextSpread / spread)).coerceIn(1f, 4f))
                            if (zoom > 1.01f) onPan(pan + (nextCentroid - centroid))
                        }
                        spread = nextSpread
                        centroid = nextCentroid
                        event.changes.forEach { change -> if (!change.isConsumed) change.consume() }
                    } else if (zoom > 1.01f) {
                        // 放大态的单指：平移看细节。position-previousPosition 不消费，
                        // 平移要自己显式 consume；未放大时整条不碰事件，留给 pager。
                        val change = pressed.first()
                        val delta = change.position - change.previousPosition
                        if (delta != Offset.Zero) {
                            onPan(pan + delta)
                            change.consume()
                        }
                    }
                    lastCount = pressed.size
                }
            }
        }) {
            RemoteCover(
                lightboxImageUrl(shot),
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom; scaleY = zoom
                        translationX = pan.x; translationY = pan.y
                    },
                referer = shot.baseurl,
            )
        }
    }
}

/** 收纳盒：横向 Pager，当前一张完整、左右露邻张边缘，邻张缩小压暗。 */
@Composable
private fun BoxedDetail(
    shots: List<RemoteEntry>,
    pager: androidx.compose.foundation.pager.PagerState,
    onOpen: (Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cardHeight = (maxHeight * 0.72f).coerceAtLeast(220.dp)
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 28.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth().height(cardHeight).align(Alignment.Center),
        ) { page ->
            val shot = shots[page]
            val rawOffset = (pager.currentPage - page) + pager.currentPageOffsetFraction
            val shrink = (if (rawOffset < 0f) -rawOffset else rawOffset).coerceIn(0f, 1f)
            Column(
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = 1f - 0.08f * shrink
                    scaleY = 1f - 0.08f * shrink
                    alpha = 1f - 0.3f * shrink
                },
            ) {
                Box(
                    Modifier.fillMaxWidth().weight(1f)
                        .clip(RoundedCornerShape(18.dp)).background(Lift)
                        .pressable(RoundedCornerShape(18.dp)) { onOpen(page) },
                ) {
                    RemoteCover(lightboxImageUrl(shot), Modifier.matchParentSize(), referer = shot.baseurl)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x33141729), Ink))))
                    Text(
                        "${page + 1} / ${shots.size}",
                        Modifier.align(Alignment.TopEnd).padding(10.dp)
                            .background(Ink.copy(alpha = .66f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        color = White, fontSize = 11.sp,
                    )
                    if (shot.title.isNotBlank()) {
                        Text(
                            shot.title,
                            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp),
                            color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** 瀑布流：竖向满宽滚动，首项即当前选中项。 */
@Composable
private fun WaterfallDetail(
    shots: List<RemoteEntry>,
    state: LazyListState,
    onTap: (Int) -> Unit,
) {
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 96.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(shots.size) { index ->
            val shot = shots[index]
            Box(
                Modifier.fillMaxWidth()
                    .background(Ink)
                    .pressable(RoundedCornerShape(0.dp)) { onTap(index) },
            ) {
                RemoteCover(
                    lightboxImageUrl(shot),
                    Modifier.fillMaxWidth().aspectRatio(3f / 4f),
                    referer = shot.baseurl,
                )
                if (shot.title.isNotBlank()) {
                    Text(
                        shot.title,
                        Modifier.align(Alignment.BottomStart).fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC141729))))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        color = White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
