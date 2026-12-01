package com.openapi.ks.myapp.dh

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.openapi.ks.dh.AssetManifest
import com.openapi.ks.dh.AssetStore
import com.openapi.ks.dh.EngineAssets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * VRM 试验档的**槽位记账**钉（协调会话 2026-11-30：VRM 走既有 Lab/WebView 通道，
 * debug 可用即可）。
 *
 * 通话页的 VRM 引擎只喂**一个** `.vrm`（路径写死在 [AssetManifest] 那条 spec 上），
 * 所以「哪个模型占着槽位」必须有一处记账，否则：
 * - 卡片角标会一直说「已就绪」却换不上用户点的那份；
 * - 换过一次之后再也回不到引擎素材包那份（那张卡就死了）。
 *
 * 钉三件事（不碰 assets，只验记账与可用性判定）：
 * 1. 模型文件或完成标记不在 → 谁也不算就位（引擎 availability 也说「未下载」，一致）；
 * 2. 有模型有标记但没记账 → 按引擎素材包那份算（[TrialModels] 里不带 `assetPath` 的那条）；
 * 3. 记过账 → 槽位就是记的那个 id，且只认名单里的 id（cacheRoot 里的脏值不认）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class TrialVrmModelsTest {

    private lateinit var context: Context
    private lateinit var root: File
    private lateinit var spec: com.openapi.ks.dh.AssetSpec

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        DhLabBootstrap.resetForTests()
        DhLabBootstrap.ensureDefaults()
        root = DhLabBootstrap.assetStore(context).cacheRoot(EngineAssets.VRM)
        spec = AssetManifest.assetsFor(EngineAssets.VRM).first()
    }

    private fun seedModel() {
        val model = File(root, spec.relativePath)
        model.parentFile!!.mkdirs()
        model.writeBytes(ByteArray(4096))
    }

    private fun seedMarker() {
        val marker = File(root, AssetStore.markerRelativePath(spec))
        marker.parentFile!!.mkdirs()
        marker.createNewFile()
    }

    private fun seedSlot() {
        seedModel()
        seedMarker()
    }

    private fun writeRecord(id: String) {
        val record = File(root, "models/.trial-vrm-id")
        record.parentFile!!.mkdirs()
        record.writeText(id)
    }

    @Test
    fun `no model or no marker means nothing is ready`() {
        assertTrue(TrialVrmModels.readyIds(context).isEmpty())
        assertNull(TrialVrmModels.slotModel(context))

        seedModel()
        assertTrue("装了模型但没完成标记，不算就位", TrialVrmModels.readyIds(context).isEmpty())
    }

    @Test
    fun `pack-installed model without a record counts as the engine-pack entry`() {
        seedSlot()
        val packEntry = TrialModels.ALL.first { it.renderer == DhEngineId.VRM && it.assetPath == null }
        assertEquals(listOf(packEntry.id), TrialVrmModels.readyIds(context))
        assertEquals(packEntry.id, TrialVrmModels.slotModel(context))
    }

    @Test
    fun `a recorded id is the one the list lights up`() {
        seedSlot()
        writeRecord("HairSample")
        assertEquals(listOf("HairSample"), TrialVrmModels.readyIds(context))
        assertEquals("HairSample", TrialVrmModels.slotModel(context))
    }

    @Test
    fun `a junk record is never trusted as a model id`() {
        seedSlot()
        writeRecord("whatever-dir")
        assertTrue(TrialVrmModels.readyIds(context).isEmpty())
    }

    /**
     * 走查口径（协调会话 2026-11-30）：素材包状态变化时要给**诚实不可用原因**，
     * 不是白屏死卡。所以「槽位可用吗」与「槽里是谁」必须是两个问题——
     * `readyIds` 空既可能是「里面是别人」也可能是「整个素材包没了」，列表要靠前者
     * 决定卡片显示「点一下换过来」还是「缺引擎素材」。
     */
    @Test
    fun `slot usability is a separate answer from who occupies it`() {
        assertTrue("空槽位就是不可用", !TrialVrmModels.slotUsable(context))

        seedSlot()
        writeRecord("HairSample")
        assertTrue("槽里有别人也算素材包在位", TrialVrmModels.slotUsable(context))
        assertTrue("但 TwistSample 不算就位", !TrialVrmModels.readyIds(context).contains("TwistSample"))
    }

    /**
     * 换过一次再换回引擎素材包那份时，**完成标记必须跟着回来**。标记可能单独丢
     * （[AssetStore] 是在下载完成后才写标记的：半途失败或被清理就没标记而文件还在），
     * 这时 `slotUsable` 说不可用、卡片亮「缺引擎素材」；用户点它走还原路径——
     * 只把文件放回、不补标记的话，还原会「成功」而 `readyIds` 仍然为空，
     * 那张卡永远亮着不可用 = 走查要抓的死卡。
     *
     * debug 闸把 Robolectric 挡在外面（库模块合成的 manifest 不带 FLAG_DEBUGGABLE），
     * 所以这里**显式打开那个 flag**（Robolectric 的 ApplicationInfo.flags 是可写字段），
     * 再用手摆的备份态走公开的 [TrialVrmModels.install] 还原路径——不把生产可见性
     * 为了测试放宽。
     */
    @Test
    fun `restoring the engine-pack model also restores the completion marker`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        app.applicationInfo.flags = app.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE

        seedSlot()
        val model = File(root, spec.relativePath)
        val marker = File(root, AssetStore.markerRelativePath(spec))
        val packId = TrialModels.ALL.first { it.renderer == DhEngineId.VRM && it.assetPath == null }.id
        val packBytes = model.readBytes()

        // 用户之前换过一次：备份里有素材包那份，槽位现在是别人的模型。
        val backup = File(model.parentFile, ".trial-vrm-backup/${model.name}")
        backup.parentFile!!.mkdirs()
        backup.writeBytes(packBytes)
        writeRecord("HairSample")
        model.writeBytes(ByteArray(2048) { 7 })
        assertEquals("HairSample", TrialVrmModels.slotModel(context))

        // 标记单独丢失（模型还在）：槽位不算可用。
        marker.delete()
        assertTrue("标记没了就不可用", !TrialVrmModels.slotUsable(context))

        val restored = TrialVrmModels.install(context, packId)
        assertTrue("还原应成功：${restored.exceptionOrNull()?.message}", restored.isSuccess)
        assertArrayEquals("换回来的是素材包那份字节", packBytes, model.readBytes())
        assertTrue("完成标记必须一起回来（否则引擎仍说未下载）", marker.isFile)
        assertTrue("槽位重新可用", TrialVrmModels.slotUsable(context))
        assertEquals(packId, TrialVrmModels.slotModel(context))
    }

    /**
     * 素材包整个不在设备上的诚实失败：话要说清是缺引擎素材（与卡片拦下点击时**同一句**，
     * 同一件事不能两套措辞），且偏好一个字节都不动（调用方拿到 failure 就不写）。
     */
    @Test
    fun `a missing engine pack fails with the same honest reason the card shows`() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        app.applicationInfo.flags = app.applicationInfo.flags or android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE
        val packId = TrialModels.ALL.first { it.renderer == DhEngineId.VRM && it.assetPath == null }.id

        val result = TrialVrmModels.install(context, packId)
        assertTrue("槽里什么都没有时必须失败", result.isFailure)
        assertEquals(TrialVrmModels.ENGINE_ASSETS_MISSING, result.exceptionOrNull()?.message)
    }
}
