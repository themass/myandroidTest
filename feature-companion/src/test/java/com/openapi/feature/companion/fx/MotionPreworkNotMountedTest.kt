package com.openapi.feature.companion.fx

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「R2/R3 是**备料**，粒子通道取数前不许挂进通话页」这条纪律的自动钉子
 * ——替代走查清单里「FX 面板截图顺手记录未挂载」那条手工观察。
 *
 * 为什么必须钉住：b 段判据里 SF fps 是**绝对值**、SIMPLE 档 P95 26ms 无余量。
 * 谁在取数前把 `RevealCaptionText` / `OdometerClock` 接进通话页，通话页就多一条每帧动画，
 * 「6a 粒子通道破没破线」当场问歪，而且从差分曲线上很难看出污染源是这条。
 *
 * **放在 :feature-companion 而不是 :chatkit**（这条本身是踩出来的）：钉子扫的是
 * `CompanionCallScreen.kt`，只有当那个文件是**本任务编译输入**时，改动才会让测试重跑。
 * 放 chatkit 里，通话页改了但 chatkit 没变 → 任务 UP-TO-DATE → 挂载悄悄过关。
 *
 * 挂载的正确时机 = 粒子通道数字收齐、协调线排期时（挂点写在两个组件的 KDoc：
 * `CaptionLine` 换 alpha 动画规格、`CallHeader` 换 CONNECTED 分支）。
 * 那时这条要改成「只许挂在 KDoc 指定的挂点上」，**不是删掉**——删钉子等于抹掉这段历史。
 */
class MotionPreworkNotMountedTest {

    private val repoRoot: File by lazy {
        var dir = File(System.getProperty("user.dir"))
        while (dir != null && !File(dir, "settings.gradle").isFile) {
            dir = dir.parentFile
        }
        checkNotNull(dir) { "cannot locate repo root from ${System.getProperty("user.dir")}" }
    }

    /** 只扫代码行：KDoc 里写「挂载点：CaptionLine」是文档不是调用。 */
    private fun codeLines(text: String): List<String> =
        text.lines().filter { line ->
            val t = line.trim()
            t.isNotEmpty() && !t.startsWith("//") && !t.startsWith("*") && !t.startsWith("/*")
        }

    @Test
    fun `call screen does not reference the pre-work motion components`() {
        val callScreen = File(
            repoRoot,
            "feature-companion/src/main/java/com/openapi/ks/myapp/companion/CompanionCallScreen.kt",
        )
        assertTrue("找不到通话页 $callScreen", callScreen.isFile)
        val lines = codeLines(callScreen.readText())
        for (name in listOf("RevealCaptionText", "OdometerClock", "LineReveal", "TextShimmer", "CallClock")) {
            val hits = lines.filter { it.contains(name) }
            assertTrue(
                "$name 已进通话页（$hits）——取数前不许挂：SF fps 是绝对值判据，" +
                    "先确认 b 段数字收齐再挂，并把这条钉子改成「只挂在 KDoc 指定的挂点上」",
                hits.isEmpty(),
            )
        }
    }

    @Test
    fun `no other production surface references them either`() {
        // 挂点不止通话页一处：任何生产代码引到它们，同样污染读数或让未转正的东西提前上线。
        val roots = listOf(
            "feature-companion/src/main",
            "app/src/main",
            "feature-chat/src/main",
        )
        val offenders = mutableListOf<String>()
        for (root in roots) {
            val dir = File(repoRoot, root)
            if (!dir.isDirectory) continue
            val files: List<File> = dir.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .toList()
            for (f in files) {
                codeLines(f.readText())
                    .filter { it.contains("RevealCaptionText") || it.contains("OdometerClock") }
                    .forEach { offenders += "${f.path}: $it" }
            }
        }
        assertTrue("备料被挂载了：$offenders", offenders.isEmpty())
    }

    /**
     * 正控制：上面两条是「扫不到才算过」，**扫不动也会过**——所以钉一条必须扫得到的。
     * 路径写错、行过滤太狠、组件搬家，都会让前两条空过，这条立刻红。
     */
    @Test
    fun `the scanner really reads the chatkit component sources`() {
        val dir = File(repoRoot, "chatkit/src/main/java/com/openapi/chatkit/message")
        val render = File(dir, "RevealRender.kt")
        val motion = File(dir, "RevealMotion.kt")
        assertTrue("找不到渲染层 $render", render.isFile)
        assertTrue("找不到决策层 $motion", motion.isFile)
        val renderLines = codeLines(render.readText())
        assertTrue(
            "扫描器读不到 RevealCaptionText 声明（扫描本身坏了，前两条会空过）",
            renderLines.any { it.contains("fun RevealCaptionText(") },
        )
        assertTrue(
            "扫描器读不到 OdometerClock 声明",
            renderLines.any { it.contains("fun OdometerClock(") },
        )
        assertTrue(
            "扫描器读不到 CallClock 声明",
            codeLines(motion.readText()).any { it.contains("object CallClock") },
        )
    }
}
