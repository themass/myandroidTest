package com.openapi.feature.chat.roles.domain

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * 导入一张角色卡的结果。
 *
 * [Success] 已经是可以直接交给服务端 `POST /v1/roles` 的三个字段（字段长度上限与服务端
 * 一致），[warnings] 是用户需要在确认前看到的「我替你改了什么」。
 */
sealed interface CardImport {
    data class Success(
        val name: String,
        val description: String,
        val prompt: String,
        val warnings: List<String>,
    ) : CardImport

    /** [reason] 直接给用户看，必须是人话，不能是解析异常。 */
    data class Failure(val reason: String) : CardImport
}

/**
 * SillyTavern 角色卡（V1 / V2 / V3）→ 我们的角色。
 *
 * 纯函数、不碰 Android，可在 JVM 上单测。V2/V3 的字段都在 `data` 对象里，V1 直接摊在
 * 顶层；两类都认，找不到 `data` 就按 V1 读。只取「能变成提示词」的字段，不解析作者、
 * 版本、扩展、lorebook——那是后续世界书的输入，不是角色本体。
 *
 * 三处替用户做的决定，都写进 [CardImport.Success.warnings]：
 * - 名字/简介超服务端上限时截断（服务端会 422，截断比失败更可用）；
 * - 设定拼起来超过 4000 字时按行截断；
 * - `{{char}}` / `{{user}}` 这类宏换成角色名与「用户」——服务端不认识宏，原样发过去
 *   她会真的念出大括号。
 */
object SillyTavernCardImporter {

    /** 与服务端 `RoleService` 的校验上限一致，改这里必须同步服务端。 */
    const val MAX_NAME = 40
    const val MAX_DESCRIPTION = 280
    const val MAX_PROMPT = 4000

    /**
     * 按文件内容分派：PNG 卡先取出内嵌 JSON，其余按 UTF-8 文本读。
     *
     * 文件选择器给回来的是一串字节，编码和容器都不由我们决定；把「是什么格式」的判断
     * 放在这里，UI 只负责读字节。
     */
    fun importFile(bytes: ByteArray): CardImport {
        if (PngCharaCard.isPng(bytes)) {
            val json = PngCharaCard.extract(bytes)
                ?: return CardImport.Failure("这张 PNG 里没有角色卡数据（chara/ccv3）")
            return import(json)
        }
        return import(String(bytes, Charsets.UTF_8))
    }

    fun import(json: String): CardImport {
        val root = runCatching { JsonParser.parseString(json) }.getOrNull()?.asObjectOrNull()
            ?: return CardImport.Failure("这不是一份角色卡：需要 JSON 对象")

        val card = cardObject(root) ?: root
        val warnings = mutableListOf<String>()

        val rawName = card.string("name")?.trim().orEmpty()
        if (rawName.isEmpty()) return CardImport.Failure("角色卡缺少名字")
        val name = truncate(rawName, MAX_NAME, "名字超过 $MAX_NAME 字，已截断", warnings)

        val fields = mapOf(
            "角色设定" to macro(card.string("description"), name),
            "性格" to macro(card.string("personality"), name),
            "场景" to macro(card.string("scenario"), name),
            "对话示例" to macro(card.string("mes_example"), name),
            "开场白" to macro(card.string("first_mes"), name),
            "额外指令" to macro(
                card.string("system_prompt") ?: card.string("post_history_instructions"),
                name,
            ),
        )
        if (fields.values.all { it.isBlank() }) {
            return CardImport.Failure("角色卡没有可用的设定内容")
        }

        val rawDescription = fields["角色设定"]!!.ifBlank { fields["性格"]!! }
            .ifBlank { fields["场景"]!! }
        val description = truncate(
            oneLine(rawDescription),
            MAX_DESCRIPTION,
            "简介超过 $MAX_DESCRIPTION 字，已截断",
            warnings,
        )

        val prompt = buildPrompt(name, fields, warnings)
        return CardImport.Success(name = name, description = description, prompt = prompt, warnings = warnings)
    }

    /**
     * V2/V3：`spec` 以 `chara_card_v` 开头，或顶层有 `data` 对象且带名字。
     * 只看 `data` 存在不够——有些导出工具会带一个空的 `data`。
     */
    private fun cardObject(root: JsonObject): JsonObject? {
        val data = root.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val spec = root.string("spec").orEmpty()
        return if (spec.startsWith("chara_card_v") || !data.string("name").isNullOrBlank()) data else null
    }

    private fun buildPrompt(
        name: String,
        fields: Map<String, String>,
        warnings: MutableList<String>,
    ): String {
        val body = buildString {
            append("你现在扮演「").append(name).append("」。")
            fields.forEach { (title, value) ->
                if (value.isBlank()) return@forEach
                append("\n\n【").append(title).append("】\n").append(value.trim())
            }
        }
        if (body.length <= MAX_PROMPT) return body
        warnings += "设定超过 $MAX_PROMPT 字，已截断（保留前面部分）"
        // 按行截断，避免把一句话从中间切断成半句指令。
        val cut = body.substring(0, MAX_PROMPT)
        val lastLine = cut.lastIndexOf('\n')
        return if (lastLine > MAX_PROMPT / 2) cut.substring(0, lastLine) else cut
    }

    /** 换行压成空格，避免列表里的简介被撑成多行。 */
    private fun oneLine(text: String): String = text.replace(Regex("\\s+"), " ").trim()

    /** `{{char}}` → 角色名，`{{user}}` → 用户；大小写不敏感，其余宏原样保留。 */
    private fun macro(text: String?, name: String): String {
        if (text.isNullOrBlank()) return ""
        return text
            .replace(Regex("\\{\\{\\s*char\\s*\\}\\}", RegexOption.IGNORE_CASE), name)
            .replace(Regex("\\{\\{\\s*user\\s*\\}\\}", RegexOption.IGNORE_CASE), "用户")
            .trim()
    }

    private fun truncate(
        text: String,
        max: Int,
        warning: String,
        warnings: MutableList<String>,
    ): String {
        if (text.length <= max) return text
        warnings += warning
        return text.substring(0, max).trimEnd()
    }

    private fun JsonElement.asObjectOrNull(): JsonObject? = if (isJsonObject) asJsonObject else null

    private fun JsonObject.string(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString
}
