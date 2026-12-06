package com.openapi.feature.video.screening

/**
 * 图片详情页的浏览样式（用户 2026-12-06 返工：「图片列表页不改，改的是图片详情页，增加
 * 收纳盒和瀑布流和大图滑动的样式选择」）。
 *
 * 三种都是同一份 [RemoteEntry] 列表在**详情层**的视图，不改数据：
 * - [BOXED] 收纳盒：横向 Pager，当前一张完整显示、左右露出邻张边缘；
 * - [WATERFALL] 瀑布流：竖向滚动，一列满宽，滑到哪张就选中哪张；
 * - [SWIPE] 大图滑动：全屏横向 Pager（默认，原有的全屏阅览）。
 *
 * 选择持久化：同一台设备下次进详情沿用上次的样式（[GALLERY_MODE_PREF_KEY]）。
 * 旧版本存过的 `TABLE` 已删除，未知值一律回退默认。
 */
internal enum class GalleryDisplayMode(val label: String) {
    BOXED("收纳盒"),
    WATERFALL("瀑布流"),
    SWIPE("大图滑动"),
}

internal const val GALLERY_PREFS_NAME = "screening_gallery"
internal const val GALLERY_MODE_PREF_KEY = "display_mode"

/**
 * 偏好值 → 样式。未知/空值回到 [default]，不因为以后删掉某个模式就让整页起不来。
 * 纯函数，JVM 单测见 `ScreeningGalleryModesTest`。
 */
internal fun galleryDisplayMode(
    saved: String?,
    default: GalleryDisplayMode = GalleryDisplayMode.SWIPE,
): GalleryDisplayMode =
    GalleryDisplayMode.entries.firstOrNull { it.name == saved } ?: default
