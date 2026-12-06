package com.openapi.feature.video.screening

/**
 * 图集展示样式（用户 2026-12-06 item 11：「展示样式增加图集展示效果像收纳盒那种左右滑看
 * 下一个，表格展示效果，点击都支持放大，左右滑仍然是前后一张，退出到前一种展示样式下」）。
 *
 * 三种都是同一份 [RemoteEntry] 列表的视图，不改数据、不改全屏缩略/翻页语义：
 * - [BOXED] 收纳盒：横向 Pager，当前一张完整显示、左右露出邻张边缘，像从盒子里抽出卡；
 * - [TABLE] 表格：等宽等高三列，紧凑、无标题，适合扫一眼整册构图；
 * - [WATERFALL] 瀑布流：迁来时的现状（三列、标题压图、图下带 URL）。
 *
 * 选择持久化：同一台设备下次进册沿用上次的样式（[GALLERY_MODE_PREF_KEY]）。
 */
internal enum class GalleryDisplayMode(val label: String) {
    BOXED("收纳盒"),
    TABLE("表格"),
    WATERFALL("瀑布流"),
}

internal const val GALLERY_PREFS_NAME = "screening_gallery"
internal const val GALLERY_MODE_PREF_KEY = "display_mode"

/**
 * 偏好值 → 样式。未知/空值回到 [default]，不因为以后删掉某个模式就让整页起不来。
 * 纯函数，JVM 单测见 `ScreeningGalleryModesTest`。
 */
internal fun galleryDisplayMode(
    saved: String?,
    default: GalleryDisplayMode = GalleryDisplayMode.BOXED,
): GalleryDisplayMode =
    GalleryDisplayMode.entries.firstOrNull { it.name == saved } ?: default
