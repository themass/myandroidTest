package com.openapi.feature.video.screening

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用户 2026-12-06 返工后的钉子：样式选择只属于**图片详情页**（收纳盒 / 瀑布流 / 大图滑动），
 * 列表页保持迁移时的三列网格；退出详情时列表要跟着选中/滚动。
 */
class ScreeningGalleryModesTest {

    @Test
    fun `三种样式的名字都能解析回来`() {
        assertEquals(GalleryDisplayMode.BOXED, galleryDisplayMode("BOXED"))
        assertEquals(GalleryDisplayMode.WATERFALL, galleryDisplayMode("WATERFALL"))
        assertEquals(GalleryDisplayMode.SWIPE, galleryDisplayMode("SWIPE"))
    }

    @Test
    fun `空值与未知值回退到大图滑动`() {
        assertEquals(GalleryDisplayMode.SWIPE, galleryDisplayMode(null))
        assertEquals(GalleryDisplayMode.SWIPE, galleryDisplayMode(""))
        // 旧版本存过的 TABLE 已删除（用户把样式搬到详情页）。
        assertEquals(GalleryDisplayMode.SWIPE, galleryDisplayMode("TABLE"))
    }

    @Test
    fun `默认样式可以按调用方指定`() {
        assertEquals(
            GalleryDisplayMode.WATERFALL,
            galleryDisplayMode("removed_mode", default = GalleryDisplayMode.WATERFALL),
        )
    }

    @Test
    fun `样式条在详情页 不在列表页`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        val list = bodyOf(src, "private fun AlbumContents")
        assertFalse("列表页不再有样式条", list.contains("GalleryDisplayMode.entries"))
        assertFalse("列表页不再有样式偏好", list.contains("GALLERY_MODE_PREF_KEY"))

        val detail = bodyOf(src, "internal fun Lightbox")
        assertTrue("详情页有样式条", detail.contains("GalleryDisplayMode.entries"))
        assertTrue("详情页三种样式都渲染", detail.contains("GalleryDisplayMode.BOXED ->") &&
            detail.contains("GalleryDisplayMode.WATERFALL ->") && detail.contains("GalleryDisplayMode.SWIPE ->"))
        assertTrue("选择要写回偏好", src.contains("putString(GALLERY_MODE_PREF_KEY"))
    }

    @Test
    fun `退出详情把当前页号交回列表并滚动`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        assertTrue("详情关闭回调带页号", src.contains("onClose: (Int) -> Unit"))
        assertTrue("返回后按页号滚到对应行", src.contains("animateScrollToItem(1 + target / ALBUM_COVER_COLUMNS)"))
        assertTrue("系统返回也走同一出口", src.contains("BackHandler { onClose(current) }"))
    }

    @Test
    fun `三种样式的点击都走同一个全屏入口`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        val boxed = bodyOf(src, "private fun BoxedDetail")
        assertTrue("收纳盒点卡放大", boxed.contains("onOpen(page)"))
        val waterfall = bodyOf(src, "private fun WaterfallDetail")
        assertTrue("瀑布流点图放大", waterfall.contains("onTap(index)"))
        val list = bodyOf(src, "private fun AlbumContents")
        assertTrue("列表页点缩略图进详情", list.contains("onOpen(index)"))
    }

    private fun bodyOf(text: String, fn: String): String {
        val start = text.indexOf(fn)
        assertTrue("找不到 $fn", start >= 0)
        val begin = text.indexOf('{', text.indexOf(')', start))
        assertTrue("$fn 没有函数体", begin >= 0)
        var depth = 0
        var i = begin
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(begin, i + 1)
                }
            }
            i++
        }
        return text.substring(begin)
    }
}
