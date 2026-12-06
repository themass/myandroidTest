package com.openapi.ks.myapp.companion

import android.content.Context

/**
 * 首屏演示的「看过」记录：同一设备同一角色只演一次（设计稿
 * `docs/design/2026-12-06-first-call-15s-demo.md` §3）。
 *
 * 按角色分开存，而不是一个全局布尔：换一个角色进来，她就是新的，第一次通话
 * 仍然值得展示「她会动、会对你反应」。存储方式与 [CompanionFaceCameraPrefs] 相同。
 */
class FirstCallDemoPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun seen(characterId: String): Boolean =
        if (characterId.isBlank()) true else prefs.getBoolean(key(characterId), false)

    fun markSeen(characterId: String) {
        if (characterId.isBlank()) return
        prefs.edit().putBoolean(key(characterId), true).apply()
    }

    /** 设置里「重置首屏演示」用（后续入口）；角色 id 为空时清空全部记录。 */
    fun reset(characterId: String? = null) {
        val editor = prefs.edit()
        if (characterId == null) editor.clear() else editor.remove(key(characterId))
        editor.apply()
    }

    private fun key(characterId: String) = "seen_$characterId"

    companion object {
        private const val PREFS = "companion_first_call_demo"
    }
}
