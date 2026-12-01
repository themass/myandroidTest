package com.openapi.ks.myapp.companion

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.DhLabPreferences
import com.openapi.ks.myapp.dh.StageChoice
import com.openapi.ks.myapp.dh.TrialModels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 「试验形象」这一档的 VM 纪律（用户 2026-11-30：所有现成的与 GitHub 开源的模型都要出现在
 * 列表里，点卡进舞台试；模型是测试态、不进生产）。
 *
 * 钉五条：
 * 1. **试验卡不来自服务端**：注册表返回 0 条 / 100 条 her、发布态还是草稿，试验档的内容
 *    都一模一样（名单是端上 [TrialModels]，这是硬闸——试验模型不进名册也不受名册影响）；
 * 2. release 构建（[trialAvailable]=false）**不列**试验卡：APK 里根本没有那些字节；
 * 3. 点一张已就位的试验卡 = 写那一份既有偏好（Live2D 写 `Engine(LIVE2D)`+`live2dModel`；
 *    VRM 写 `Engine(VRM)`），**不新造键**，通话页 [resolveCallStage] 立刻解出对应引擎；
 * 4. 点一张没就位的卡：先装（注入的 installer），**装成功才写偏好**；装失败什么都不写，
 *    并把原因回显（不假装换成功）；
 * 5. 装成功后该卡角标变「已就绪」，不另存第二份安装状态。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
@OptIn(ExperimentalCoroutinesApi::class)
class HerTrialListViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeApi(private val hers: List<HerSummary>) : CompanionApi {
        override suspend fun hers(limit: Int, offset: Int) = HerPage(items = hers, total = hers.size)
        override suspend fun character(id: String) = CharacterDetail(
            summary = CharacterSummary(id, "林澈", "", emptyList(), true),
            description = "", personality = "", scenario = "", firstMessage = "",
            alternateGreetings = emptyList(), skill = "",
        )
        override suspend fun createSession(characterId: String) = error("unused")
        override suspend fun createScriptSession(characterId: String, caseId: String) = error("unused")
        override suspend fun history(sessionId: Long, limit: Int) = error("unused")
        override suspend fun attachmentUrl(uploadId: String) = error("unused")
        override suspend fun characters(limit: Int, offset: Int) = error("unused")
        override suspend fun memory(roleId: String, limit: Int, offset: Int) = error("unused")
        override suspend fun deleteMemory(roleId: String, id: String) = error("unused")
        override suspend fun profileDoc(roleId: String) = error("unused")
        override suspend fun updateProfileDoc(roleId: String, markdown: String) = error("unused")
        override suspend fun events(roleId: String, includePast: Boolean) = error("unused")
        override suspend fun addEvent(roleId: String, title: String, atIso: String, kind: String) = error("unused")
        override suspend fun setEventStatus(id: String, status: String) = error("unused")
        override suspend fun deleteEvent(id: String) = error("unused")
        override suspend fun pendingActions() = error("unused")
        override suspend fun confirmAction(confirmationId: String, accepted: Boolean) = error("unused")
        override suspend fun preferences() = error("unused")
        override suspend fun updatePreferences(patch: Map<String, Any?>) = error("unused")
        override suspend fun inbox() = error("unused")
    }

    private fun her(id: String, renderer: String, status: String = "published", roleId: String? = "linche") =
        HerSummary(id = id, name = "", tagline = "", renderer = renderer, status = status, roleId = roleId)

    private fun TestScope.loaded(
        hers: List<HerSummary>,
        trialAvailable: Boolean = true,
        present: List<String> = emptyList(),
        vrmReadyIds: List<String> = emptyList(),
        vrmUsable: Boolean = true,
        installer: (suspend (String) -> Result<Unit>)? = { Result.success(Unit) },
    ): Pair<HerListViewModel, DhLabPreferences> {
        val prefs = DhLabPreferences(ApplicationProvider.getApplicationContext<Context>())
        prefs.callStageChoice = StageChoice.Unset
        val api = FakeApi(hers)
        val vm = HerListViewModel(
            registry = HerRegistryStore(api),
            api = api,
            prefs = prefs,
            roleId = "linche",
            presentModels = { present },
            trialAvailable = trialAvailable,
            vrmReady = { vrmReadyIds },
            vrmSlotUsable = { vrmUsable },
            trialInstaller = installer,
        )
        advanceUntilIdle()
        return vm to prefs
    }

    @Test
    fun `trial cards do not come from the server registry`() = runTest(dispatcher) {
        val empty = loaded(emptyList()).first.state.value.trialCards
        val many = loaded(
            (1..100).map { her("live2d-linche-v$it", "live2d") } +
                her("vrm-linche-v1", "vrm") +
                her("draft-linche-v1", "live2d", status = "draft"),
        ).first.state.value.trialCards
        assertEquals("服务端 0 条与 100 条 her 时，试验档内容必须一致", empty, many)
        assertEquals(TrialModels.ALL.size, empty.size)
    }

    @Test
    fun `release builds list no trial cards`() = runTest(dispatcher) {
        val st = loaded(emptyList(), trialAvailable = false).first.state.value
        assertTrue("release 包里没有这些字节，列出来就是画饼", st.trialCards.isEmpty())
    }

    @Test
    fun `picking a ready live2d trial card writes the same two prefs and the stage follows`() = runTest(dispatcher) {
        val (vm, prefs) = loaded(emptyList(), present = listOf("Haru"))
        val card = vm.state.value.trialCards.first { it.modelDir == "Haru" }
        var ok = false
        vm.pickTrial(card) { ok = it }
        advanceUntilIdle()

        assertTrue(ok)
        assertEquals(StageChoice.Engine(DhEngineId.LIVE2D), prefs.callStageChoice)
        assertEquals("Haru", prefs.live2dModel)
        assertEquals(
            DhEngineId.LIVE2D,
            com.openapi.ks.myapp.dh.resolveCallStage(prefs.callStageChoice, "linche", vm.state.value.items),
        )
    }

    @Test
    fun `picking a VRM trial card switches the engine without touching the live2d model pref`() = runTest(dispatcher) {
        val (vm, prefs) = loaded(emptyList(), vrmReadyIds = listOf("TwistSample"))
        val card = vm.state.value.trialCards.first { it.sectionKey == HerSectionKeys.TRIAL_VRM }
        var ok = false
        vm.pickTrial(card) { ok = it }
        advanceUntilIdle()

        assertTrue(ok)
        assertEquals(StageChoice.Engine(DhEngineId.VRM), prefs.callStageChoice)
        assertEquals(
            DhEngineId.VRM,
            com.openapi.ks.myapp.dh.resolveCallStage(prefs.callStageChoice, "linche", vm.state.value.items),
        )
    }

    @Test
    fun `a not-installed trial card installs first`() = runTest(dispatcher) {
        val installed = mutableListOf<String>()
        val (vm, prefs) = loaded(
            emptyList(),
            installer = { id -> installed += id; Result.success(Unit) },
        )
        val card = vm.state.value.trialCards.first { it.modelDir == "Mao" }
        assertEquals(HerStatusKeys.TRIAL_NOT_INSTALLED, card.statusKey)

        var ok = false
        vm.pickTrial(card) { ok = it }
        advanceUntilIdle()

        assertTrue(ok)
        assertEquals(listOf("Mao"), installed)
        assertEquals("Mao", prefs.live2dModel)
        assertEquals(
            HerStatusKeys.TRIAL_READY,
            vm.state.value.trialCards.first { it.modelDir == "Mao" }.statusKey,
        )
    }

    @Test
    fun `a failed install writes nothing and says why`() = runTest(dispatcher) {
        val (vm, prefs) = loaded(
            emptyList(),
            installer = { _ -> Result.failure(IllegalStateException("模型版本过新：moc3 r9 > 端侧上限")) },
        )
        val card = vm.state.value.trialCards.first { it.modelDir == "Ren" }
        var ok = true
        vm.pickTrial(card) { ok = it }
        advanceUntilIdle()

        assertFalse(ok)
        // 一次失败的点击没落成显式选择：三态仍是 Unset，偏好也没指到一个不存在的模型。
        assertEquals(StageChoice.Unset, prefs.callStageChoice)
        assertTrue(vm.state.value.trialFailure.contains("moc3 r9"))
        assertEquals(HerStatusKeys.TRIAL_NOT_INSTALLED, vm.state.value.trialCards.first { it.modelDir == "Ren" }.statusKey)
    }

    @Test
    fun `no installer means a not-installed card never pretends to work`() = runTest(dispatcher) {
        val (vm, prefs) = loaded(emptyList(), installer = null)
        val card = vm.state.value.trialCards.first { it.modelDir == "Wanko" }
        var ok = true
        vm.pickTrial(card) { ok = it }
        advanceUntilIdle()

        assertFalse(ok)
        assertEquals(StageChoice.Unset, prefs.callStageChoice)
    }

    /**
     * 走查口径（协调会话 2026-11-30）：vrm 引擎素材包状态变了（未下载/被清理）时，
     * TwistSample 那张卡要**当场给出原因**——不假装能换、不写偏好、不去撞安装器，
     * 免得偏好指向一个引擎认为不存在的模型（= 通话页无画面的死卡）。
     */
    @Test
    fun `a VRM card whose engine pack is gone says so instead of dead-ending`() = runTest(dispatcher) {
        val installed = mutableListOf<String>()
        val (vm, prefs) = loaded(
            emptyList(),
            vrmUsable = false,
            installer = { id -> installed += id; Result.success(Unit) },
        )
        val card = vm.state.value.trialCards.first { it.modelDir == "TwistSample" }
        assertEquals(
            "素材包不在时角标要先说不清不可用",
            HerStatusKeys.TRIAL_NEEDS_ENGINE_ASSETS,
            card.statusKey,
        )

        var ok = true
        vm.pickTrial(card) { ok = it }
        advanceUntilIdle()

        assertFalse(ok)
        assertEquals(StageChoice.Unset, prefs.callStageChoice)
        assertTrue("拦下点击就不该去撞安装器", installed.isEmpty())
        assertTrue(
            "给出的原因要说清是引擎素材包缺失",
            vm.state.value.trialFailure.contains("VRM 引擎素材包"),
        )
        // 状态没被这次失败点击改动：仍是「缺引擎素材」，不是「已就绪」。
        assertEquals(
            HerStatusKeys.TRIAL_NEEDS_ENGINE_ASSETS,
            vm.state.value.trialCards.first { it.modelDir == "TwistSample" }.statusKey,
        )
    }

    /** 素材包在位但槽里是别的模型时，那张卡就是普通的「点一下换过来」，不该误报缺素材。 */
    @Test
    fun `an intact engine pack keeps the pack-backed card tappable`() = runTest(dispatcher) {
        val (vm, prefs) = loaded(emptyList(), vrmReadyIds = listOf("HairSample"), vrmUsable = true)
        val card = vm.state.value.trialCards.first { it.modelDir == "TwistSample" }
        assertEquals(HerStatusKeys.TRIAL_NOT_INSTALLED, card.statusKey)

        var ok = false
        vm.pickTrial(card) { ok = it }
        advanceUntilIdle()

        assertTrue(ok)
        assertEquals(StageChoice.Engine(DhEngineId.VRM), prefs.callStageChoice)
    }
}
