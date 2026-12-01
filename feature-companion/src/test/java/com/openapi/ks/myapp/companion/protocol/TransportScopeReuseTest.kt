package com.openapi.ks.myapp.companion.protocol

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 传输层的连接级协程域必须是「每次 connect 可重建」的。
 *
 * 真机 2026-12-01 12:26–13:00（V2279A）：首连正常，之后每次 `connect` 都在 20s
 * `CONNECT_TIMEOUT_MS` 后 `room_connect_timeout`；同一时刻 104 的 livekit 日志里
 * 手机 participant 是 active 的（ICE 已通）——说明房间连上了，只是端侧
 * `RoomEvent.Connected` 永远没被观察到。根因是 `disconnect()` 里 `scope.cancel()`
 * 之后，`scope` 是 `val`，而传输层实例在 ViewModel 生命周期内复用：
 * 被取消的域上 `scope.launch` 静默空转，事件收集协程再不启动。
 *
 * 规则用源码扫描钉住（与 DegradeDebugInjectTest 同一套做法）：
 * 1. `scope` 必须可重新赋值（`var`），不能是 `val`；
 * 2. `connect()` 必须在建连早期调 `ensureScopeAlive()`（在设置 CONNECTING 之前）。
 */
class TransportScopeReuseTest {

    private val root: File = File("..").canonicalFile
    private val transport: File = File(
        root,
        "feature-companion/src/main/java/com/openapi/ks/myapp/companion/LiveKitCompanionTransport.kt",
    )

    private fun connectFunBody(): String {
        val text = transport.readText()
        val start = text.indexOf("override suspend fun connect(")
        assertTrue("connect() 不存在", start >= 0)
        var depth = 0
        var end = -1
        for (i in text.indexOf('{', start)..text.lastIndex) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) { end = i; break }
                }
            }
        }
        return text.substring(start, if (end > start) end else text.length)
    }

    @Test
    fun `connection scope is reassignable, not a val`() {
        val text = transport.readText()
        assertTrue(
            "scope 必须是 var（disconnect 取消后要能在下一次 connect 重建）",
            Regex("""private\s+var\s+scope\s*=\s*newConnectionScope\(\)""").containsMatchIn(text),
        )
    }

    @Test
    fun `connect revives the cancelled scope before launching collectors`() {
        val body = connectFunBody()
        val revive = body.indexOf("ensureScopeAlive()")
        val connecting = body.indexOf("TransportConnection.CONNECTING")
        assertTrue("connect() 必须调用 ensureScopeAlive()", revive >= 0)
        assertTrue("重建必须发生在 CONNECTING 状态与事件收集之前", revive < connecting)
        assertTrue("connect() 里必须有事件收集的 scope.launch", body.contains("scope.launch"))
    }
}
