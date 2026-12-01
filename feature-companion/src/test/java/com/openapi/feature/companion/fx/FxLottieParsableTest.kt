package com.openapi.feature.companion.fx

import com.airbnb.lottie.LottieCompositionFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * 资产级**可解析**契约（真机缺陷 2026-11-30，协调线装机走查抓的）：
 * V2279A 上 `LottieFxLayer: prewarm failed: fx_sakura` / `fx_sunlight` —— 28 条 Lottie 资产里
 * 这两条挂：面板能拨 ON、点击链路走通，但 `no cached composition for fx_sakura, drop`
 * → **舞台不渲染**。W1 交付的樱花实机不可用。
 *
 * 为什么这个洞是我放走的：[FxWordTableTest] 钉的是「json 存在、**Gson** 可解析、含
 * v/fr/ip/op/w/h/layers、≤100KB、无禁用结构」——**Gson 认 ≠ Lottie 认**。Lottie 自己的
 * parser 在更严的地方拒（形状结构、关键帧形态、不支持的原语），而 `LottieFxLayer` 的预热用
 * `runCatching` 把原因吞了，设备日志只剩一句 "prewarm failed"，没有栈。
 *
 * 为什么走 [LottieCompositionFactory.fromJsonStringSync] 而不是 `fromAssetSync`：
 * `fromAssetSync` 内部就是「读流 → fromJsonInputStreamSync」，同一个 parser；但 Robolectric 下
 * 库模块的 assets 要读得到得开 `includeAndroidResources`，而本模块一开就撞 AAPT
 * `resource style/AppTheme not found`（core 清单在测试上下文缺主题）——那是测试环境坏，
 * 不是资产坏。真机已证明资产进得了 APK（协调线取证：两个 json 都在包里），所以失败点不在 I/O，
 * 直接把 json 喂给 parser 才是这条钉子该测的东西。**别把这条改回 fromAssetSync**，
 * 那会退化成测 Android 资源管线。
 *
 * 6a CPU 粒子通道的条目**跳过**：它们没有 json，由 FxParticleSim 出图
 * （「通道条目却有 json」反向钉在 `StageParticleChannelTest`）。
 *
 * 用 Robolectric 但**不开** `includeAndroidResources`：Lottie 的 parser 内部要碰
 * `Resources.getSystem()`，纯 JVM 下报 "not mocked"（28 条全红，全是环境噪声）。
 * Robolectric 提供那个桩就够；assets 仍从**文件系统**读，不碰资源管线。
 */
@RunWith(RobolectricTestRunner::class)
class FxLottieParsableTest {

    private val assetsDir: File by lazy {
        val direct = File("src/main/assets/fx")
        if (direct.isDirectory) direct else File(repoRoot(), "feature-companion/src/main/assets/fx")
    }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir"))
        while (dir != null && !File(dir, "settings.gradle").isFile) dir = dir.parentFile
        return checkNotNull(dir)
    }

    @Test
    fun `every non-particle asset parses with the real Lottie parser`() {
        assertTrue("找不到资产目录 $assetsDir", assetsDir.isDirectory)
        val failures = mutableListOf<String>()
        for (spec in FxAssets.all) {
            if (spec.particleChannel) continue
            val file = File(assetsDir, "${spec.assetId}.json")
            assertTrue("缺资产：${spec.assetId}", file.isFile)
            val result = LottieCompositionFactory.fromJsonStringSync(file.readText(), spec.assetId)
            if (result.value == null) {
                // 打 exception 而不是 result 对象：`result=@6fc6cbd3` 等于把同一个盲修坑留给下一个人。
                failures += "${spec.assetId}: value=null exception=" +
                    "${result.exception?.javaClass?.name}: ${result.exception?.message}"
            }
        }
        assertTrue(
            "Lottie parser 拒了这些资产（Gson 认但 Lottie 不认 → 真机 prewarm failed、舞台不渲染）：\n" +
                failures.joinToString("\n"),
            failures.isEmpty(),
        )
    }

    /**
     * 正控制：这条钉子是「扫不到才算过」——如果 parser 或目录读坏了，它会全体红而不是漏红，
     * 但如果 FxAssets.all 变成空集合就会空过。钉住「确实跑了 N 条」。
     */
    @Test
    fun `the contract actually exercises every lottie asset`() {
        val lottieAssets = FxAssets.all.filter { !it.particleChannel }
        assertTrue("白名单里没有任何 Lottie 资产，这条契约会空过", lottieAssets.isNotEmpty())
        assertTrue(
            "Lottie 通道条目数应等于词表减粒子通道（${lottieAssets.size}）",
            lottieAssets.size == FxAssets.lottieCount,
        )
    }
}
