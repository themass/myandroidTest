package com.openapi.ks.myapp.dh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * [Live2dPackFacts] 从 model3 读 `HitAreas[].Id` 列表——§3.5「新增字段」行的包事实侧。
 *
 * 校验纪律（§3.1b + §3.5）：**只认 `Id`，绝不认 `Name`**——空名/重名塌表是 pixi
 * `InternalModel.ts:170-176` 踩过的坑。这里用临时目录喂真 model3，不依赖设备。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Live2dPackFactsHitAreasTest {

    private fun dir(model3: String, spec: String? = null): File {
        val d = createTempDir()
        File(d, "test.model3.json").writeText(model3)
        spec?.let { File(d, "wardrobe-spec.json").writeText(it) }
        return d
    }

    @Test
    fun `HitAreas Ids are read from model3 into Facts`() {
        val model3 = """
            {
              "FileReferences": {},
              "HitAreas": [
                { "Id": "Head",  "Name": "头部" },
                { "Id": "Body",  "Name": "" },
                { "Id": "HA2",   "Name": "重复名字" },
                { "Id": "HA2b",  "Name": "重复名字" }
              ]
            }
        """.trimIndent()
        val facts = Live2dPackFacts.load(dir(model3), "test.model3.json")
        // Ids 是校验字典——Name 相同不影响（只认 Id，§3.1b）。
        assertEquals(setOf("Head", "Body", "HA2", "HA2b"), facts.hitAreaIds)
    }

    @Test
    fun `empty HitAreas gives empty set`() {
        val model3 = """{"FileReferences": {},"HitAreas": []}"""
        val facts = Live2dPackFacts.load(dir(model3), "test.model3.json")
        assertEquals(emptySet<String>(), facts.hitAreaIds)
    }

    @Test
    fun `missing HitAreas block gives empty set (not null)`() {
        // HitAreas absent = 这个模型没有声明命中区，不等于 model3 读不到（后者是 null）。
        val model3 = """{"FileReferences": {}}"""
        val facts = Live2dPackFacts.load(dir(model3), "test.model3.json")
        assertEquals(emptySet<String>(), facts.hitAreaIds)
    }

    @Test
    fun `unreadable model3 gives null hitAreaIds（无法核验，payload 侧据此报错）`() {
        // model3 文件不存在：hitAreaIds = null，payload 声明了 hit_area_ids 时校验层报错不静默。
        val d = createTempDir()
        val facts = Live2dPackFacts.load(d, "test.model3.json")
        assertNull("unreadable model3 = null, not empty", facts.hitAreaIds)
    }

    @Test
    fun `malformed HitAreas entry is skipped without breaking the rest`() {
        val model3 = """
            {
              "FileReferences": {},
              "HitAreas": [
                { "Id": "Head" },
                42,
                { "Id": "" },
                { "Name": "no_id" },
                { "Id": "Body", "Name": "身体" }
              ]
            }
        """.trimIndent()
        val facts = Live2dPackFacts.load(dir(model3), "test.model3.json")
        // 42（非对象）、Id 空的、缺 Id 的都被跳过；有效的两个进来。
        assertEquals(setOf("Head", "Body"), facts.hitAreaIds)
    }
}

private fun createTempDir(): File {
    val f = File.createTempFile("l2d-facts-", "")
    f.delete()
    f.mkdirs()
    return f
}
