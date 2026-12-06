package com.openapi.feature.video.screening

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * items 11「图集展示样式：收纳盒 / 表格 / 瀑布流」的钉子。
 *
 * 模式解析收成纯函数（未知值必须能回退，不能让删掉一个模式把整页打挂）；
 * 三种样式的接线用结构钉子钉住——漏了任何一个分支，用户切过去就是一片空白。
 */
class ScreeningGalleryModesTest {

    @Test
    fun `三种样式的名字都能解析回来`() {
        assertEquals(GalleryDisplayMode.BOXED, galleryDisplayMode("BOXED"))
        assertEquals(GalleryDisplayMode.TABLE, galleryDisplayMode("TABLE"))
        assertEquals(GalleryDisplayMode.WATERFALL, galleryDisplayMode("WATERFALL"))
    }

    @Test
    fun `空值与未知值回退到收纳盒`() {
        assertEquals(GalleryDisplayMode.BOXED, galleryDisplayMode(null))
        assertEquals(GalleryDisplayMode.BOXED, galleryDisplayMode(""))
        assertEquals(GalleryDisplayMode.BOXED, galleryDisplayMode("removed_mode"))
    }

    @Test
    fun `默认样式可以按调用方指定`() {
        assertEquals(
            GalleryDisplayMode.WATERFALL,
            galleryDisplayMode("removed_mode", default = GalleryDisplayMode.WATERFALL),
        )
    }

    @Test
    fun `图集页三种样式都接上了且模式会持久化`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        assertTrue("切样式条必须在页头", src.contains("GalleryModeBar(mode, changeMode)"))
        assertTrue("收纳盒分支", src.contains("GalleryDisplayMode.BOXED ->"))
        assertTrue("表格分支", src.contains("GalleryDisplayMode.TABLE ->"))
        assertTrue("瀑布流分支", src.contains("GalleryDisplayMode.WATERFALL ->"))
        assertTrue("选择要写回偏好", src.contains("putString(GALLERY_MODE_PREF_KEY"))
        assertTrue("收纳盒用横向 Pager", src.contains("BoxedShotStrip"))
    }

    @Test
    fun `三种样式的点击都走同一个全屏入口`() {
        val src = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        val boxed = bodyOf(src, "private fun BoxedShotStrip")
        assertTrue("收纳盒点卡全屏", boxed.contains("onOpen(page)"))
        val table = bodyOf(src, "private fun ShotTableRow")
        assertTrue("表格点格全屏", table.contains("onOpen(index)"))
        val waterfall = bodyOf(src, "private fun AlbumContents")
        assertTrue("瀑布流点缩略图全屏", waterfall.contains("onOpen(index)"))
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
