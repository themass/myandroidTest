package com.openapi.ks.myapp.dh

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * lab「特效测试」入口的**收编把手**（D10，2026-11-30 真机走查）。
 *
 * 现象：通话页右上角浮着一行「特效测试」文字——debug 层的入口长在正式页正文层上，
 * 是「乱糟糟」的一部分。裁决（§3.2 + D10）：Lab on 时入口进工具盒「关于调试」段一行，
 * 页面上不再悬浮文字；点击行为不变（打开的还是同一块 lab 面板，走同一条 Gesture 词表）。
 *
 * 跨层不加签名（与 [LocalStageGestureGuard] / [com.openapi.ks.myapp.companion.LocalStageMotionFeed]
 * 同一思路）：通话页造一枚把手并 `provides` 下去，[DigitalHumanLabHost] 在 lab 门内**注册**
 * 自己（面板开合状态留在宿主里，抽屉行只是遥控器）；注册成功 = [available] = true，
 * 工具盒才出现那一行——门没开（生产包）时永远不会出现。
 * 没有 provider 的页面（聊天页/教学页）不注册也不隐藏浮片：浮片语义原样保留。
 */
class LabFxHandle internal constructor() {
    /** 宿主是否注册了入口（= lab 门开且有 onLabFxTest）。工具盒据此决定出不出现这一行。 */
    var available by mutableStateOf(false)
        private set

    private var toggle: (() -> Unit)? = null

    fun register(toggle: () -> Unit) {
        this.toggle = toggle
        available = true
    }

    fun unregister() {
        toggle = null
        available = false
    }

    /** 抽屉行点一下 = 原来点浮字：开/收同一块 lab 面板。 */
    fun togglePanel() {
        toggle?.invoke()
    }
}

@Composable
fun rememberLabFxHandle(): LabFxHandle = remember { LabFxHandle() }

/** 通话页 → 引擎宿主的 lab 入口把手（null = 这一页不收编，浮片照旧）。 */
val LocalLabFxHandle = compositionLocalOf<LabFxHandle?> { null }

/** 宿主侧登记：有把手就注册，离开组合就注销（把手 [available] 跟着走）。 */
@Composable
fun labFxRegisterHandle(toggle: () -> Unit) {
    val handle = LocalLabFxHandle.current
    DisposableEffect(handle, toggle) {
        if (handle != null) handle.register(toggle)
        onDispose { if (handle != null) handle.unregister() }
    }
}
