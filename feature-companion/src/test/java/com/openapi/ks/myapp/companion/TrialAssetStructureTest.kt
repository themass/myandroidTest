package com.openapi.ks.myapp.companion

import com.openapi.ks.myapp.dh.DhEngineId
import com.openapi.ks.myapp.dh.TrialModels
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 试验形象**资产结构**钉（协调会话 2026-11-30：SOURCES.md 纪律保持——URL / commit / 日期 /
 * 许可摘录；既有裁决：`live2dcubismcore.min.js` 绝不进模型目录）。
 *
 * 名单加一行而忘了放资产、或者资产里混进运行时，都是**装机后才炸**的问题（点了卡渲染不出来、
 * 或包里多出 Cubism Core）。这里在 JVM 测试里就把它们拦下：
 * 1. 每个带 `assetPath` 的试验条目，assets 里真有那份模型，且 live2d 目录符合加载约定
 *    （`<目录名>.model3.json` 存在、json 里的 `Moc` 指向的文件存在）；
 * 2. 每个模型目录带 `SOURCES.md`，且里面有仓库 URL、commit/取源、入库日期、许可摘录四要素；
 * 3. 模型目录里**没有任何 `.js` / `.wasm`**（Cubism Core/Framework 走与 pack 分离的通道）；
 * 4. moc3 的 header revision 过端侧版本闸（≤ [com.openapi.ks.dh.Live2dModelGate.CORE_MAX_MOC3_REVISION]）
 *    ——不过闸的模型装上去就是下一帧 SIGSEGV（真机 2026-11-24），列出来骗人。
 */
class TrialAssetStructureTest {

    private val moduleDir: File by lazy {
        val direct = File("src/debug/assets")
        if (direct.isDirectory) direct else File(repoRoot(), "feature-companion/src/debug/assets")
    }

    /**
     * debug 构建的**全部**资产根（与 `feature-companion/build.gradle` 里
     * `sourceSets.debug.assets.srcDir` 声明一致）。试验名单允许复用实验室现成资产
     * （Hiyori 就走这条路），所以结构检查必须按合并后的资产集合来，不能只查模块自己那份。
     */
    private val assetRoots: List<File> by lazy {
        listOf(
            moduleDir,
            File(repoRoot(), "demos/avatar-lab/app/src/main/assets"),
        )
    }

    /** 在合并后的 debug 资产里解析一个相对路径；找不到回 null。 */
    private fun asset(path: String): File? =
        assetRoots.map { File(it, path) }.firstOrNull { it.exists() }

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir"))
        while (dir != null && !File(dir, "settings.gradle").isFile) dir = dir.parentFile
        return checkNotNull(dir)
    }

    @Test
    fun `every trial entry has its asset in the debug source set`() {
        assertTrue("找不到 debug 资产目录 $moduleDir", moduleDir.isDirectory)
        for (entry in TrialModels.ALL.filter { it.assetPath != null }) {
            val root = asset(entry.assetPath!!)
            assertTrue("缺试验资产：${entry.id} → ${entry.assetPath}", root != null)
            if (entry.renderer == DhEngineId.LIVE2D) {
                val json = File(root!!, "${entry.id}.model3.json")
                assertTrue("${entry.id} 缺 ${entry.id}.model3.json（加载约定）", json.isFile)
                val text = json.readText()
                val moc = Regex("\"Moc\"\\s*:\\s*\"([^\"]+)\"").find(text)?.groupValues?.get(1)
                assertTrue("${entry.id} 的 model3.json 读不到 Moc 引用", moc != null)
                assertTrue("${entry.id} 缺数模文件 $moc", File(root, moc!!).isFile)
            }
        }
    }

    @Test
    fun `every trial model dir carries a SOURCES note with url commit date and license`() {
        for (entry in TrialModels.ALL.filter { it.assetPath != null }) {
            if (entry.renderer == DhEngineId.VRM) continue   // VRM 是单文件，没有目录
            val root = asset(entry.assetPath!!)
            assertTrue("缺试验资产目录：${entry.id}", root != null)
            val sources = File(root!!, "SOURCES.md")
            assertTrue("${entry.id} 缺 SOURCES.md（来源纪律）", sources.isFile)
            val text = sources.readText()
            assertTrue("${entry.id} SOURCES.md 缺仓库 URL", text.contains("https://"))
            assertTrue(
                "${entry.id} SOURCES.md 缺 commit / 取源记录",
                text.contains("commit", ignoreCase = true) || text.contains("HEAD"),
            )
            assertTrue("${entry.id} SOURCES.md 缺入库日期", text.contains("2026-"))
            assertTrue(
                "${entry.id} SOURCES.md 缺许可摘录",
                text.contains("License", ignoreCase = true) || text.contains("许可"),
            )
        }
    }

    @Test
    fun `no Cubism runtime or script sneaks into a trial model dir`() {
        for (entry in TrialModels.ALL.filter { it.assetPath != null && it.renderer == DhEngineId.LIVE2D }) {
            val root = checkNotNull(asset(entry.assetPath!!)) { "缺试验资产：${entry.id}" }
            val bad = root.walkTopDown().filter { it.isFile && (it.extension == "js" || it.extension == "wasm") }.toList()
            assertTrue("${entry.id} 模型目录里有运行时文件：$bad（Cubism Core 不进模型目录）", bad.isEmpty())
        }
    }

    @Test
    fun `every trial moc3 passes the on-device version gate`() {
        val max = com.openapi.ks.dh.Live2dModelGate.CORE_MAX_MOC3_REVISION
        for (entry in TrialModels.ALL.filter { it.assetPath != null && it.renderer == DhEngineId.LIVE2D }) {
            val root = checkNotNull(asset(entry.assetPath!!)) { "缺试验资产：${entry.id}" }
            val mocs = root.walkTopDown().filter { it.isFile && it.extension == "moc3" }.toList()
            assertTrue("${entry.id} 没有 moc3", mocs.isNotEmpty())
            for (moc in mocs) {
                val header = moc.inputStream().use { it.readNBytes(5) }
                assertTrue(
                    "${entry.id} 的 ${moc.name} 不是 MOC3",
                    header.size >= 5 && String(header, 0, 4, Charsets.US_ASCII) == "MOC3",
                )
                val rev = header[4].toInt() and 0xFF
                assertTrue(
                    "${entry.id} 的 ${moc.name} moc3 r$rev 过不了端侧闸（上限 r$max）——装了就是下一帧崩溃",
                    rev <= max,
                )
            }
        }
    }
}
