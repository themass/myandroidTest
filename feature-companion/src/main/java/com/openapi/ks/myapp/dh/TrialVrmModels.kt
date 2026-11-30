package com.openapi.ks.myapp.dh

import android.content.Context
import android.content.pm.ApplicationInfo
import com.openapi.ks.dh.AssetManifest
import com.openapi.ks.dh.AssetSpec
import com.openapi.ks.dh.AssetStore
import com.openapi.ks.dh.EngineAssets
import java.io.File
import java.io.IOException

/**
 * VRM 试验形象的**槽位**安装器（协调会话 2026-11-30：VRM 也进试验档，走既有 Lab/WebView
 * 通道，debug 可用即可）。
 *
 * 为什么是「槽位」而不是像 live2d 那样一模型一目录：通话页的 VRM 引擎
 * （[VrmDigitalHumanEngine]）只喂**一个** `.vrm`——文件路径写死在 [AssetManifest.vrm] 那条
 * `AssetSpec.relativePath` 上，页面经伪源 `MODEL_URL` 取它。所以换 VRM 模型 = 换那一个文件
 * 的内容，[TrialModels] 里 VRM 条目靠 `id` 记账（哪个模型现在占着槽位）。
 *
 * 纪律与 [Live2dTrialModels] 同一条：
 * - 只有 **debuggable** 包才装（release 里没有这些字节，也不会去动引擎素材包）；
 * - 先写暂存文件再 rename（中途失败不留半个文件，VRM 引擎不会读到截断的 glTF）；
 * - 补写 [AssetStore.markerRelativePath] 的完成标记，`AssetStore.isReady` 与引擎
 *   availability 继续认这个 pack，不会去重新下载；
 * - **只碰 debug 构建的引擎缓存**，不改 [AssetManifest]、不碰服务端名册/seed/TOS。
 */
object TrialVrmModels {

    private const val RECORD_FILE = ".trial-vrm-id"

    /** 槽位文件与完成标记（与 [AssetManifest.vrm] 那条 spec 逐字同源，不另写一份路径）。 */
    private class Slot(root: File) {
        val spec: AssetSpec = AssetManifest.assetsFor(EngineAssets.VRM).first()
        val model: File = File(root, spec.relativePath)
        val marker: File = File(root, AssetStore.markerRelativePath(spec))
        val record: File = File(root, "models/$RECORD_FILE")
    }

    /**
     * 现在槽位里是**试验名单里的哪一个**（没有就回空表）。
     * 没有记账文件时按 pack 自带的那份算（[AssetManifest] 下载的就是 TwistSample）。
     */
    fun readyIds(context: Context): List<String> {
        val root = DhLabBootstrap.assetStore(context).cacheRoot(EngineAssets.VRM)
        val slot = Slot(root)
        if (!(slot.model.isFile && slot.marker.isFile)) return emptyList()
        val recorded = runCatching { slot.record.readText().trim() }.getOrNull()
        val id = recorded ?: TrialModels.ALL.firstOrNull {
            it.renderer == DhEngineId.VRM && it.assetPath == null
        }?.id
        return listOfNotNull(id).filter { id2 -> TrialModels.ALL.any { it.id == id2 } }
    }

    /** 槽位里现装的试验模型 id（高亮用）；没有就 null。 */
    fun slotModel(context: Context): String? = readyIds(context).firstOrNull()

    /**
     * 把一个试验 VRM 装进槽位。非 debuggable / 名单外 / 资产缺失 / 写盘失败 → failure。
     * 装完记账文件写 id，下次进列表这张卡就是「已就绪」。
     *
     * `assetPath == null`（引擎素材包那份，如 TwistSample）走**还原**：把第一次换入前存的
     * 备份放回槽位——槽位只有一个文件，不存备份的话换过一次就再也回不去那张卡了。
     */
    @Synchronized
    fun install(context: Context, id: String): Result<File> = runCatching {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            throw IOException("试验形象只在 debug 构建可用")
        }
        val entry = TrialModels.entry(id)
            ?: throw IOException("不在试验名单里：$id")
        if (entry.renderer != DhEngineId.VRM) throw IOException("$id 不是 VRM 试验模型")

        val appContext = context.applicationContext
        val root = DhLabBootstrap.assetStore(appContext).cacheRoot(EngineAssets.VRM)
        val slot = Slot(root)
        val dir = requireNotNull(slot.model.parentFile)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建 VRM 模型目录")

        val assetPath = entry.assetPath
        if (assetPath == null) return@runCatching restoreFromBackup(slot)

        val bytes = runCatching { appContext.assets.open(assetPath).use { it.readBytes() } }
            .getOrElse { throw IOException("APK 里没有 $assetPath") }
        if (bytes.size < 1024) throw IOException("$assetPath 太小，不像是模型文件")

        val staging = File(dir, ".${slot.model.name}.trial-installing")
        staging.deleteRecursively()
        try {
            // 换入前先保住槽位里原来的那一份（只保一次）：VRM 只有一个槽，
            // 没有备份就换不过去另一张卡了（引擎素材包那份在 APK 里没有字节）。
            backupIfNeeded(slot)
            staging.writeBytes(bytes)
            if (slot.model.isFile && !slot.model.delete()) throw IOException("无法替换现有 VRM 模型")
            if (!staging.renameTo(slot.model)) throw IOException("无法换入 VRM 模型")
            slot.marker.parentFile?.mkdirs()
            if (!slot.marker.isFile) slot.marker.createNewFile()
            slot.record.parentFile?.mkdirs()
            slot.record.writeText(entry.id)
            slot.model
        } finally {
            staging.deleteRecursively()
        }
    }

    /** 备份当前槽位文件（存在且还没备过才拷）。 */
    private fun backupIfNeeded(slot: Slot) {
        if (!slot.model.isFile) return
        val backup = backupFile(slot)
        if (backup.isFile) return
        backup.parentFile?.mkdirs()
        slot.model.inputStream().use { input -> backup.outputStream().use { input.copyTo(it) } }
    }

    /** 把备份放回槽位；没备过 = 槽位里本来就是它，直接算成就位。 */
    private fun restoreFromBackup(slot: Slot): File {
        val backup = backupFile(slot)
        if (!backup.isFile) {
            if (!slot.model.isFile) throw IOException("引擎素材包里的 VRM 模型不在设备上")
            return slot.model
        }
        val staging = File(slot.model.parentFile, ".${slot.model.name}.trial-restoring")
        staging.deleteRecursively()
        try {
            backup.inputStream().use { input -> staging.outputStream().use { input.copyTo(it) } }
            if (slot.model.isFile && !slot.model.delete()) throw IOException("无法替换现有 VRM 模型")
            if (!staging.renameTo(slot.model)) throw IOException("无法还原 VRM 模型")
            slot.record.parentFile?.mkdirs()
            slot.record.writeText(
                TrialModels.ALL.firstOrNull { it.renderer == DhEngineId.VRM && it.assetPath == null }?.id.orEmpty(),
            )
            return slot.model
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun backupFile(slot: Slot): File =
        File(slot.model.parentFile, ".trial-vrm-backup/${slot.model.name}")
}
