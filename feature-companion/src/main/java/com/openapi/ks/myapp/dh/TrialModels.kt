package com.openapi.ks.myapp.dh

/**
 * **试验形象名册**（用户 2026-11-30：「把我找给你的以及我们原来有的都要集成」——目标是在
 * 「她长什么样」里一屏点着试，看各 renderer 的效果天花板；数量优先，模型本身测试态、不进生产）。
 *
 * 这是试验档的**唯一名单**：列表页、白名单（[Live2dModels]）、安装器都从这一份派生，
 * 不并存第二份。三条边界（硬闸）：
 * 1. 资产只在 **debug 源集**（`feature-companion/src/debug/assets/…` 或实验室那份现成
 *    debug 资产），release APK 里没有这些字节，安装器也只认 debuggable 包；
 * 2. **不进服务端名册 / 生产 seed / TOS 发布链**——它们不是 `ca_her_pack`；列表里的试验
 *    卡完全由这份端上名单驱动，服务端注册表给什么都不改变列谁（钉在 HerTrialCardsTest）；
 * 3. 每个模型目录带 `SOURCES.md`（仓库 / commit / 入库日期 / 许可原文摘录）；模型目录里
 *    **不得**出现 Cubism Core、`live2dcubismcore.min.js` 或任何运行时 `.js`/`.wasm`
 *    （既有裁决；[Live2dTrialModels] 连复制都跳过）。
 *
 * `assetPath == null` 表示字节不在 APK 里、走**已装的引擎素材包**（VRM 实验田那条：
 * 设备 `files/dh-engines/vrm` 已有 pack，卡片只写 [StageChoice] 不换模型文件）。
 */
object TrialModels {

    data class Entry(
        /** cacheRoot(<engine>) 下的目录名 / VRM 文件 stem——**这就是加载约定的标识**。 */
        val id: String,
        val renderer: DhEngineId,
        /** APK assets 里的模型根（目录或 .vrm 文件）；null = 用已装引擎 pack，无需安装。 */
        val assetPath: String?,
        /** 来源缩写（卡片副标）：CWS=CubismWebSamples、OLLV=Open-LLM-VTuber、lab=本仓实验室。 */
        val source: String,
        val packVersion: String = "1",
    )

    val ALL: List<Entry> = listOf(
        // —— Live2D：官方 Cubism 4 免费 sample（Live2D/CubismWebSamples develop）——
        // Hiyori 复用实验室现成那份 debug 资产（与官方样例逐字节相同），不复制第二份 4.7 MB。
        Entry("Hiyori", DhEngineId.LIVE2D, "live2d/Hiyori", "CWS"),
        Entry("Haru", DhEngineId.LIVE2D, "live2d/trial/Haru", "CWS"),
        Entry("Mao", DhEngineId.LIVE2D, "live2d/trial/Mao", "CWS"),
        Entry("Mark", DhEngineId.LIVE2D, "live2d/trial/Mark", "CWS"),
        Entry("Natori", DhEngineId.LIVE2D, "live2d/trial/Natori", "CWS"),
        Entry("Ren", DhEngineId.LIVE2D, "live2d/trial/Ren", "CWS"),
        Entry("Rice", DhEngineId.LIVE2D, "live2d/trial/Rice", "CWS"),
        Entry("Wanko", DhEngineId.LIVE2D, "live2d/trial/Wanko", "CWS"),
        // —— Live2D：Open-LLM-VTuber 随包模型（用户点名的 GitHub 项目）——
        Entry("mao_pro", DhEngineId.LIVE2D, "live2d/trial/mao_pro", "OLLV"),
        Entry("shizuku", DhEngineId.LIVE2D, "live2d/trial/shizuku", "OLLV"),
        // —— Live2D：BongoCat 随包演示模型（GitHub 高星桌宠，MIT）——
        Entry("bc_standard", DhEngineId.LIVE2D, "live2d/trial/bc_standard", "BongoCat"),
        Entry("bc_keyboard", DhEngineId.LIVE2D, "live2d/trial/bc_keyboard", "BongoCat"),
        Entry("bc_gamepad", DhEngineId.LIVE2D, "live2d/trial/bc_gamepad", "BongoCat"),
        // —— VRM：走既有 Lab/WebView 通道（three.js + three-vrm），单槽模型——
        // TwistSample = 引擎素材包里那份（设备已装 10 MB），卡片只切舞台。
        Entry("TwistSample", DhEngineId.VRM, null, "three-vrm"),
        // HairSample = 实验室现成资产 scene/sample.vrm（17.5 MB）：点卡把它装进 VRM 槽位
        // （覆盖已装 pack 的模型文件并补 marker），舞台即渲染这一份。
        Entry("HairSample", DhEngineId.VRM, "scene/sample.vrm", "lab"),
    )

    fun entry(id: String): Entry? = ALL.firstOrNull { it.id == id }

    val live2dIds: List<String> = ALL.filter { it.renderer == DhEngineId.LIVE2D }.map { it.id }
}
