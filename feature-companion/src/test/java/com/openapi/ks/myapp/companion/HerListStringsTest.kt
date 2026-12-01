package com.openapi.ks.myapp.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「她长什么样」两档（本机 / 试验）文案资源的完整性钉（生产纪律：卡片不硬编码中文，
 * 决策层给标识、UI 查 `values/` + `values-zh/`）——与 [FxLabelResourcesTest] 同一条线。
 *
 * 钉三件事：
 * 1. [HerStatusKeys] 的每个标识都在 [HerCardLabels] 里有资源映射（加状态忘了登记必红）；
 * 2. [HerSectionKeys] 的每个分节键同样有映射（按 renderer 分节后，加一节忘了文案必红）；
 * 3. `her_*` 这批键在 `values/`（英文）与 `values-zh/`（中文）里**键集完全一致**，
 *    且英文侧不含中日韩文字——与 P2-14 那条迁移同一口径。
 */
class HerListStringsTest {

    private val resDir: File by lazy {
        val direct = File("src/main/res")
        if (direct.isDirectory) direct else File(repoRoot(), "feature-companion/src/main/res")
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir"))
        while (dir != null && !File(dir, "settings.gradle").isFile) dir = dir.parentFile
        return checkNotNull(dir)
    }

    private fun keysIn(file: File): Set<String> {
        assertTrue("缺资源文件 $file", file.isFile)
        return Regex("<string name=\"([^\"]+)\"").findAll(file.readText()).map { it.groupValues[1] }.toSet()
    }

    private val valuesKeys by lazy { keysIn(File(resDir, "values/her_list.xml")) }
    private val zhKeys by lazy { keysIn(File(resDir, "values-zh/her_list.xml")) }

    @Test
    fun `every status key has a label mapping`() {
        val statuses = setOf(
            HerStatusKeys.LOCAL,
            HerStatusKeys.TRIAL_READY,
            HerStatusKeys.TRIAL_NOT_INSTALLED,
            HerStatusKeys.TRIAL_NEEDS_ENGINE_ASSETS,
        )
        statuses.forEach { key ->
            assertTrue("$key 没有资源映射（HerCardLabels.status）", HerCardLabels.status(key) != null)
        }
    }

    @Test
    fun `every section key has a label mapping`() {
        val sections = setOf(HerSectionKeys.LOCAL, HerSectionKeys.TRIAL_LIVE2D, HerSectionKeys.TRIAL_VRM)
        sections.forEach { key ->
            assertTrue("$key 没有资源映射（HerCardLabels.section）", HerCardLabels.section(key) != null)
        }
    }

    @Test
    fun `values and values-zh carry the same her_list keys`() {
        assertEquals("values/ 与 values-zh/ 的 her_list 键集不一致", valuesKeys, zhKeys)
        assertTrue("her_list 资源为空", valuesKeys.isNotEmpty())
    }

    @Test
    fun `english strings carry no CJK`() {
        val text = File(resDir, "values/her_list.xml").readText()
        val values = Regex("<string name=\"([^\"]+)\">([^<]*)</string>").findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
        values.forEach { (key, value) ->
            assertTrue("$key 的默认（英文）文案含中日韩文字：$value", !value.any { it.code > 0x2E7F })
        }
    }
}
