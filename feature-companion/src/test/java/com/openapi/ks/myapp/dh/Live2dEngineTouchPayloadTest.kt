package com.openapi.ks.myapp.dh

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.openapi.ks.dh.EngineAssets
import com.openapi.ks.myapp.avatar.AvatarTouch
import com.openapi.ks.myapp.avatar.AvatarTouchKind
import com.openapi.ks.myapp.avatar.TouchResult
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * 双源仲裁在**真实引擎路径**上的效果（§3.5「改名 + 换源」的落地证据）。
 *
 * [TouchDeclarationSourcePolicyTest] 钉的是纯仲裁；这里钉「仲裁真的决定了 onTouch」——
 * 包事实从设备目录读（Robolectric 的 cacheRoot，与 [Live2dPresentModelsGateTest] 同款播种），
 * 服务端声明经 [Live2dDigitalHumanEngine.setTouchPayload] 喂进来。
 *
 * 判据用**区 id**：`onTouch` 回 `Handled(zoneId)`，所以区 id 出现哪个源的值，就直接暴露
 * 哪个源在生效。「两个源同字段不同值都生效」是 NyaDeskPet 0-vs-3000 的下场，这里钉死它。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class Live2dEngineTouchPayloadTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        DhLabBootstrap.resetForTests()
        DhLabBootstrap.ensureDefaults()
    }

    /**
     * 播一个最小形象包：model3 只注册 `blush`（脸轴可变的资产事实）+ 一个 `HitAreas.Id`，
     * wardrobe-spec 声明**全区 id="head"** 且 cycle face。
     */
    private fun seedPack(hitAreaId: String = "Tail") {
        val root = DhLabBootstrap.assetStore(context).cacheRoot(EngineAssets.LIVE2D)
        val dir = File(root, "ATRI").apply { mkdirs() }
        File(dir, "ATRI.model3.json").writeText(
            """
            {
              "FileReferences": {"Expressions": [{"Name": "base"}, {"Name": "blush"}]},
              "HitAreas": [{"Id": "$hitAreaId", "Name": "尾巴"}]
            }
            """.trimIndent(),
        )
        File(dir, "wardrobe-spec.json").writeText(
            """
            {
              "slots": [
                { "slot": "face", "label": "表情", "region": "head",
                  "variants": [{ "token": "blush", "label": "脸红", "status": "active" }] }
              ],
              "touchReactions": {
                "zones": [
                  { "id": "head", "label": "头", "priority": 0, "rects": [[0, 0, 1, 1]],
                    "reactions": [{ "kind": "cycle", "slot": "face", "weight": 1 }] }
                ]
              }
            }
            """.trimIndent(),
        )
    }

    private fun engineWithPayload(payload: String?): Live2dDigitalHumanEngine {
        // availability 只做一件事：把 hostContext 存进引擎（读包事实用）；native 缺席不影响判定。
        val engine = Live2dDigitalHumanEngine()
        engine.availability(context)
        engine.setTouchPayload(payload)
        return engine
    }

    private fun tap(x: Float, y: Float) = AvatarTouch(x, y, AvatarTouchKind.TAP)

    @Test
    fun `without payload the local wardrobe-spec declaration is the source (现状不变)`() {
        seedPack()
        val engine = engineWithPayload(null)
        // 全区 id="head" 来自 spec：任意处都回 "head"。
        assertEquals(TouchResult.Handled("head"), engine.onTouch(tap(0.5f, 0.9f)))
        engine.release()
    }

    @Test
    fun `payload declaration replaces the spec declaration outright (payload 赢 = 换源不是合并)`() {
        seedPack()
        // payload 用另一个区 id 铺满全区：生效声明若是 spec，回的是 "head"。
        val engine = engineWithPayload(
            """[{"id":"tail","rects":[[0,0,1,1]],"reactions":[{"kind":"cycle","slot":"face"}]}]""",
        )
        assertEquals(
            "payload 有则 payload 赢：区 id 必须是 payload 的 tail，不是 spec 的 head",
            TouchResult.Handled("tail"),
            engine.onTouch(tap(0.5f, 0.9f)),
        )
        engine.release()
    }

    @Test
    fun `hit_area_ids validated against the pack (Id 存在才放行)`() {
        seedPack(hitAreaId = "Tail")
        val ok = engineWithPayload(
            """[{"id":"tail","rects":[[0,0,1,1]],"hit_area_ids":["Tail"],"reactions":[{"kind":"cycle","slot":"face"}]}]""",
        )
        assertEquals(TouchResult.Handled("tail"), ok.onTouch(tap(0.5f, 0.9f)))
        ok.release()

        // 包里没有这个 Id → 坏声明：报错不静默，也不回退 spec（见下一条的同一条纪律）。
        val bad = engineWithPayload(
            """[{"id":"tail","rects":[[0,0,1,1]],"hit_area_ids":["Nope"],"reactions":[{"kind":"cycle","slot":"face"}]}]""",
        )
        assertEquals(TouchResult.Ignored, bad.onTouch(tap(0.5f, 0.9f)))
        bad.release()
    }

    @Test
    fun `broken payload does NOT silently fall back to the wardrobe-spec source`() {
        seedPack()
        // 坏 kind：若实现「payload 坏了就用 spec」，这里会回 spec 的 "head"——两源都在决定 = 漂移。
        val engine = engineWithPayload(
            """[{"id":"tail","rects":[[0,0,1,1]],"reactions":[{"kind":"bogus","slot":"face"}]}]""",
        )
        assertEquals(
            "坏 payload 必须报错退兜底分区，不能悄悄换成 spec 生效",
            TouchResult.Ignored,
            engine.onTouch(tap(0.5f, 0.9f)),
        )
        engine.release()
    }

    @Test
    fun `empty payload array means undeclared, so the spec source still rules`() {
        seedPack()
        val engine = engineWithPayload("[]")
        assertEquals(TouchResult.Handled("head"), engine.onTouch(tap(0.5f, 0.9f)))
        engine.release()
    }
}
