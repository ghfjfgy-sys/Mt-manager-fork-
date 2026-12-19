package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class AiChatSession(
    val id: String,
    val title: String = "New Chat",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val messages: List<AiChatMessage> = emptyList()
)

/**
 * Local JSON persistence for ChatGPT-style multi-conversation AI history.
 */
object AiSessionStore {

    private const val MAX_SESSIONS = 40
    private const val MAX_MESSAGES_PER_SESSION = 80

    fun createEmptySession(now: Long = System.currentTimeMillis()): AiChatSession =
        AiChatSession(
            id = "chat_${now}_${(100..999).random()}",
            title = "New Chat",
            createdAt = now,
            updatedAt = now,
            messages = emptyList()
        )

    fun deriveTitle(messages: List<AiChatMessage>, fallback: String = "New Chat"): String {
        val firstUser = messages.firstOrNull { it.isUser && it.text.isNotBlank() }?.text?.trim()
            ?: return fallback
        val singleLine = firstUser.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (singleLine.isEmpty()) return fallback
        return if (singleLine.length <= 40) singleLine else "${singleLine.take(39).trimEnd()}…"
    }

    fun loadSessions(file: File): List<AiChatSession> {
        if (!file.exists() || !file.canRead()) return emptyList()
        return runCatching {
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) return emptyList()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    val title = obj.optString("title").ifBlank { "New Chat" }
                    val createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    val updatedAt = obj.optLong("updatedAt", createdAt)
                    val msgArr = obj.optJSONArray("messages") ?: JSONArray()
                    val msgs = buildList {
                        for (m in 0 until msgArr.length()) {
                            val mo = msgArr.optJSONObject(m) ?: continue
                            add(decodeMessage(mo))
                        }
                    }
                    add(
                        AiChatSession(
                            id = id,
                            title = title,
                            createdAt = createdAt,
                            updatedAt = updatedAt,
                            messages = msgs
                        )
                    )
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    fun saveSessions(file: File, sessions: List<AiChatSession>) {
        runCatching {
            file.parentFile?.mkdirs()
            val trimmed = sessions
                .sortedByDescending { it.updatedAt }
                .take(MAX_SESSIONS)
            val arr = JSONArray()
            trimmed.forEach { session ->
                arr.put(JSONObject().apply {
                    put("id", session.id)
                    put("title", session.title)
                    put("createdAt", session.createdAt)
                    put("updatedAt", session.updatedAt)
                    put("messages", JSONArray().apply {
                        session.messages.takeLast(MAX_MESSAGES_PER_SESSION).forEach { msg ->
                            put(encodeMessage(msg))
                        }
                    })
                })
            }
            file.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    private fun encodeMessage(msg: AiChatMessage): JSONObject = JSONObject().apply {
        put("id", msg.id)
        put("isUser", msg.isUser)
        put("text", msg.text)
        put("isError", msg.isError)
        put("wantsContinue", msg.wantsContinue)
        put("continueReason", msg.continueReason)
        put("toolTrace", JSONArray().apply { msg.toolTrace.forEach { put(it) } })
        put("actions", JSONArray().apply {
            msg.actions.forEach { act ->
                put(JSONObject().apply {
                    put("id", act.id)
                    put("actionType", act.actionType)
                    put("path", act.path)
                    put("newName", act.newName)
                    put("content", act.content.take(32_000))
                    put("command", act.command)
                    if (act.minSdk != null) put("minSdk", act.minSdk)
                    if (act.targetSdk != null) put("targetSdk", act.targetSdk)
                    put("description", act.description)
                    put("applied", act.applied)
                    put("dismissed", act.dismissed)
                    if (act.resultMessage != null) put("resultMessage", act.resultMessage)
                })
            }
        })
    }

    private fun decodeMessage(obj: JSONObject): AiChatMessage {
        val traceArr = obj.optJSONArray("toolTrace") ?: JSONArray()
        val trace = List(traceArr.length()) { idx -> traceArr.optString(idx) }.filter { it.isNotBlank() }

        val actArr = obj.optJSONArray("actions") ?: JSONArray()
        val actions = buildList {
            for (i in 0 until actArr.length()) {
                val ao = actArr.optJSONObject(i) ?: continue
                add(
                    AiProposedAction(
                        id = ao.optString("id"),
                        actionType = ao.optString("actionType"),
                        path = ao.optString("path"),
                        newName = ao.optString("newName"),
                        content = ao.optString("content"),
                        command = ao.optString("command"),
                        minSdk = if (ao.has("minSdk")) ao.optInt("minSdk") else null,
                        targetSdk = if (ao.has("targetSdk")) ao.optInt("targetSdk") else null,
                        description = ao.optString("description"),
                        applied = ao.optBoolean("applied", false),
                        dismissed = ao.optBoolean("dismissed", false),
                        resultMessage = if (ao.has("resultMessage") && !ao.isNull("resultMessage")) {
                            ao.optString("resultMessage")
                        } else null
                    )
                )
            }
        }
        return AiChatMessage(
            id = obj.optString("id"),
            isUser = obj.optBoolean("isUser", false),
            text = obj.optString("text"),
            actions = actions,
            toolTrace = trace,
            isError = obj.optBoolean("isError", false),
            wantsContinue = obj.optBoolean("wantsContinue", false),
            continueReason = obj.optString("continueReason")
        )
    }
}
