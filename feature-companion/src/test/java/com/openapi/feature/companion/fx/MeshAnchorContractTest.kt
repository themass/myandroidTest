package com.openapi.feature.companion.fx

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * her 包 payload 锚点（契约 §3.1c 的封闭二选一）在端侧的解析与校验。
 *
 * 数值约定的引证全部落在自查笔记
 * `docs/research/2026-11-30-mesh-anchor-barycentric-conventions.md`：
 * DenchiSoft/VTubeStudio@edc695a3 `Events/README.md:560`（参照被点三角形的三顶点）、
 * `:696`（Σ=1，容差 0.01）、`README.md:2255`（Σ≠1 出界报错 1054）、`:695`（下标非负）。
 *
 * 这些测试刻意拿 **VTS 文档自己的样例**当夹具——我方解析器必须能吃下 VTS 明文给出的
 * 那一组六字段（`Events/README.md:588-596`），否则「1:1 对齐 hitInfo」就是空话。
 * org.json 要真实现，走 Robolectric（同 `Live2dPackFactsHitAreasTest` 的先例）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MeshAnchorContractTest {

    private fun json(s: String) = JSONObject(s)

    // ---------- screen 型 ----------

    @Test
    fun screen_parses() {
        val r = PackAnchors.parse(json("""{"type":"screen","x":0.5,"y":0.28}"""))
        assertTrue(r.errors.joinToString(), r.errors.isEmpty())
        val a = r.anchor as PackAnchors.Screen
        assertEquals(0.5f, a.x, 1e-6f)
        assertEquals(0.28f, a.y, 1e-6f)
    }

    @Test
    fun screen_nonNumericCoordinate_isRejected() {
        val r = PackAnchors.parse(json("""{"type":"screen","x":"head","y":0.28}"""))
        assertNull(r.anchor)
        assertTrue(r.errors.any { it.contains("x") })
    }

    // ---------- mesh 型：VTS 文档样例原样可吃 ----------

    /** `Events/README.md:588-596` 的 hitInfo（去掉文档 :556 明示无用的 angle/size）。 */
    private val vtsSample =
        """{"type":"mesh","art_mesh_id":"hair_right6","vertex_ids":[80,76,75],""" +
            """"weights":[0.4725686013698578,0.07506437599658966,0.45236700773239136]}"""

    @Test
    fun mesh_acceptsVtsDocumentedSample() {
        val r = PackAnchors.parse(json(vtsSample))
        assertTrue(r.errors.joinToString(), r.errors.isEmpty())
        val a = r.anchor as PackAnchors.Mesh
        assertEquals("hair_right6", a.artMeshId)
        assertEquals(listOf(80, 76, 75), a.vertexIds)
        assertEquals(3, a.weights.size)
    }

    @Test
    fun mesh_missingVertexIds_isRejectedWithTheReason() {
        // 自查发现的缺口：只给 weights[3] 定不了三角形（一个 mesh 几十上百个三角形），
        // 按 VTS 语义不可实现——必须报错，不能静默挑一个三角形。
        val r = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"hair_right6","weights":[0.5,0.25,0.25]}""")
        )
        assertNull(r.anchor)
        assertTrue(r.errors.any { it.contains("vertex_ids") })
    }

    @Test
    fun mesh_wrongArity_isRejected() {
        val two = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[1,2],"weights":[0.5,0.5]}""")
        )
        assertNull(two.anchor)
        assertTrue(two.errors.any { it.contains("3") })

        val four = PackAnchors.parse(
            json(
                """{"type":"mesh","art_mesh_id":"m","vertex_ids":[1,2,3,4],""" +
                    """"weights":[0.25,0.25,0.25,0.25]}"""
            )
        )
        assertNull(four.anchor)
        assertTrue(four.errors.any { it.contains("3") })
    }

    @Test
    fun mesh_weightsMustSumToOneWithinTolerance() {
        // :696 的容差是 0.01 —— 边界两侧都要钉。inside 刻意不压 1.01 那条线：
        // Float 舍入下 0.9f+0.09f+0.02f 离 0.01f 只差一个 ulp，钉语义不钉 ulp。
        val inside = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[1,2,3],"weights":[0.9,0.09,0.015]}""")
        )
        assertTrue(inside.errors.joinToString(), inside.errors.isEmpty())

        val outside = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[1,2,3],"weights":[0.9,0.0,0.0]}""")
        )
        assertNull(outside.anchor)
        assertTrue(outside.errors.any { it.contains("Σ") || it.contains("sum") })
    }

    @Test
    fun mesh_negativeWeight_isRejected() {
        // Σ=1 但带负权重 = 点在三角形外（README.md:2255 正是这个理由报错）。
        val r = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[1,2,3],"weights":[1.2,-0.1,-0.1]}""")
        )
        assertNull(r.anchor)
        assertTrue(r.errors.any { it.contains("权重") || it.contains("weight") })
    }

    @Test
    fun mesh_negativeVertexId_isRejected() {
        val r = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[-1,2,3],"weights":[0.5,0.3,0.2]}""")
        )
        assertNull(r.anchor)
        assertTrue(r.errors.any { it.contains("vertex_ids") })
    }

    @Test
    fun mesh_blankArtMeshId_isRejected() {
        val r = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"","vertex_ids":[1,2,3],"weights":[0.5,0.3,0.2]}""")
        )
        assertNull(r.anchor)
        assertTrue(r.errors.any { it.contains("art_mesh_id") })
    }

    // ---------- 封闭二选一 ----------

    @Test
    fun closedSet_unknownType_isRejected() {
        val r = PackAnchors.parse(
            json("""{"type":"bone","name":"HEAD","weights":[0.5,0.3,0.2]}""")
        )
        assertNull(r.anchor)
        assertTrue(r.errors.any { it.contains("mesh") && it.contains("screen") })
    }

    @Test
    fun closedSet_missingType_isRejected() {
        val r = PackAnchors.parse(json("""{"x":0.5,"y":0.28}"""))
        assertNull(r.anchor)
        assertTrue(r.errors.isNotEmpty())
    }

    @Test
    fun nullJson_isRejected() {
        val r = PackAnchors.parse(null)
        assertNull(r.anchor)
        assertTrue(r.errors.isNotEmpty())
    }

    // ---------- 边界校验（钉死 moc3 的顶点表下标） ----------

    @Test
    fun validate_vertexIdsAgainstVertexCount() {
        val a = PackAnchors.parse(json(vtsSample)).anchor as PackAnchors.Mesh
        // 80 号下标在 80 个顶点的 mesh 上是**出界**的（区间是 [0, count)）。
        val bad = a.validateAgainst(80)
        assertTrue(bad.any { it.contains("80") })
        assertTrue(a.validateAgainst(81).isEmpty())
    }

    // ---------- 重心插值 ----------

    private val tri = listOf(
        PackAnchors.Pt(0f, 0f),
        PackAnchors.Pt(4f, 0f),
        PackAnchors.Pt(0f, 6f),
    )

    @Test
    fun interpolate_unitWeightsPickThatVertex() {
        val a = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[0,1,2],"weights":[1,0,0]}""")
        ).anchor as PackAnchors.Mesh
        val p = a.interpolate(tri)!!
        assertEquals(0f, p.x, 1e-6f)
        assertEquals(0f, p.y, 1e-6f)
    }

    @Test
    fun interpolate_centroid() {
        val a = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[0,1,2],"weights":[0.3333333,0.3333333,0.3333334]}""")
        ).anchor as PackAnchors.Mesh
        val p = a.interpolate(tri)!!
        assertEquals(4f / 3f, p.x, 1e-4f)
        assertEquals(2f, p.y, 1e-4f)
    }

    @Test
    fun interpolate_matchesHandComputedBarycentricPoint() {
        // P = 0.5·V1 + 0.25·V2 + 0.25·V3 = (0 + 1 + 0, 0 + 0 + 1.5) = (1, 1.5)
        val a = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[0,1,2],"weights":[0.5,0.25,0.25]}""")
        ).anchor as PackAnchors.Mesh
        val p = a.interpolate(tri)!!
        assertEquals(1f, p.x, 1e-6f)
        assertEquals(1.5f, p.y, 1e-6f)
    }

    @Test
    fun interpolate_wrongVertexCount_isNotSilent() {
        val a = PackAnchors.parse(
            json("""{"type":"mesh","art_mesh_id":"m","vertex_ids":[0,1,2],"weights":[0.5,0.25,0.25]}""")
        ).anchor as PackAnchors.Mesh
        assertNull(a.interpolate(tri.take(2)))
    }

    @Test
    fun screen_hasNoInterpolation() {
        val a = PackAnchors.parse(json("""{"type":"screen","x":0.5,"y":0.5}""")).anchor!!
        assertNotNull(a)
        // screen 不参与部件跟随：它没有重心可插值。
        assertTrue(a is PackAnchors.Screen)
    }
}
