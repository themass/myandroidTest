package com.openapi.feature.video.screening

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 图集原生页，三层：封面瀑布流 → 图集网格 → 全屏阅览。
 *
 * 数据来自真接口：列表用 `API_IMG_CHANNLE_URL`，册内图片用 `API_IMG_ITEMS_IMG_URL`，
 * 分页参数跟旧页面一致（内页的 `channel=` 取服务端的 `param` 字段，见 `ScreeningFeed.param`）。
 * 没通就报错误 + 重试，通了没数据就是空——这里没有任何随包样例数据。
 *
 * 与设计稿一致的点：
 * - 封面用三列受控瀑布流（按各自的宽高比），不是等高卡片；
 * - 图集内是规则缩略图网格，点第 N 张就从第 N 张全屏，返回还在原来的滚动位置（列表状态由
 *   `rememberLazyListState` 持有，没有被重建）；
 * - 全屏支持左右滑动、双指缩放、位置计数；缩放后拖动查看细节。
 */
@Composable
internal fun ScreeningGallery(
    store: ScreeningFeedStore,
    /** 从首页图片卡进来时带的频道；null 就直说没有可看的频道，不演样例。 */
    channelParam: String?,
    onExit: () -> Unit,
) {
    var album by remember { mutableStateOf<RemoteEntry?>(null) }
    var viewing by remember { mutableStateOf(-1) }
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
    var tailItemUrl by remember(selected) { mutableStateOf<String?>(null) }
    val shots = remember(selected) {
        FeedPager(pagerScope, fetch = { start, keyword ->
            // 尾续只对「没有搜索词」生效（用户 2026-11-26：走到尾续后新搜索被静默丢词——
            // 旧写法只看 tailItemUrl，置位后 keyword 再也进不了请求）。带词一律走回
            // img/items/img.json；回到无词态才继续 item/page.json 的尾续。
            if (albumImagesUseTail(tailItemUrl, keyword)) store.imageItemPage(tailItemUrl!!, start)
            else store.albumImages(selected?.imageListKey() ?: "", start, keyword)
        })
    }
    // 没有频道参数或没有册子参数就没有可请求的 key：不发无意义的请求，直接给空态
    LaunchedEffect(covers, channelParam) { if (channelParam != null) covers.load() }
    LaunchedEffect(shots, selected) { if (selected?.imageListKey() != null) shots.load() }

    val images = shots.items
    val gridScroll = remember(selected) { LazyListState() }
    val level = when {
        selected == null -> 0
        viewing in images.indices -> 2
        else -> 1
    }
    ScreeningBackTransition(
        current = level,
        previous = (level - 1).takeIf { it >= 0 },
        onBack = { if (level == 2) viewing = -1 else album = null },
    ) { page, back ->
        when (page) {
            0 -> AlbumCovers(covers, coverState, onOpen = { album = it }, onExit = onExit)
            1 -> selected?.let { book ->
                AlbumContents(
                    book, shots, gridScroll,
                    selectedIndex = selectedShot,
                    onBack = back,
                    onSelect = { index -> selectedShot = index },
                    onOpen = { index -> selectedShot = index; viewing = index },
                )
            }
            2 -> if (images.isNotEmpty()) Lightbox(images, viewing, onClose = back) { current ->
                galleryTailItemUrl(current)?.let { itemUrl ->
                    tailItemUrl = itemUrl
                    shots.loadMore()
                }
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

/** 全屏原图优先沿用旧页语义；imageUrl 只是网格缩略图。 */
internal fun lightboxImageUrl(shot: RemoteEntry): String? =
    shot.actionUrl.takeIf { it.isNotBlank() } ?: shot.imageUrl?.takeIf { it.isNotBlank() }

/** item/page.json 的 key 是尾部图片行自己的 actionUrl。 */
internal fun galleryTailItemUrl(shot: RemoteEntry?): String? =
    shot?.actionUrl?.takeIf { it.isNotBlank() }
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
    // items 11：展示样式按设备记住（收纳盒 / 表格 / 瀑布流），进册沿用上次的选择。
    val context = androidx.compose.ui.platform.LocalContext.current
    val modePrefs = remember(context) {
        context.getSharedPreferences(GALLERY_PREFS_NAME, android.content.Context.MODE_PRIVATE)
    }
    var mode by remember {
        mutableStateOf(galleryDisplayMode(modePrefs.getString(GALLERY_MODE_PREF_KEY, null)))
    }
    val changeMode: (GalleryDisplayMode) -> Unit = { next ->
        if (next != mode) {
            mode = next
            modePrefs.edit().putString(GALLERY_MODE_PREF_KEY, next.name).apply()
        }
    }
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
            GalleryModeBar(mode, changeMode)
        }
        // 空态按搜索态分支（用户 2026-11-26：搜 0 结果仍印列表口径，看不出是「没搜到」）。
        if (!pager.loading && shots.isEmpty()) item { Text(feedEmptyCopy(pager.keyword, "这一册还没有图片，返回换一册。"), Modifier.padding(14.dp), color = Muted) }
        when (mode) {
            GalleryDisplayMode.BOXED -> if (shots.isNotEmpty()) item {
                BoxedShotStrip(shots, pager, selectedIndex, onSelect, onOpen)
            }
            // 表格：等宽等高三列、只留序号（无标题、无 URL），适合扫构图。
            GalleryDisplayMode.TABLE -> itemsIndexed(shots.chunked(3)) { rowIndex, row ->
                ShotTableRow(row, rowIndex * 3, selectedIndex, seen, onOpen)
                // AD3：图集正文列表此前无槽（旧 native 通路早已注释停用，台账 §4.2）。
                if (row.isNotEmpty()) FeedGridAdSlot(rowIndex * 3 + row.size - 1)
            }
            // 瀑布流：迁来时的现状——三列、标题压图、图下带 URL。
            GalleryDisplayMode.WATERFALL -> itemsIndexed(shots.chunked(3)) { rowIndex, row ->
                val rowStart = rowIndex * 3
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
                                        .pressable(RoundedCornerShape(7.dp)) { onOpen(index) },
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
                                ShotUrlCaption(lightboxImageUrl(shot))
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                    // AD3：图集正文列表此前无槽（旧 native 通路早已注释停用，台账 §4.2）。
                    if (row.isNotEmpty()) FeedGridAdSlot(rowStart + row.size - 1)
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        item { FeedEndRow(pager.loading, pager.hasMore, pager::loadMore, empty = shots.isEmpty()) }
    }
}

/**
 * 展示样式切换条（items 11）。三个等高的胶囊，选中的用薄荷底 + 深色字——
 * 不引入新的视觉语言，和播放条的模式/倍速键同一套。
 */
@Composable
private fun GalleryModeBar(mode: GalleryDisplayMode, onChange: (GalleryDisplayMode) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GalleryDisplayMode.entries.forEach { option ->
            val selected = option == mode
            TextButton(
                onClick = { onChange(option) },
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.textButtonColors(
                    containerColor = if (selected) Mint else Lift,
                    contentColor = if (selected) Ink else Muted,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 40.dp),
            ) {
                Text(
                    option.label,
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

/**
 * 收纳盒（items 11 默认样式）：横向 Pager，当前一张完整显示、左右露出邻张边缘，
 * 邻张缩小压暗——「盒子里还有下一张」一眼可见。吸附对齐（系统默认）。
 *
 * 跟手翻到第几张就记第几张（[onSelect]），切回其它样式时选中态不丢；
 * 临近末尾按 [shots] 剩余量预取分页。
 */
@Composable
private fun BoxedShotStrip(
    shots: List<RemoteEntry>,
    pager: FeedPager,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onOpen: (Int) -> Unit,
) {
    val state = rememberPagerState(
        initialPage = selectedIndex.coerceIn(0, shots.lastIndex.coerceAtLeast(0)),
    ) { shots.size }
    LaunchedEffect(state.settledPage) {
        onSelect(state.settledPage)
        if (state.settledPage >= shots.size - 3) pager.loadMore()
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 卡片高 = 可视宽 × 4/3（竖幅构图的主角），左右各露 36dp 的邻张边缘。
        val cardHeight = (maxWidth - 72.dp) * 4f / 3f
        HorizontalPager(
            state = state,
            contentPadding = PaddingValues(horizontal = 36.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth().height(cardHeight + 24.dp),
        ) { page ->
            val shot = shots[page]
            val rawOffset = (state.currentPage - page) + state.currentPageOffsetFraction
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
                        .pressable(RoundedCornerShape(18.dp)) { onSelect(page); onOpen(page) },
                ) {
                    EntryCover(shot, Modifier.matchParentSize())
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
                ShotUrlCaption(lightboxImageUrl(shot))
            }
        }
    }
}

/** 表格样式（items 11）：等宽等高三列，间距压到 2dp，序号角标代替标题。 */
@Composable
private fun ShotTableRow(
    row: List<RemoteEntry>,
    rowStart: Int,
    selectedIndex: Int,
    seen: MutableSet<String>,
    onOpen: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        row.forEachIndexed { column, shot ->
            val index = rowStart + column
            Box(
                Modifier.weight(1f).aspectRatio(1f)
                    .enterFeedItem(seen, shot.key, column)
                    .clip(RoundedCornerShape(3.dp))
                    .then(
                        if (index == selectedIndex) Modifier.border(2.dp, Mint, RoundedCornerShape(3.dp))
                        else Modifier,
                    )
                    .pressable(RoundedCornerShape(3.dp)) { onOpen(index) },
            ) {
                EntryCover(shot, Modifier.matchParentSize())
                Text(
                    "${index + 1}",
                    Modifier.align(Alignment.TopStart).padding(3.dp)
                        .background(Ink.copy(alpha = .66f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    color = White, fontSize = 9.sp,
                )
            }
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
    Spacer(Modifier.height(2.dp))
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

/** 全屏阅览：滑动换张、双指缩放、单击开关信息、返回收起。 */
@Composable
internal fun Lightbox(
    shots: List<RemoteEntry>,
    start: Int,
    onClose: () -> Unit,
    onTail: (RemoteEntry) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pager = rememberPagerState(initialPage = start.coerceIn(shots.indices)) { shots.size }
    var chrome by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(pager.currentPage) {
        zoom = 1f
        pan = Offset.Zero
        if (pager.currentPage == shots.lastIndex) shots.lastOrNull()?.let(onTail)
    }

    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
        detectTapGestures { chrome = !chrome }
    }) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = zoom <= 1.01f,
            modifier = Modifier.fillMaxSize(),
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
                                zoom = (zoom * (nextSpread / spread)).coerceIn(1f, 4f)
                                if (zoom > 1.01f) pan += nextCentroid - centroid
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
                                pan += delta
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
        if (chrome) {
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .72f), Color.Transparent)))
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "收起", tint = White) }
                Column(Modifier.weight(1f)) {
                    val shot = shots[pager.currentPage.coerceIn(shots.indices)]
                    Text(shot.title, color = White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${pager.currentPage + 1} / ${shots.size}", color = Muted, fontSize = 12.sp)
                }
                if (zoom > 1.01f) TextButton({ zoom = 1f; pan = Offset.Zero }) { Text("还原") }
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
                val downloadShot = shots.getOrNull(pager.currentPage)
                val downloadUrl = downloadShot?.let { lightboxImageUrl(it) }
                if (!downloadUrl.isNullOrBlank()) {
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
                val shareShot = shots.getOrNull(pager.currentPage)
                val shareUrl = shareShot?.let { lightboxImageUrl(it) }
                if (!shareUrl.isNullOrBlank()) {
                    IconButton(onClick = {
                        com.openapi.common.ui.share.ShareKit.shareText(
                            context, shareUrl, subject = shareShot.title,
                        )
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Send, "分享", tint = White)
                    }
                }
                Text("双指缩放 · 左右滑动", color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterVertically))
            }
        }
        if (chrome) {
            // 滑动指示：细线在底部，比圆点更克制。图多的时候细线太密，只画前 20 段。
            val ticks = shots.size.coerceAtMost(20)
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).height(2.dp).fillMaxWidth(0.4f),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                repeat(ticks) { index ->
                    val page = (index.toFloat() * shots.size / ticks).toInt().coerceIn(shots.indices)
                    Box(
                        Modifier.weight(1f).fillMaxHeight().background(
                            if (page == pager.currentPage) Mint else White.copy(alpha = .28f),
                        ),
                    )
                }
            }
        }
        val glow by animateFloatAsState(if (zoom > 1f) 1f else 0f, label = "zoomHint")
        if (glow > 0f && chrome) {
            Text(
                "${(zoom * 100).toInt()}%",
                Modifier.align(Alignment.TopEnd).padding(top = 64.dp, end = 16.dp)
                    .background(Ink.copy(alpha = .7f), RoundedCornerShape(6.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                color = Mint, fontSize = 11.sp,
            )
        }
    }
}
