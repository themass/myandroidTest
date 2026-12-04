package com.openapi.feature.video.screening

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「和角色聊这篇」交给对话的是可读文字，不是 HTML 标签；用户发送前还能编辑。 */
class HtmlExcerptTest {
    @Test
    fun stripsTagsScriptsAndCollapsesWhitespace() {
        val html = "<html><head><style>p{color:red}</style></head><body><p>第一段&nbsp;文字</p><script>x()</script><p>第二段 &amp; 符号</p></body></html>"
        assertEquals("第一段 文字 第二段 & 符号", htmlExcerpt(html))
    }

    @Test
    fun capsLongTextWithEllipsis() {
        val text = htmlExcerpt("<p>" + "字".repeat(300) + "</p>", max = 50)
        assertTrue(text.length <= 51)
        assertTrue(text.endsWith("…"))
    }
}
