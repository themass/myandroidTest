package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.TrialModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「试验形象」档的名单纪律（用户 2026-11-30：「把我找给你的以及我们原来有的都要集成」，
 * 看各 renderer 的效果天花板；协调会话：按 renderer 分节、每卡带来源名）。
 *
 * 钉五条：
 * 1. **全量列出**，不受设备已装与否影响：还没装的也列（点了先装再用），否则用户根本
 *    看不到有多少可试的；
 * 2. **名单与服务端完全无关**：这里没有任何 her id / renderer 来自 `/v1/hers`——试验卡
 *    的身份全部来自 [TrialModels]，服务端注册表空或有 100 条都不改变列谁（VM 侧的同一
 *    条钉在 [HerListViewModelTest]）；
 * 3. 分节按 renderer（Live2D / VRM 各一节），每卡带**来源缩写**（非空）；
 * 4. 角标只有「试验 / 试验 · 已就绪」——没有「已发布」这种服务端语义，也不进名册；
 * 5. id 不重复（两档、两 renderer 之间都不撞），且每个 live2d 试验 id 都在加载白名单里
 *    （否则偏好了也加载不出来）。
 */
class HerTrialCardsTest {

    @Test
    fun `every trial model is listed regardless of what is installed`() {
        assertEquals(TrialModels.ALL.size, trialHerCards(ready = emptySet()).size)
        assertEquals(TrialModels.ALL.size, trialHerCards(ready = setOf("Hiyori", "Haru")).size)
    }

    @Test
    fun `roster order and ids come from the local list - never the server`() {
        val cards = trialHerCards(ready = emptySet())
        assertEquals(TrialModels.ALL.map { it.id }, cards.map { it.modelDir })
        // 试验卡没有 her id 可用：它不是 ca_her_pack，进不了详情抽屉，也没有发布态。
        cards.forEach { card ->
            assertTrue("${card.modelDir} 没有来源缩写", card.source.isNotBlank())
            assertTrue(
                "${card.modelDir} 状态标识必须是试验语义",
                card.statusKey == HerStatusKeys.TRIAL_NOT_INSTALLED ||
                    card.statusKey == HerStatusKeys.TRIAL_READY,
            )
        }
    }

    @Test
    fun `sections split by renderer`() {
        val cards = trialHerCards(ready = emptySet())
        val live2d = cards.filter { it.sectionKey == HerSectionKeys.TRIAL_LIVE2D }
        val vrm = cards.filter { it.sectionKey == HerSectionKeys.TRIAL_VRM }
        assertEquals(
            TrialModels.ALL.count { it.renderer == DhEngineId.LIVE2D },
            live2d.size,
        )
        assertEquals(TrialModels.ALL.count { it.renderer == DhEngineId.VRM }, vrm.size)
        assertTrue("live2d 试验模型要够多（用户：数量优先）", live2d.size >= 12)
        assertTrue("VRM 也要有一节", vrm.isNotEmpty())
    }

    @Test
    fun `ready models carry the ready badge only`() {
        val cards = trialHerCards(ready = setOf("Haru"))
        assertEquals(HerStatusKeys.TRIAL_READY, cards.first { it.modelDir == "Haru" }.statusKey)
        assertEquals(
            HerStatusKeys.TRIAL_NOT_INSTALLED,
            cards.first { it.modelDir == "Mao" }.statusKey,
        )
    }

    @Test
    fun `ids are unique across both renderers`() {
        val ids = TrialModels.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `every live2d trial id is loadable - in the whitelist and present-gated`() {
        val whitelisted = com.openapi.ks.myapp.dh.Live2dModels.TRIAL_IDS.toSet()
        TrialModels.ALL.filter { it.renderer == DhEngineId.LIVE2D }.forEach { entry ->
            assertTrue("${entry.id} 不在 live2d 加载名单里", whitelisted.contains(entry.id))
            assertTrue("${entry.id} 缺 debug 资产路径", entry.assetPath != null)
        }
    }
}
