package com.openapi.ks.myapp.dh

import android.content.Context
import android.content.pm.ApplicationInfo
import com.openapi.ks.dh.AssetStore
import com.openapi.ks.dh.EngineAssets
import com.openapi.ks.dh.Live2dModelGate
import java.io.File
import java.io.IOException

/**
 * 「试验形象」的安装器（用户 2026-11-30：把现成的和 GitHub 开源的 live2d 模型都接进
 * 「她长什么样」，UI 按上线标准，**模型本身是测试态、不进生产**）。
 *
 * 与 [OriginalAvatarDemo.install] 同一条链、同一套纪律：
 * - 只有 **debuggable** 包才装：试验模型的字节只存在于 debug 资产（release APK 里没有），
 *   所以下游（列表、名册、seed、TOS 发布链）永远不会在 release 里看到它们；
 * - 装到 [EngineAssets.LIVE2D] 的引擎缓存里，目录名 = [Live2dModels.Entry.id]，
 *   于是加载约定 `<目录名>.model3.json`、版本闸、`live2dPresentModels()` 全部照原样适用
 *   ——**没有第二套加载路径**；
 * - **先过 [Live2dModelGate] 再落地**（真机 SIGSEGV 2026-11-24：moc3 比端侧 Core 新，
 *   装了就是下一帧空指针），暂存目录不合格整目录丢弃；
 * - 原子换入（staging → rename），失败不破坏已有版本；
 * - 每个模型目录带 `SOURCES.md`（来源 / commit / 下载日期 / 许可摘录）；**Cubism Core
 *   与任何 `.js` 不进模型目录**（既有裁决），这里连复制都跳过，防止误打包。
 */
object Live2dTrialModels {

    private const val VERSION_FILE = ".asset-version"

    /** 不往设备缓存里落的东西：文档、Cubism 运行时（裁决）、macOS 垃圾。 */
    private val skipNames = setOf("SOURCES.md", ".DS_Store")
    private val skipSuffixes = listOf(".js", ".wasm")

    /**
     * 装一个试验模型到引擎缓存。已装且版本标记一致 = 直接回目录（幂等，点第二次不重拷）。
     * 回 failure 的情况：非 debuggable 包、名单外、资产缺失、版本闸拒绝。
     */
    @Synchronized
    fun install(context: Context, modelDir: String): Result<File> = runCatching {
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) {
            throw IOException("试验形象只在 debug 构建可用")
        }
        val entry = Live2dModels.trialEntry(modelDir)
            ?: throw IOException("不在试验名单里：$modelDir")

        val appContext = context.applicationContext
        val root = AssetStore(appContext).cacheRoot(EngineAssets.LIVE2D)
        val target = File(root, entry.id)
        val version = File(target, VERSION_FILE)
        if (version.isFile && version.readText() == entry.packVersion &&
            File(target, "${entry.id}.model3.json").isFile
        ) {
            return@runCatching target
        }

        if (!root.exists() && !root.mkdirs()) throw IOException("无法创建 Live2D 缓存")
        val staging = File(root, ".${entry.id}.trial-installing")
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw IOException("无法创建试验形象暂存目录")
        try {
            val copied = copyAssetTree(appContext.assets, entry.assetPath, staging)
            if (copied == 0) throw IOException("APK 里没有 ${entry.assetPath} 的模型文件")
            if (!File(staging, "${entry.id}.model3.json").isFile) {
                throw IOException("缺 ${entry.id}.model3.json（加载约定要求与目录同名）")
            }
            Live2dModelGate.rejectReasonInDir(staging, "${entry.id}.model3.json")?.let { reason ->
                throw IOException(reason)
            }
            File(staging, VERSION_FILE).writeText(entry.packVersion)
            if (target.exists() && !target.deleteRecursively()) {
                throw IOException("无法替换已存在的试验形象")
            }
            if (!staging.renameTo(target)) throw IOException("无法换入试验形象")
            target
        } finally {
            staging.deleteRecursively()
        }
    }

    /**
     * 递归拷 assets 目录的**内容**到 target。`AssetManager.list` 对文件回空数组，
     * 所以「空列表 = 是文件」；跳过 [skipNames] / [skipSuffixes]。
     */
    private fun copyAssetTree(assets: android.content.res.AssetManager, path: String, target: File): Int {
        val names = assets.list(path) ?: return 0
        if (names.isEmpty()) {
            val leaf = path.substringAfterLast('/')
            if (leaf in skipNames || skipSuffixes.any { leaf.endsWith(it) }) return 0
            File(target, leaf).outputStream().use { out ->
                assets.open(path).use { input -> input.copyTo(out) }
            }
            return 1
        }
        var count = 0
        for (name in names) {
            if (name in skipNames || skipSuffixes.any { name.endsWith(it) }) continue
            val child = "$path/$name"
            val kids = assets.list(child)
            if (kids != null && kids.isNotEmpty()) {
                val sub = File(target, name)
                if (!sub.mkdirs()) throw IOException("无法创建目录 ${sub.name}")
                count += copyAssetTree(assets, child, sub)
            } else {
                File(target, name).outputStream().use { out ->
                    assets.open(child).use { input -> input.copyTo(out) }
                }
                count++
            }
        }
        return count
    }

    /** 当前装了哪些试验模型（cacheRoot 目录存在且过版本闸）——与 [live2dPresentModels] 同判据。 */
    fun installed(context: Context): List<String> = live2dPresentModels(context).filter { it in Live2dModels.TRIAL_IDS }
}
