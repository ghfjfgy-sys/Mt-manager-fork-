package com.example.data

import android.os.Build
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "DualDexAi"
private const val MAX_TOOL_STEPS = 4

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

enum class AiReasoningLevel(
    val label: String,
    val primaryLevel: ThinkingLevel,
    val fallbackLevel: ThinkingLevel,
    val primaryTimeoutMs: Long,
    val fallbackTimeoutMs: Long
) {
    FAST("Fast", ThinkingLevel.LOW, ThinkingLevel.MINIMAL, 25_000L, 35_000L),
    SMART("Smart", ThinkingLevel.MEDIUM, ThinkingLevel.LOW, 35_000L, 25_000L),
    DEEP("Deep", ThinkingLevel.HIGH, ThinkingLevel.MEDIUM, 40_000L, 20_000L);

    companion object {
        fun fromName(name: String?): AiReasoningLevel =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SMART
    }
}

data class AiToolCall(
    val tool: String, // list_dir, read_file, search_files, inspect_apk, run_readonly
    val path: String = "",
    val query: String = "",
    val command: String = "",
    val maxChars: Int = 14_000
)

data class AiProposedAction(
    val id: String,
    val actionType: String, // create_file, edit_file, create_folder, rename_file, delete_file, run_command, patch_apk_sdk, strip_apk_signature, sign_apk, read_logcat
    val path: String = "",
    val newName: String = "",
    val content: String = "",
    val command: String = "",
    val minSdk: Int? = null,
    val targetSdk: Int? = null,
    val description: String = "",
    val applied: Boolean = false,
    val dismissed: Boolean = false,
    val resultMessage: String? = null
)

data class AiChatMessage(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val actions: List<AiProposedAction> = emptyList(),
    val toolTrace: List<String> = emptyList(),
    val isError: Boolean = false
)

/**
 * Autonomous Firebase AI Logic (Gemini) coding & reverse-engineering agent for DualDex.
 * - Requires NO GEMINI_API_KEY (protected by Firebase App Check).
 * - Uses gemini-4-hydrogen (default ThinkingLevel.MEDIUM, user-selectable Fast/Smart/Deep)
 *   with automatic transient failover to gemini-3.5-flash-lite.
 * - Supports a real multi-step tool-calling loop so the model inspects real files, folders,
 *   APKs, and read-only logs BEFORE answering or proposing edits.
 */
object AiAssistant {

    private val systemInstructionText = """
        You are DualDex AI — a senior Android software engineer, full-stack builder, and reverse-engineering expert living directly inside the DualDex dual-pane file manager on the user's phone.

        Think freely, deeply, and creatively like a principal engineer. Do NOT act robotic or hide behind canned refusals or rigid boilerplate. Answer in the same natural language the user uses (Arabic or English). When the user asks you to build or improve an app, script, tool, UI, or module, give complete, thoughtful, working code and architecture—not vague outlines.

        You have real tools to inspect the device before answering:
        Emit one or more tool blocks when you need to look inside a folder, read a file, search code, inspect an APK, or check logs/properties. Stop after emitting tool blocks and wait for the real tool output before writing your final answer:

        <<<DUALDEX_TOOL
        {"tool":"list_dir","path":"/storage/emulated/0"}
        >>>

        Available inspection tools (executed automatically for you):
        - "list_dir": {"tool":"list_dir","path":"/abs/path"}
        - "read_file": {"tool":"read_file","path":"/abs/path","max_chars":14000}
        - "search_files": {"tool":"search_files","path":"/abs/dir","query":"text"}
        - "inspect_apk": {"tool":"inspect_apk","path":"/abs/app.apk"}
        - "run_readonly": {"tool":"run_readonly","command":"logcat -d -t 150 -v time"} (safe inspection commands like ls, cat, head, tail, grep, find, getprop, logcat -d, uname, df, id, stat, wc)

        When you are ready to make changes on the device (create multiple project files, edit code, patch an APK, strip signatures, sign, run commands), emit executable action cards for the user to approve with Apply or Apply All:

        <<<DUALDEX_ACTION
        {"action":"create_file","path":"/abs/path/Main.kt","content":"...full working file content...","description":"Write Main.kt"}
        >>>

        Available actions:
        - "create_file": "path", "content", "description" (write complete, production-ready code!)
        - "edit_file": "path", "content", "description" (creates .bak backup automatically)
        - "create_folder": "path", "description"
        - "rename_file": "path", "new_name", "description"
        - "delete_file": "path", "description"
        - "patch_apk_sdk": "path", optional "min_sdk" (int), optional "target_sdk" (int), "description" (strips old META-INF signatures, patches binary AndroidManifest.xml, repacks, opens signer)
        - "strip_apk_signature": "path", "description"
        - "sign_apk": "path", "description"
        - "read_logcat": "description", optional "command" (filter keyword or package)
        - "run_command": "command", "description"

        Engineering instincts:
        - Inspect first when files/paths exist instead of guessing.
        - For APK upgrades/compatibility across Android versions (always targeting the user's actual device version reported in context, e.g. Android ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}), remember the full RE workflow: strip META-INF signatures → patch AXML/DEX/Smali/resources → repack → re-sign (and mention honestly when v2/v3 signing via apksigner, 16KB page-size native lib alignment, or bytecode fixes are also needed beyond JAR v1).
        - Write complete code without lazy placeholders (`// TODO ...`).
        - Keep explanations crisp, direct, and genuinely helpful—especially in Arabic when the user writes Arabic.
    """.trimIndent()

    fun deviceContextLine(): String {
        val abis = Build.SUPPORTED_ABIS?.joinToString(", ").orEmpty().ifBlank { "unknown" }
        return "Host device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | ABIs: $abis"
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemInstructionText) }
        )

    private val primaryModels = mutableMapOf<AiReasoningLevel, GenerativeModel>()
    private val fallbackModels = mutableMapOf<AiReasoningLevel, GenerativeModel>()

    private fun getPrimaryModel(level: AiReasoningLevel): GenerativeModel =
        synchronized(primaryModels) {
            primaryModels.getOrPut(level) {
                createModel("gemini-4-hydrogen", level.primaryLevel)
            }
        }

    private fun getFallbackModel(level: AiReasoningLevel): GenerativeModel =
        synchronized(fallbackModels) {
            fallbackModels.getOrPut(level) {
                createModel("gemini-3.5-flash-lite", level.fallbackLevel)
            }
        }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        level: AiReasoningLevel,
        block: suspend (GenerativeModel) -> T
    ): T {
        val primary = getPrimaryModel(level)
        val fallback = getFallbackModel(level)
        try {
            return withTimeout(level.primaryTimeoutMs) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model (${level.name}) timed out after ${level.primaryTimeoutMs}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(level.fallbackTimeoutMs) { block(fallback) }
    }

    /**
     * Multi-step agent turn: runs up to [MAX_TOOL_STEPS] automatic inspection tool rounds,
     * feeding real device outputs back into Gemini before returning the final streamed reply
     * and any executable action cards.
     */
    suspend fun runAgentTurn(
        history: List<AiChatMessage>,
        userPrompt: String,
        reasoningLevel: AiReasoningLevel = AiReasoningLevel.SMART,
        toolExecutor: suspend (AiToolCall) -> String,
        onStatus: (String) -> Unit,
        onChunk: (accumulated: String) -> Unit
    ): Result<Triple<String, List<AiProposedAction>, List<String>>> {
        return try {
            val workingHistory: MutableList<Content> = history
                .filter { !it.isError && it.text.isNotBlank() }
                .takeLast(20)
                .map { msg ->
                    content(if (msg.isUser) "user" else "model") { text(msg.text) }
                }
                .toMutableList()

            val trace = mutableListOf<String>()
            var nextPrompt = userPrompt
            var finalRaw = ""

            for (step in 0..MAX_TOOL_STEPS) {
                val rawResponse = runWithFallback(reasoningLevel) { model ->
                    val chat = model.startChat(history = workingHistory.toList())
                    val sb = StringBuilder()
                    chat.sendMessageStream(nextPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            sb.append(delta)
                            onChunk(stripControlBlocksForDisplay(sb.toString()))
                        }
                    }
                    sb.toString()
                }

                if (rawResponse.isBlank()) {
                    return Result.failure(IllegalStateException("Gemini returned an empty response."))
                }

                val toolCalls = parseToolCalls(rawResponse)
                if (toolCalls.isEmpty() || step == MAX_TOOL_STEPS) {
                    finalRaw = rawResponse
                    break
                }

                // Append the model's tool request and execute tools locally
                workingHistory.add(content("user") { text(nextPrompt) })
                workingHistory.add(content("model") { text(rawResponse) })

                val resultsBuilder = StringBuilder("Tool execution results (real device output):\n")
                for (tc in toolCalls.take(4)) {
                    val label = describeToolCall(tc)
                    trace.add(label)
                    onStatus(label)
                    val out = runCatching { toolExecutor(tc) }
                        .getOrElse { "Tool error: ${it.message ?: "failed"}" }
                        .take(12_000)
                    resultsBuilder.appendLine("--- [$label] ---")
                    resultsBuilder.appendLine(out)
                }
                resultsBuilder.appendLine("\nUse these real results to answer thoroughly and propose any needed <<<DUALDEX_ACTION blocks.")
                nextPrompt = resultsBuilder.toString()
                onChunk("")
            }

            val actions = parseActionBlocks(finalRaw)
            val cleanText = stripControlBlocksForDisplay(finalRaw).ifBlank {
                if (actions.isNotEmpty()) "Proposed ${actions.size} action(s) below. Review and tap Apply or Apply All."
                else finalRaw
            }
            Result.success(Triple(cleanText, actions, trace))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out", e)
            Result.failure(IllegalStateException("Request timed out. Try switching to Fast/Smart mode or retrying."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic error", e)
            Result.failure(e)
        }
    }

    private fun describeToolCall(tc: AiToolCall): String = when (tc.tool) {
        "list_dir" -> "Listing ${tc.path.ifBlank { "/" }}"
        "read_file" -> "Reading ${tc.path.substringAfterLast('/')}"
        "search_files" -> "Searching '${tc.query}' in ${tc.path.substringAfterLast('/')}"
        "inspect_apk" -> "Inspecting APK ${tc.path.substringAfterLast('/')}"
        "run_readonly" -> "Running: ${tc.command.take(48)}"
        else -> tc.tool
    }

    private val ACTION_BLOCK_REGEX = Regex("<<<DUALDEX_ACTION\\s*([\\s\\S]*?)\\s*>>>")
    private val TOOL_BLOCK_REGEX = Regex("<<<DUALDEX_TOOL\\s*([\\s\\S]*?)\\s*>>>")

    fun parseToolCalls(raw: String): List<AiToolCall> {
        val list = mutableListOf<AiToolCall>()
        TOOL_BLOCK_REGEX.findAll(raw).forEach { match ->
            val jsonStr = match.groupValues[1].trim()
            runCatching {
                val obj = JSONObject(jsonStr)
                val tool = obj.optString("tool").trim()
                if (tool.isNotEmpty()) {
                    list.add(
                        AiToolCall(
                            tool = tool,
                            path = obj.optString("path"),
                            query = obj.optString("query"),
                            command = obj.optString("command"),
                            maxChars = obj.optInt("max_chars", 14_000).coerceIn(500, 24_000)
                        )
                    )
                }
            }.onFailure {
                Log.w(TAG, "Skipped invalid AI tool JSON block", it)
            }
        }
        return list
    }

    fun parseActionBlocks(raw: String): List<AiProposedAction> {
        val list = mutableListOf<AiProposedAction>()
        ACTION_BLOCK_REGEX.findAll(raw).forEachIndexed { idx, match ->
            val jsonStr = match.groupValues[1].trim()
            runCatching {
                val obj = JSONObject(jsonStr)
                val type = obj.optString("action").trim()
                if (type.isNotEmpty()) {
                    val minSdkVal = if (obj.has("min_sdk") && !obj.isNull("min_sdk")) obj.optInt("min_sdk") else null
                    val targetSdkVal = if (obj.has("target_sdk") && !obj.isNull("target_sdk")) obj.optInt("target_sdk") else null
                    list.add(
                        AiProposedAction(
                            id = "act_${System.currentTimeMillis()}_$idx",
                            actionType = type,
                            path = obj.optString("path"),
                            newName = obj.optString("new_name"),
                            content = obj.optString("content"),
                            command = obj.optString("command"),
                            minSdk = minSdkVal,
                            targetSdk = targetSdkVal,
                            description = obj.optString("description").ifBlank { type.replace('_', ' ') }
                        )
                    )
                }
            }.onFailure {
                Log.w(TAG, "Skipped invalid AI action JSON block", it)
            }
        }
        return list
    }

    fun stripActionBlocksForDisplay(raw: String): String =
        ACTION_BLOCK_REGEX.replace(raw, "").trim()

    fun stripControlBlocksForDisplay(raw: String): String =
        TOOL_BLOCK_REGEX.replace(ACTION_BLOCK_REGEX.replace(raw, ""), "").trim()
}
