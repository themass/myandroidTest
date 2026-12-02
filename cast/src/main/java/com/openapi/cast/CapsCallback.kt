package com.openapi.cast

/** 设备能力取证结果，主线程调用；拿不到时是保守默认值，不是 null。 */
fun interface CapsCallback {
    fun onDone(caps: DeviceCaps)
}
