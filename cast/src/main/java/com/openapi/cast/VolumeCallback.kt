package com.openapi.cast

/** 成功时 volume 为 0..100、error 为 null；失败时 volume 为 null。主线程调用。 */
fun interface VolumeCallback {
    fun onDone(volume: Int?, error: String?)
}
