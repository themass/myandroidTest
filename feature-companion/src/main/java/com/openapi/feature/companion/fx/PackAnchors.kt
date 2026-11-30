package com.openapi.feature.companion.fx

import org.json.JSONObject

/**
 * her 包 payload 锚点（契约 §3.1c 的封闭二选一）的端侧词汇表与校验——纯决策层，
 * 不 import 任何引擎符号（本包红线同 [StageEffect]）。
 *
 * 数值约定（自查笔记 `docs/research/2026-11-30-mesh-anchor-barycentric-conventions.md`，
 * 引证 DenchiSoft/VTubeStudio@edc695a3）：
 * - weights 是**无量纲归一化重心权重**：分量 ∈ [0,1]，Σ=1（VTS 订阅校验容差 ±0.01，
 *   `Events/README.md:696`；出界报错口径 `README.md:2255`）。
 * - 参照系是 `(vertex_ids)` 指认的那个三角形的三个顶点；VTS 从不把 weights 单独用——
 *   一个 mesh 有几十上百个三角形，**只给 weights 定不了三角形**（契约缺口，已由
 *   `vertex_ids` 补上，裁决见 §3.1c / 提交 c0c86004）。
 * - `vertex_ids` 读作**钉死 moc3 顶点表的下标**（文档级推理链见笔记 §3.3；范围校验
 *   [Mesh.validateAgainst] 把它变成可复验的工程事实）。
 *
 * 纪律：解析失败一律带原因（不静默降级到 screen——把「定不了点的 mesh 锚」画成
 * 视口点是撒谎）；今天词表里没有任何一条 MESH（[FxAssets] 的诚实说明），本类是
 * M 阶段部件跟随的输入形状，今天没有消费者在渲染路径上。
 */
object PackAnchors {

    /** 二维点（单位由调用方语境决定：mesh 插值输出 = Cubism 模型空间）。 */
    data class Pt(val x: Float, val y: Float)

    sealed interface Anchor

    /** `{type:"screen", x, y}`：视口归一化坐标（0..1，左上原点）——部件动它不动。 */
    data class Screen(val x: Float, val y: Float) : Anchor

    /**
     * `{type:"mesh", art_mesh_id, vertex_ids, weights}`：贴在会动的部件上。
     *
     * [vertexIds] 三个下标 + [weights] 三个归一化权重成组走（对齐 VTS hitInfo，
     * 去掉文档明示「目前无用途」的 angle/size）。
     */
    data class Mesh(
        val artMeshId: String,
        val vertexIds: List<Int>,
        val weights: List<Float>,
    ) : Anchor {

        /**
         * 下标范围校验：三项都必须在 `[0, vertexCount)`（vertexCount 从钉死的 moc3 字节读）。
         * VTS 侧的下标出界是「该点被静默剔除」（`Events/README.md:765`）；我方发布期/装载期
         * 必须**报错**，静默剔除等于贴纸凭空消失。
         */
        fun validateAgainst(vertexCount: Int): List<String> {
            val bad = vertexIds.filter { it < 0 || it >= vertexCount }
            return if (bad.isEmpty()) {
                emptyList()
            } else {
                listOf("vertex_ids 出界：$bad 不在 [0, $vertexCount)（art_mesh_id=$artMeshId）")
            }
        }

        /**
         * 重心插值 `P = Σ wᵢ·Vᵢ`（`Events/README.md:560` 的语义：权重乘以顶点位置
         * 即得精确点）。[triangle] 是渲染层**当帧变形后**的三个顶点，顺序对应
         * [vertexIds]。顶点数不对 = 数据链断了，返回 null 让调用方丢弃并记日志。
         */
        fun interpolate(triangle: List<Pt>): Pt? {
            if (triangle.size != 3 || weights.size != 3) return null
            var x = 0f
            var y = 0f
            for (i in 0..2) {
                x += weights[i] * triangle[i].x
                y += weights[i] * triangle[i].y
            }
            return Pt(x, y)
        }
    }

    data class Result(val anchor: Anchor?, val errors: List<String>)

    /**
     * 封闭二选一的解析 + 校验。错误全收集（一次报完，发布期好修）；任何一条错误
     * 都使 [Result.anchor] 为 null——半吊子锚点不进渲染路径。
     */
    fun parse(json: JSONObject?): Result {
        if (json == null) return Result(null, listOf("anchor 缺失（§3.1c 要求封闭二选一）"))
        val errors = mutableListOf<String>()
        val type = if (json.has("type")) json.optString("type") else null
        if (type.isNullOrEmpty()) {
            return Result(null, listOf("anchor 缺 type：必须是 mesh 或 screen（§3.1c 封闭二选一）"))
        }
        return when (type) {
            "screen" -> parseScreen(json, errors)
            "mesh" -> parseMesh(json, errors)
            else -> Result(null, listOf("anchor type=\"$type\" 不在封闭集合 {mesh, screen} 内"))
        }
    }

    private fun parseScreen(json: JSONObject, errors: MutableList<String>): Result {
        val x = json.optDouble("x", Double.NaN)
        val y = json.optDouble("y", Double.NaN)
        if (x.isNaN()) errors += "screen.x 缺失或非数值"
        if (y.isNaN()) errors += "screen.y 缺失或非数值"
        if (errors.isNotEmpty()) return Result(null, errors)
        return Result(Screen(x.toFloat(), y.toFloat()), emptyList())
    }

    private fun parseMesh(json: JSONObject, errors: MutableList<String>): Result {
        val artMeshId = json.optString("art_mesh_id", "")
        if (artMeshId.isBlank()) errors += "mesh.art_mesh_id 缺失或为空"

        val vertexIds = json.optJSONArray("vertex_ids")
        if (vertexIds == null) {
            // 这就是自查钉死的缺口：weights 单独存在定不了三角形，绝不猜一个三角形顶替。
            errors += "mesh.vertex_ids 缺失：weights[3] 没有三角形身份就无法求值（§3.1c/裁决 c0c86004）"
        } else if (vertexIds.length() != 3) {
            errors += "mesh.vertex_ids 必须恰好 3 个下标（实际 ${vertexIds.length()}）"
        }

        val weightsJson = json.optJSONArray("weights")
        val weights: List<Float>? = when {
            weightsJson == null -> { errors += "mesh.weights 缺失"; null }
            weightsJson.length() != 3 -> {
                errors += "mesh.weights 必须恰好 3 个权重（实际 ${weightsJson.length()}）"
                null
            }
            else -> (0..2).map { weightsJson.optDouble(it, Double.NaN).toFloat() }
        }

        if (weights != null) {
            if (weights.any { it.isNaN() }) {
                errors += "mesh.weights 含非数值项"
            } else {
                // 有界：负权重/大于 1 的点在三角形外（README.md:2255 的报错理由就是出界）。
                if (weights.any { it < 0f || it > 1f }) {
                    errors += "mesh.weights 权重越界：每项必须在 [0,1]（负权重=点在三角形外）$weights"
                }
                // 归一化：Σ=1 ± 0.01（VTS 订阅校验原文 Events/README.md:696）。
                val sum = weights.sum()
                if (kotlin.math.abs(sum - 1f) > WEIGHT_SUM_TOLERANCE) {
                    errors += "mesh.weights 未归一化：Σ=$sum，必须 Σ=1（容差 $WEIGHT_SUM_TOLERANCE）"
                }
            }
        }

        val ids: List<Int>? = if (vertexIds != null && vertexIds.length() == 3) {
            (0..2).map { vertexIds.optInt(it, -1) }
        } else {
            null
        }
        if (ids != null && ids.any { it < 0 }) {
            // 下标非负是 VTS 订阅校验原文（Events/README.md:695）；范围上限要到装载期
            // 对钉死的 moc3 顶点表再查一次（Mesh.validateAgainst）。
            errors += "mesh.vertex_ids 含负下标：$ids（Events/README.md:695 要求 non-negative）"
        }

        if (errors.isNotEmpty()) return Result(null, errors)
        return Result(Mesh(artMeshId, ids!!, weights!!), emptyList())
    }

    /** VTS ArtMeshTrackingEvent 订阅校验的容差（`Events/README.md:696`）。 */
    const val WEIGHT_SUM_TOLERANCE = 0.01f
}
