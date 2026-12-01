package com.openapi.ks.myapp.companion

import com.openapi.feature.companion.fx.FxAssets
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * FX 面板文案资源的完整性钉（生产纪律 2026-11-29：面板不硬编码中文，名字走 string 资源）。
 *
 * 词表（[FxAssets]）加一行而忘了登记资源 label，面板会退回决策层的中文 label——
 * 英文系统上就穿帮。这里钉「白名单 ↔ 资源 map」同一组 id，加特效忘加文案必红。
 */
class FxLabelResourcesTest {

    @Test
    fun `every whitelisted effect has a string-resource label`() {
        val registered = FxAssets.all.map { it.assetId }.toSet()
        assertEquals(
            "FxLabelResources 与特效白名单不一致（新增特效要同步 values/ + values-zh/ 的 fx_label_*）",
            registered,
            FxLabelResources.keys,
        )
    }
}
