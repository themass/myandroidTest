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
    fun `详情页大图取图片键 img，列表行的文章页 actionUrl 不能当图片`() {
        // 用户 2026-12-07：详情页加载图片的 url 用错了 key。
        // 服务端：img/items/img.json 行 actionUrl=/htm/**.html（文章页），img=封面；
        // img/item/page.json 行把 picUrl 同时写进 img 与 actionUrl，所以图片键取 img 优先。
        assertEquals(
            "https://img.test/thumb.jpg",
            lightboxImageUrl(shot("https://site.test/htm/2026/11/6/x/1.html", "https://img.test/thumb.jpg")),
        )
        assertEquals("https://img.test/full.jpg", lightboxImageUrl(shot("https://img.test/full.jpg", null)))
        assertNull(lightboxImageUrl(shot("", null)))
    }

    @Test
    fun `详情页取条目的原图页，列表只走 albumImages`() {
        val text = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        val gallery = bodyOf(text, "internal fun ScreeningGallery(")
        assertTrue("列表取数仍走 albumImages（带 keyword）", gallery.contains("store.albumImages("))
        assertTrue("按被点开的那一条取原图页", gallery.contains("remember(openedPost)"))
        assertTrue("原图页走 item/page.json", gallery.contains("store.imageItemPage("))
        // 原图把 actionUrl 当 itemUrl —— 与旧 ImgItemFragment.getUrl 同一条链
        assertTrue(gallery.contains("openedPost?.actionUrl"))

        val viewer = bodyOf(text, "private fun PostImageViewer(")
        assertTrue("原图页渲染仍由 Lightbox 承担", viewer.contains("Lightbox("))
        assertTrue("翻到尾部续取原图页", viewer.contains("pager.loadMore()"))
        assertTrue("取数中/无图要有明确状态", viewer.contains("正在取这一册的原图"))
        assertTrue("失败可重试", viewer.contains("pager.reload()"))
    }

    @Test
    fun `Lightbox 尾部触发续取且册内网格保留缩略图接口`() {
        val text = File("src/main/java/com/openapi/feature/video/screening/ScreeningGallery.kt").readText()
        val lightbox = bodyOf(text, "internal fun Lightbox(")
        assertTrue(lightbox.contains("let(onTail)"))
        assertFalse(lightbox.contains("EntryCover("))
        // 原图行的 title 是空的：详情页标题要用条目的名字。
        assertTrue(lightbox.contains("title.ifBlank { shot.title }"))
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
    fun `store 的续取方法走 img item page 接口，参数顺序跟旧页一致`() {
        val store = File("src/main/java/com/openapi/feature/video/screening/ScreeningFeedStore.kt").readText()
        val body = bodyOf(store, "suspend fun imageItemPage(")
        assertTrue("imageItemPage 必须走 API_IMG_ITEM_PAGE_URL", body.contains("Constants.API_IMG_ITEM_PAGE_URL"))
        assertTrue("参数顺序为 start、itemUrl",
            Regex("""API_IMG_ITEM_PAGE_URL,\s*start,\s*itemUrl""").containsMatchIn(body))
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
