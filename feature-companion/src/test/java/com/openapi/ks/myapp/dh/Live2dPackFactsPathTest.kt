package com.openapi.ks.myapp.dh

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.openapi.ks.dh.EngineAssets
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 包事实的落点必须与设备布局一致（本刀顺手挖出的**既有 bug**，没有测试摸到过真路径）。
 *
 * `AssetStore.cacheRoot(LIVE2D)` **已经**是 `…/dh-engines/live2d`；`modelDir()` 早先又拼了一次
 * `live2d`，于是读的是 `…/dh-engines/live2d/live2d/ATRI/` —— spec 与 model3 永远读不到，
 * `Facts.declaration` 恒为 null（所有触摸都走兜底分区），`hitAreaIds` 恒为 null
 * （payload 的 `hit_area_ids` 核验也无从做起）。这条测试把两侧钉在一起：
 * 造真目录 → [Live2dPackFacts.load] 必须读到声明与包事实。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Live2dPackFactsPathTest {

    @Test
    fun `modelDir maps to cacheRoot(LIVE2D) slash model, not a doubled live2d segment`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val cacheRoot = com.openapi.ks.dh.AssetStore(context).cacheRoot(EngineAssets.LIVE2D)
        assertEquals(
            "modelDir 不能再拼 live2d（cacheRoot 已经带上了）",
            File(cacheRoot, "ATRI"),
            Live2dPackFacts.modelDir(cacheRoot, "ATRI"),
        )
    }

    @Test
    fun `facts load from the device layout the engine actually passes`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val cacheRoot = com.openapi.ks.dh.AssetStore(context).cacheRoot(EngineAssets.LIVE2D)
        val dir = Live2dPackFacts.modelDir(cacheRoot, "ATRI").apply { mkdirs() }
        File(dir, "ATRI.model3.json").writeText(
            """{"FileReferences":{"Expressions":[{"Name":"blush"}]},"HitAreas":[{"Id":"Head","Name":"头"}]}""",
        )
        File(dir, "wardrobe-spec.json").writeText(
            """
            {
              "slots": [{"slot":"face","label":"表情","region":"head",
                        "variants":[{"token":"blush","label":"脸红","status":"active"}]}],
              "touchReactions": {"zones": [
                {"id":"head","priority":0,"rects":[[0,0,1,1]],
                 "reactions":[{"kind":"cycle","slot":"face"}]}
              ]}
            }
            """.trimIndent(),
        )
        val facts = Live2dPackFacts.load(dir, "ATRI.model3.json")
        assertEquals("errors: ${facts.errors}", emptyList<String>(), facts.errors)
        assertEquals("spec 声明必须读得到", listOf("head"), facts.declaration?.zones?.map { it.id })
        assertEquals("model3 的 HitAreas Id 必须读得到", setOf("Head"), facts.hitAreaIds)
        assertEquals("表情名必须读得到", setOf("blush"), facts.registered)
    }
}
