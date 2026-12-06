package com.openapi.feature.video.screening

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pins image paging and full resolution behavior in the Lightbox. */
class ScreeningGalleryPagingTest {

    private fun shot(actionUrl: String, imageUrl: String? = "https://img.test/thumb.jpg") =
        RemoteEntry(
            key = "shot",
            title = "一张",
            description = "",
            imageUrl = imageUrl,
            ratio = 1f,
            actionUrl = actionUrl,
            needsLazyUrl = false,
            channelParam = null,
            isImageCard = false,
        )

    @Test
    fun `全屏大图优先 actionUrl 原图，没有才退回缩略 imageUrl`() {
        assertEquals("https://img.test/full.jpg", lightboxImageUrl(shot("https://img.test/full.jpg")))
        assertEquals("https://img.test/thumb.jpg", lightboxImageUrl(shot("", "https://img.test/thumb.jpg")))
        assertNull(lightboxImageUrl(shot("", null)))
    }

    @Test
    fun `续取 key 是当前张的 actionUrl，空地址不发无意义的请求`() {
        assertEquals("https://img.test/full.jpg", galleryTailItemUrl(shot("https://img.test/full.jpg")))
        assertNull(galleryTailItemUrl(shot("")))
        assertNull(galleryTailItemUrl(null))
    }

    @Test
    fun `store 的续取方法走 img item page 接口，参数顺序跟旧页一致`() {
        val store = File("src/main/java/com/openapi/feature/video/screening/ScreeningFeedStore.kt").readText()
        val body = bodyOf(store, "suspend fun imageItemPage(")
        assertTrue("imageItemPage 必须走 API_IMG_ITEM_PAGE_URL", body.contains("Constants.API_IMG_ITEM_PAGE_URL"))
        assertTrue("参数顺序为 start、itemUrl",
            Regex("""API_IMG_ITEM_PAGE_URL,\s*start,\s*itemUrl""").containsMatchIn(body))
    }

    @Test
    fun `Lightbox 尾部触发续取且册内网格保留缩略图接口`() {
        val text = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        val gallery = bodyOf(text, "internal fun ScreeningGallery(")
        assertTrue(gallery.contains("store.albumImages("))
        assertTrue(gallery.contains("store.imageItemPage("))
        assertTrue(gallery.contains("galleryTailItemUrl("))
        val lightbox = bodyOf(text, "internal fun Lightbox(")
        assertTrue(lightbox.contains("let(onTail)"))
        assertFalse(lightbox.contains("EntryCover("))
        // 三种详情样式各自渲染，原图地址都过 lightboxImageUrl（2026-12-06 样式搬到详情页）。
        val swipe = bodyOf(text, "private fun SwipeDetail(")
        assertTrue(swipe.contains("lightboxImageUrl(shot)"))
        assertTrue(bodyOf(text, "private fun BoxedDetail(").contains("lightboxImageUrl(shot)"))
        assertTrue(bodyOf(text, "private fun WaterfallDetail(").contains("lightboxImageUrl(shot)"))
        val grid = bodyOf(text, "private fun AlbumContents(")
        assertTrue(grid.contains("EntryCover(shot,"))
        assertFalse(grid.contains("imageItemPage"))
    }

    @Test
    fun `看图页单指不消费事件——翻页归 pager，双指才做缩放`() {
        // 用户 2026-12-04「图集页图片不能访问，但应该支持滑动，现在无法滑动」。
        // 根因：detectTransformGestures 在页面层把任何拖动（含单指）都消费掉，
        // HorizontalPager 收不到事件，翻页整条死。守卫：Lightbox 里不能再有
        // detectTransformGestures；手势循环用 awaitEachGesture，且只在双指或放大态消费。
        val text = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        val swipe = bodyOf(text, "private fun SwipeDetail(")
        assertFalse("大图页不能再吞单指拖动", text.contains("detectTransformGestures"))
        assertTrue("要用 awaitEachGesture 让单指事件穿过", swipe.contains("awaitEachGesture"))
        assertTrue("pager 仍要有滚动开关（放大态才关）", swipe.contains("userScrollEnabled = zoom"))
    }

    private fun bodyOf(text: String, signature: String): String {
        val start = text.indexOf(signature)
        assertTrue("找不到 $signature", start >= 0)
        val next = Regex("\n(internal |private |@)\\S|\\nobject |\\nclass ").find(text, start + signature.length)
        return text.substring(start, next?.range?.first ?: text.length)
    }
}
