package com.openapi.ks.myapp.companion

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.DhLabPreferences
import com.openapi.ks.myapp.dh.StageChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---- her 形象列表（OpenDesign 稿 02「她长什么样」） ----

data class HerListState(
    /** 这个列表是为谁列的（会话角色 id）。 */
    val roleId: String = "",
    /** 当前会话角色的展示名，用来标「人格不变，只换呈现」。拿不到就空着。 */
    val roleName: String = "",
    /** 这个角色能证明归属的 her，发布态在前。 */
    val items: List<HerSummary> = emptyList(),
    /**
     * 本机已装的第三方形象（OpenDesign 02 的**本地回落**，用户 2026-11-29：服务端只有
     * 1 条 pack，列表显得空）。白名单 ∩ 设备真实存在，由 [localHerCards] 投影；
     * 不是服务端上架的，卡片标「本机」。
     */
    val localCards: List<LocalHerCard> = emptyList(),
    /**
     * **试验形象**（用户 2026-11-30：「把我找给你的以及我们原来有的都要集成」，看各 renderer
     * 的效果天花板；模型本身测试态、不进生产）。名单是端上那一份
     * [com.openapi.ks.myapp.dh.TrialModels.ALL]（按 renderer 分节），**不来自服务端**——
     * 注册表返回什么都不改变这里列谁（钉在 HerTrialCardsTest）。
     * 只有 debug 构建有（release 包里没这些字节），非 debug 由调用方关掉。
     */
    val trialCards: List<TrialHerCard> = emptyList(),
    /** 正在安装的试验模型 id（null = 没在装）。安装是点一次发生一次，不跨页存。 */
    val trialInstalling: String? = null,
    /** 上一次试验安装失败的原因（直接可展示）；成功或重新点时清空。 */
    val trialFailure: String = "",
    /** 当前在岗的 Live2D 模型（读自 [DhLabPreferences.live2dModel]，本机/试验卡的高亮要用）。 */
    val currentLocalModel: String = "",
    /** VRM 槽位里现装的是哪个试验模型（VRM 卡高亮用）；没装就 null。 */
    val vrmSlotModel: String? = null,
    /** 当前舞台选择——读自 [DhLabPreferences.callStageChoice]，不是列表页自己的一份。 */
    val choice: StageChoice = StageChoice.Unset,
    val loading: Boolean = false,
) {
    /** 哪张卡描边、是不是「跟随服务端默认」——由 [herListSelection] 现算，不另存。 */
    val selection: HerListSelection
        get() = herListSelection(choice = choice, roleId = roleId, hers = items)

    /**
     * 注册表对这个角色为空（服务端没上架任何 her），与「拉取失败」是两件事。
     * 两档非服务端卡任一有内容就不算空——否则 debug 构建里试验形象明明列得出来，
     * 页面却整块换成「她还没有可选的形象」。
     */
    val registryEmpty: Boolean
        get() = !loading && items.isEmpty() && localCards.isEmpty() && trialCards.isEmpty()
}

/**
 * her 形象列表页的 ViewModel。
 *
 * 数据只有一条来路：[HerRegistryStore]（拉 `/v1/hers`，失败宽出成过期缓存/空表，永不抛）。
 * 写也只有一条去路：[DhLabPreferences.callStageChoice]——通话页的
 * [com.openapi.ks.myapp.dh.resolveCallStage] 仍是引擎的唯一决定点。这里**不**存
 * 「选中的 her id」这种第二份状态：三态里存的是「原形象 / 某引擎」（见 [StageChoice]），
 * 高亮由 [herListSelection] 从它反推。
 */
class HerListViewModel(
    private val registry: HerRegistryStore,
    private val api: CompanionApi,
    private val prefs: DhLabPreferences,
    /** 会话里正在聊的角色：列表只列能证明属于它的 her。 */
    private val roleId: String,
    /** her 包下载→校验→安装（详情抽屉的下载按钮）。null = 不具备下载能力，按钮不兑现。 */
    private val packSync: HerPackSync? = null,
    /**
     * 设备真实存在的 Live2D 模型（目录存在 + 过版本闸）——本机形象回落的数据源，
     * 由调用方注入 `live2dPresentModels(context)`。VM 不碰文件系统，也不新造第二份白名单。
     */
    private val presentModels: () -> List<String> = { emptyList() },
    /**
     * 试验形象名单能不能列（release 包给 false：APK 里根本没有这些字节，列出来就是画饼）。
     * 名单内容本身在 [com.openapi.ks.myapp.dh.TrialModels.ALL]，这里只决定显不显示。
     */
    private val trialAvailable: Boolean = false,
    /**
     * VRM 槽位里现装的是哪个试验模型（高亮 + 「已就绪」角标用）。注入
     * `TrialVrmModels.readyIds(context)`——VM 不碰文件系统。
     */
    private val vrmReady: () -> List<String> = { emptyList() },
    /**
     * VRM 引擎素材包现在在不在设备上（模型文件 + 完成标记）。注入
     * `TrialVrmModels.slotUsable(context)`。素材被清理或未下载时，靠素材包的那张 VRM 卡
     * 要说「要先有引擎素材」而不是「点一下就能换」——否则走查看到的就是点了没画面的死卡。
     */
    private val vrmSlotUsable: () -> Boolean = { false },
    /**
     * 把一个试验模型装进引擎缓存（live2d：debug 资产 → `cacheRoot(LIVE2D)/<id>/`；
     * VRM：debug 资产 → 槽位文件）。注入而不是让 VM 碰文件系统；
     * null = 不具备安装能力（卡点了不兑现）。
     */
    private val trialInstaller: (suspend (String) -> Result<Unit>)? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(HerListState(roleId = roleId))
    val state: StateFlow<HerListState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            // 线程切换在 `HttpCompanionApi` 内部（withContext(IO)），与 CharacterListViewModel
            // 同一口径，这里不再套一层。注册表永不抛（失败宽出成空表）；角色名单独兜底——
            // 名字拿不到不该挡住形象列表。本机模型扫描是文件 IO，挪到 IO 线程（扫 cacheRoot）。
            val hers = registry.hers()
            val name = runCatching { api.character(roleId).summary.name }.getOrNull().orEmpty()
            // 本机模型扫描由注入方给（route 接 live2dPresentModels，它自己走文件 IO——
            // 与通话页托盘同一调用口径）。这里**不**再套一层 withContext：套了真实 IO
            // 就让 VM 的首载在测试的 advanceUntilIdle 下不确定（真实回归 2026-11-30）。
            val present = runCatching(presentModels).getOrDefault(emptyList())
            presentSnapshot = present.toSet()
            val vrmReadyIds = runCatching(vrmReady).getOrDefault(emptyList()).toSet()
            vrmReadySnapshot = vrmReadyIds
            vrmUsable = runCatching(vrmSlotUsable).getOrDefault(false)
            _state.update {
                it.copy(
                    roleName = name,
                    items = hersForRole(hers, roleId),
                    localCards = localHerCards(present),
                    // 试验档与注册表那条链完全无关：服务端返回什么都不改变这里列谁。
                    trialCards = if (trialAvailable) {
                        trialHerCards(
                            ready = (present + vrmReadyIds).toSet(),
                            needsEngineAssets = needsEngineAssetsSnapshot(),
                        )
                    } else {
                        emptyList()
                    },
                    currentLocalModel = prefs.live2dModel,
                    vrmSlotModel = vrmReadyIds.firstOrNull(),
                    choice = prefs.callStageChoice,
                    loading = false,
                )
            }
        }
    }

    /**
     * 点一张卡 = 写一条 [StageChoice]（原形象 / 某引擎），回 false 表示这张不可选（草稿、
     * 或端上还没接入的 renderer），什么都不写——UI 因此既不动高亮也不换舞台。
     */
    fun pick(her: HerSummary): Boolean {
        val choice = stageChoiceForHer(her) ?: return false
        prefs.callStageChoice = choice
        // 偏好不是可观察对象，自己跟一笔，高亮立刻落到被点的卡上。
        _state.update { it.copy(choice = choice) }
        return true
    }

    /**
     * 点一张本机形象卡 = 写两条既有偏好（不新造键）：[StageChoice.Engine]`(LIVE2D)` 定舞台、
     * `live2dModel` 定模型。通话页的 [com.openapi.ks.myapp.dh.resolveCallStage] 读到 Engine(LIVE2D)
     * 就换 Live2D 舞台，LabHost 读 live2dModel 加载这个模型——链路与服务端 her 选择完全同路。
     */
    fun pickLocal(card: LocalHerCard) {
        prefs.callStageChoice = StageChoice.Engine(com.openapi.ks.myapp.dh.DhEngineId.LIVE2D)
        prefs.live2dModel = card.modelDir
        _state.update {
            it.copy(
                choice = StageChoice.Engine(com.openapi.ks.myapp.dh.DhEngineId.LIVE2D),
                currentLocalModel = card.modelDir,
            )
        }
    }

    /**
     * 点一张试验卡 = **同一份偏好**（[StageChoice]，live2d 另加 `live2dModel`，不新造键），
     * 外加一次「还没就位就先装」：试验模型的字节在 debug 资产里，第一次点要把它落进引擎缓存
     * （live2d → `cacheRoot(LIVE2D)/<id>/`；VRM → 那个单槽 `.vrm` 文件），通话页才渲染得出来。
     * 已经在位的（VRM 走已装引擎素材包也算）直接写偏好。
     *
     * 安装失败**不写偏好**（[onResult] 回 false）：偏好指向一个不存在的模型，通话页就是白屏，
     * 而不是「点了没反应」。成功才写，并把该卡的角标改成「已就绪」。
     */
    fun pickTrial(card: TrialHerCard, onResult: (Boolean) -> Unit = {}) {
        val isVrm = card.sectionKey == HerSectionKeys.TRIAL_VRM
        val readyNow = if (isVrm) card.modelDir in vrmReadySnapshot else card.modelDir in presentSnapshot
        if (readyNow) {
            applyTrialChoice(card)
            onResult(true)
            return
        }
        // 靠引擎素材包的那张（APK 里没有它的字节）而素材包现在不在设备上：不硬撞安装，
        // 直接把原因写出来（走查口径：诚实不可用，不是白屏死卡）。偏好一个字节都不动。
        if (card.statusKey == HerStatusKeys.TRIAL_NEEDS_ENGINE_ASSETS) {
            _state.update { it.copy(trialFailure = com.openapi.ks.myapp.dh.TrialVrmModels.ENGINE_ASSETS_MISSING) }
            onResult(false)
            return
        }
        val installer = trialInstaller ?: run { onResult(false); return }
        _state.update { it.copy(trialInstalling = card.modelDir, trialFailure = "") }
        viewModelScope.launch {
            val result = runCatching { installer(card.modelDir) }.getOrElse { Result.failure(it) }
            if (result.isSuccess) {
                if (isVrm) {
                    vrmReadySnapshot = setOf(card.modelDir)
                    vrmUsable = true
                } else {
                    presentSnapshot += card.modelDir
                }
                applyTrialChoice(card)
            }
            _state.update { st ->
                st.copy(
                    trialInstalling = null,
                    trialCards = if (result.isSuccess) {
                        trialHerCards(
                            ready = presentSnapshot + vrmReadySnapshot,
                            needsEngineAssets = needsEngineAssetsSnapshot(),
                        )
                    } else {
                        st.trialCards
                    },
                    vrmSlotModel = if (isVrm && result.isSuccess) card.modelDir else st.vrmSlotModel,
                    trialFailure = if (result.isSuccess) "" else result.exceptionOrNull()?.message.orEmpty(),
                )
            }
            onResult(result.isSuccess)
        }
    }

    /**
     * 哪些试验卡靠**引擎素材包**、而素材包现在不在设备上。素材被清理/未下载时，
     * 这些卡不是「点一下就能装」——APK 里根本没有它们的字节，硬点只会失败。
     */
    private fun needsEngineAssetsSnapshot(): Set<String> =
        if (vrmUsable) emptySet()
        else com.openapi.ks.myapp.dh.TrialModels.ALL
            .filter { it.renderer == DhEngineId.VRM && it.assetPath == null }
            .map { it.id }
            .toSet()

    /**
     * 试验卡落地的偏好：Live2D 写 `Engine(LIVE2D)` + `live2dModel`，VRM 只写 `Engine(VRM)`
     * （槽位里就是刚装的那份）。与 [pickLocal] / 服务端 [pick] 完全同路，不新造键。
     */
    private fun applyTrialChoice(card: TrialHerCard) {
        val engine = if (card.sectionKey == HerSectionKeys.TRIAL_VRM) {
            DhEngineId.VRM
        } else {
            DhEngineId.LIVE2D
        }
        prefs.callStageChoice = StageChoice.Engine(engine)
        if (engine == DhEngineId.LIVE2D) prefs.live2dModel = card.modelDir
        _state.update {
            it.copy(
                choice = StageChoice.Engine(engine),
                currentLocalModel = if (engine == DhEngineId.LIVE2D) card.modelDir else it.currentLocalModel,
            )
        }
    }

    /** 最近一次扫到的「设备上真实存在」的模型——试验卡的角标由它现算，不另存安装状态。 */
    private var presentSnapshot: Set<String> = emptySet()

    /** 最近一次扫到的 VRM 槽位模型 id（同上，VRM 只有一个槽）。 */
    private var vrmReadySnapshot: Set<String> = emptySet()

    /** 最近一次扫到的「VRM 引擎素材包在不在设备上」。 */
    private var vrmUsable: Boolean = false

    /** 回到「跟随服务端默认」：三态清回 [StageChoice.Unset]（键删掉），服务端重新有权决定。 */
    fun followServerDefault() {
        prefs.callStageChoice = StageChoice.Unset
        _state.update { it.copy(choice = StageChoice.Unset) }
    }

    // ---- her 详情抽屉（稿 02 第二层：形象 / 人格 / 介绍 / 装饰 + her 包下载安装） ----

    private val _detail = MutableStateFlow<HerDetailState?>(null)

    /** null = 抽屉没开。选择状态仍只有 [DhLabPreferences.callStageChoice] 那一份。 */
    val detailState: StateFlow<HerDetailState?> = _detail.asStateFlow()

    /**
     * 点卡打开抽屉：先回「读取中」，详情拉取（[CompanionApi.herDetail]）失败**宽出成 null**——
     * 抽屉明说「这份详情还取不到」（老服务端 404 / 断网），列表与当前引擎完全不受影响。
     * 包状态（已装哪版）从 [HerPackSync] 现查，不存第二份。
     */
    fun openDetail(her: HerSummary) {
        _detail.value = HerDetailState(summary = her, loading = true)
        viewModelScope.launch {
            val detail = runCatching { api.herDetail(her.id) }.getOrNull()
            val pack = detail?.let { packSync?.stateFor(it) } ?: HerPackState.NotInstalled
            _detail.update {
                if (it?.summary?.id == her.id) it.copy(detail = detail, loading = false, packState = pack) else it
            }
        }
    }

    fun closeDetail() {
        _detail.value = null
    }

    /**
     * 下载 / 更新这个 her 的素材包。走 [HerPackSync]（永不抛）：sha256 不过就是
     * [HerPackState.VerifyFailed]，已装版本原封不动，按钮变「校验失败，重试」。
     */
    fun downloadPack() {
        val sync = packSync ?: return
        val detail = _detail.value?.detail ?: return
        if (!detail.model.downloadable) return   // 「暂不可下载」的卡不兑现下载
        _detail.update { it?.copy(packState = HerPackState.Downloading(null)) }
        viewModelScope.launch {
            val final = sync.sync(detail) { progress ->
                _detail.update { if (it?.detail?.id == detail.id) it.copy(packState = progress) else it }
            }
            _detail.update { if (it?.detail?.id == detail.id) it.copy(packState = final) else it }
        }
    }
}

/**
 * 详情抽屉一份状态：摘要（卡片带来的，永远画得出）+ 详情（可能取不到）+ 包状态。
 * 下载按钮文案 / 可点性由 [herDownloadButtonLabel] / [herDownloadButtonEnabled] 现算。
 */
data class HerDetailState(
    val summary: HerSummary,
    val detail: HerDetail? = null,
    val loading: Boolean = false,
    val packState: HerPackState = HerPackState.NotInstalled,
) {
    /** 链接 + 哈希形状 + 版本号三者合格才谈下载；否则按钮说「暂不可下载」。 */
    val downloadable: Boolean get() = detail?.model?.downloadable ?: false
}
