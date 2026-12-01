package com.openapi.ks.myapp.dh

/**
 * 「复位」胶囊的出现条件（D10，2026-11-30 真机走查 /tmp/verify-20261130/q1-screen.png）。
 *
 * 现象：用户一次都没捏过，胶囊却常驻——因为它按**绝对** scale>1 判，而 Live2D 引擎出厂就是
 * 1.22（「人太小看不清唇形」那次定的默认档）。在用户眼里这就是 1x，于是舞台上多一枚点了没意义的控件。
 *
 * 裁决：出现与否按**偏离该引擎的出厂档**判（[resetPillVisible]）。默认 home=1f 时语义就是
 * 「放大过才显示」；Live2D 传 [LIVE2D_HOME_SCALE]，停在出厂档不显示，真的捏合过才给 undo。
 * 复位也使用同一个 home scale，并清除平移。
 */

/**
 * Live2D 舞台出厂档（原来散在 LabHost 的裸 `1.22f`）。它是「人太小看不清唇形」那次定的默认
 * 放大，不是用户放大——所以它不能触发「复位」（D10）。
 */
const val LIVE2D_HOME_SCALE = 1.22f

/**
 * 缩放偏离出厂档或平移超过一像素时提供复位；过滤微小浮点噪声。
 */
fun resetPillVisible(
    scale: Float,
    homeScale: Float = 1f,
    eps: Float = 1.01f,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
    offsetEps: Float = 1f,
): Boolean = scale / homeScale > eps || homeScale / scale > eps ||
    kotlin.math.abs(offsetX) > offsetEps || kotlin.math.abs(offsetY) > offsetEps
