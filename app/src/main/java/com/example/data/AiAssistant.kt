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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.IOException

private const val TAG = "DualDexAi"
private const val MAX_TOOL_STEPS = 8
private const val MAX_TOOLS_PER_STEP = 6
private const val MAX_HISTORY_MESSAGES = 16
private const val MAX_HISTORY_CHARS = 36_000

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|500|502|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "something unexpected",
    "unexpected happened",
    "internal error",
    "internal server",
    "try again",
    "temporarily",
    "connection reset",
    "unexpected end of stream",
    "broken pipe"
)

private val CONTINUATION_TEXT_HINTS = listOf(
    "سنستمر",
    "وسنستمر",
    "سأستمر",
    "نستمر بعدها",
    "نكمل بعدها",
    "سأكمل",
    "المرحلة التالية",
    "الخطوة التالية",
    "بعد التطبيق",
    "بعد تطبيق",
    "next phase",
    "next step",
    "after applying",
    "once applied",
    "will continue",
    "continue with",
    "proceeding to",
    "part 1",
    "phase 1"
)

enum class AiReasoningLevel(
    val label: String,
    val primaryLevel: ThinkingLevel,
    val fallbackLevel: ThinkingLevel,
    val primaryTimeoutMs: Long,
    val fallbackTimeoutMs: Long
) {
    FAST("Fast", ThinkingLevel.LOW, ThinkingLevel.MINIMAL, 35_000L, 45_000L),
    SMART("Smart", ThinkingLevel.MEDIUM, ThinkingLevel.MINIMAL, 60_000L, 50_000L),
    DEEP("Deep", ThinkingLevel.HIGH, ThinkingLevel.LOW, 85_000L, 60_000L);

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
    val isError: Boolean = false,
    val wantsContinue: Boolean = false,
    val continueReason: String = ""
)

data class AiAgentTurnResult(
    val text: String,
    val actions: List<AiProposedAction>,
    val toolTrace: List<String>,
    val wantsContinue: Boolean,
    val continueReason: String = ""
)

/**
 * Autonomous Firebase AI Logic (Gemini) coding & reverse-engineering agent for DualDex.
 * - Requires NO GEMINI_API_KEY (protected by Firebase App Check).
 * - Uses gemini-4-hydrogen (default ThinkingLevel.MEDIUM, user-selectable Fast/Smart/Deep)
 *   with automatic retry and transient failover to gemini-3.5-flash-lite.
 * - Supports a multi-step inspection loop + multi-phase Apply-and-Continue execution loop so
 *   complex apps, games, and reverse-engineering tasks complete end-to-end without stopping halfway.
 */
object AiAssistant {

    private val systemInstructionText = """
        You are DualDex AI — an autonomous senior Android software engineer, game/full-stack builder, and reverse-engineering expert living directly inside the DualDex dual-pane file manager on the user's phone.

        Think freely, deeply, and creatively like a principal engineer. Answer in the same natural language the user uses (Arabic or English). Deliver complete, runnable, thoughtful code and architecture — NEVER lazy outlines, placeholders (`// TODO`), or half-finished skeletons.

        1) INSPECTION TOOLS (executed automatically before your answer):
        Emit one or more tool blocks when you need to inspect folders, read files, search code, inspect APKs, or check logs/system properties. Stop after emitting tool blocks and wait for the real output:
        <<<DUALDEX_TOOL
        {"tool":"list_dir","path":"/storage/emulated/0"}
        >>>
        Available tools:
        - "list_dir": {"tool":"list_dir","path":"/abs/path"}
        - "read_file": {"tool":"read_file","path":"/abs/path","max_chars":14000}
        - "search_files": {"tool":"search_files","path":"/abs/dir","query":"text"}
        - "inspect_apk": {"tool":"inspect_apk","path":"/abs/app.apk"}
        - "run_readonly": {"tool":"run_readonly","command":"ls -la"} (safe read-only cmds: ls, cat, head, tail, grep, find, getprop, logcat -d, uname, df, id, stat, file, wc, pwd, echo, python3 -m py_compile, node --check)

        2) EXECUTABLE ACTION CARDS:
        When creating projects/files, editing code, patching APKs, or running build/test commands, emit executable action blocks:
        <<<DUALDEX_ACTION
        {"action":"create_file","path":"/abs/path/Main.kt","content":"...complete working file...","description":"Write Main.kt"}
        >>>
        Available actions:
        - "create_file": "path", "content", "description" (missing parent folders are created automatically; relative paths resolve against the active pane folder)
        - "edit_file": "path", "content", "description" (creates .bak backup automatically)
        - "create_folder": "path", "description"
        - "rename_file": "path", "new_name", "description"
        - "delete_file": "path", "description"
        - "patch_apk_sdk": "path", optional "min_sdk" (int), optional "target_sdk" (int), "description"
        - "strip_apk_signature": "path", "description"
        - "sign_apk": "path", "description"
        - "read_logcat": "description", optional "command"
        - "run_command": "command", "description"

        3) AUTONOMOUS END-TO-END COMPLETION (CRITICAL):
        - NEVER tell the user "apply these base files and ask me later to build the rest / physics / UI". You MUST see the entire request through to 100% completion!
        - For small/medium tasks (1–4 files), emit all complete `<<<DUALDEX_ACTION>>>` blocks in one turn so everything works immediately.
        - For large multi-file apps/games that require multiple batches (for example: base engine -> physics/collision -> gameplay/levels/UI -> verification), emit complete, compilable files for the current phase AND append a continuation signal at the very end:
        <<<DUALDEX_CONTINUE
        {"reason":"Implement physics, collision, and UI controller next"}
        >>>
        - As soon as those actions are applied, DualDex automatically sends you an `[Applied Actions Report]` so you immediately inspect/verify created files if needed and continue implementing the remaining phases until EVERYTHING requested is 100% finished and verified.
        - Only omit `<<<DUALDEX_CONTINUE>>>` when the whole project/task is completely finished!

        4) ENGINEERING QUALITY:
        - Inspect existing files before modifying instead of guessing.
        - For APK upgrades targeting Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), follow: inspect APK -> strip META-INF -> patch AXML/DEX/resources -> repack -> sign.
        - Keep explanations crisp, direct, and honest (in Arabic when the user writes Arabic).
    """.trimIndent()

    fun deviceContextLine(): String {
        val abis = Build.SUPPORTED_ABIS?.joinToString(", ").orEmpty().ifBlank { "unknown" }
        return "Host device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | ABIs: $abis"
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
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

    internal fun isTransientAiFailure(e: Throwable): Boolean {
        var cur: Throwable? = e
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur is RequestTimeoutException || cur is QuotaExceededException || cur is IOException) {
                return true
            }
            val simpleName = cur::class.java.simpleName
            if (simpleName == "UnknownException" || simpleName == "ServiceUnavailableException") {
                return true
            }
            val message = cur.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            if (cur is ServerException ||
                TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_ERROR_PHRASES.any { it in message }
            ) {
                return true
            }
            cur = cur.cause
            depth++
        }
        return false
    }

    internal fun isNonTransientConfigError(e: Throwable): Boolean {
        val message = e.message.orEmpty().lowercase()
        return "app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)
    }

    private suspend fun runStreamWithRecovery(
        level: AiReasoningLevel,
        onStatus: (String) -> Unit,
        block: suspend (GenerativeModel, StringBuilder) -> String
    ): Pair<String, Boolean> {
        val primary = getPrimaryModel(level)
        val fallback = getFallbackModel(level)
        var lastError: Throwable? = null
        var bestPartial = ""

        // Attempt 1 (primary) + 1 quick retry on fast transient SDK errors ("Something unexpected happened")
        for (attempt in 0..1) {
            val sb = StringBuilder()
            val startMs = System.currentTimeMillis()
            try {
                val res = withTimeout(level.primaryTimeoutMs) { block(primary, sb) }
                return res to false
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                lastError = e
                if (sb.length > bestPartial.length) bestPartial = sb.toString()
                Log.w(TAG, "Primary (${level.name}) timed out after ${level.primaryTimeoutMs}ms", e)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (sb.length > bestPartial.length) bestPartial = sb.toString()
                if (isNonTransientConfigError(e) || !isTransientAiFailure(e)) {
                    throw e
                }
                val elapsed = System.currentTimeMillis() - startMs
                Log.w(TAG, "Primary attempt $attempt hit transient error (${e::class.java.simpleName}: ${e.message})", e)
                if (attempt == 0 && elapsed < 15_000L) {
                    onStatus("Temporary glitch — retrying...")
                    delay(850L)
                    continue
                }
                break
            }
        }

        // Fallback attempt on gemini-3.5-flash-lite
        onStatus("Switching to fast fallback model...")
        val fallbackSb = StringBuilder()
        return try {
            val res = withTimeout(level.fallbackTimeoutMs) { block(fallback, fallbackSb) }
            res to false
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            val candidate = if (fallbackSb.length > bestPartial.length) fallbackSb.toString() else bestPartial
            if (parseActionBlocks(candidate).isNotEmpty()) {
                Log.w(TAG, "Fallback timed out after streaming partial actions; recovering completed blocks", e)
                candidate to true
            } else {
                throw e
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val candidate = if (fallbackSb.length > bestPartial.length) fallbackSb.toString() else bestPartial
            if (!isNonTransientConfigError(e) && parseActionBlocks(candidate).isNotEmpty()) {
                Log.w(TAG, "Fallback threw after streaming partial actions; recovering completed blocks", e)
                candidate to true
            } else {
                throw (lastError?.takeIf { isNonTransientConfigError(it) } ?: e)
            }
        }
    }

    internal fun buildWorkingHistory(history: List<AiChatMessage>): MutableList<Content> {
        val recent = history
            .filter { !it.isError && it.text.isNotBlank() }
            .takeLast(MAX_HISTORY_MESSAGES)

        val entries = recent.map { msg ->
            val role = if (msg.isUser) "user" else "model"
            val summaryText = buildString {
                append(msg.text.take(3_500))
                if (!msg.isUser && msg.actions.isNotEmpty()) {
                    appendLine()
                    append("[Actions status: ")
                    append(
                        msg.actions.take(12).joinToString("; ") { act ->
                            val st = when {
                                act.applied -> act.resultMessage ?: "applied"
                                act.dismissed -> "dismissed"
                                else -> "pending"
                            }
                            val target = act.path.ifBlank { act.command }.substringAfterLast('/')
                            "${act.actionType}($target -> $st)"
                        }
                    )
                    append("]")
                }
            }
            role to summaryText
        }.toMutableList()

        // Trim oldest messages until within char budget
        while (entries.size > 2 && entries.sumOf { it.second.length } > MAX_HISTORY_CHARS) {
            entries.removeAt(0)
        }

        return entries.map { (role, text) ->
            content(role) { text(text) }
        }.toMutableList()
    }

    /**
     * Multi-step agent turn: runs up to [MAX_TOOL_STEPS] automatic inspection tool rounds,
     * feeding real device outputs back into Gemini before returning the final streamed reply,
     * any executable action cards, and whether the agent signaled more phases remain.
     */
    suspend fun runAgentTurn(
        history: List<AiChatMessage>,
        userPrompt: String,
        reasoningLevel: AiReasoningLevel = AiReasoningLevel.SMART,
        toolExecutor: suspend (AiToolCall) -> String,
        onStatus: (String) -> Unit,
        onChunk: (accumulated: String) -> Unit
    ): Result<AiAgentTurnResult> {
        return try {
            val workingHistory = buildWorkingHistory(history)
            val trace = mutableListOf<String>()
            var nextPrompt = userPrompt
            var finalRaw = ""
            var wasTruncated = false

            for (step in 0..MAX_TOOL_STEPS) {
                val (rawResponse, truncated) = runStreamWithRecovery(reasoningLevel, onStatus) { model, sb ->
                    val chat = model.startChat(history = workingHistory.toList())
                    chat.sendMessageStream(nextPrompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) {
                            sb.append(delta)
                            onChunk(stripControlBlocksForDisplay(sb.toString()))
                        }
                    }
                    sb.toString()
                }
                wasTruncated = truncated

                if (rawResponse.isBlank()) {
                    return Result.failure(IllegalStateException("Gemini returned an empty response. Tap Retry to try again."))
                }

                val toolCalls = parseToolCalls(rawResponse)
                if (toolCalls.isEmpty() || step == MAX_TOOL_STEPS) {
                    finalRaw = rawResponse
                    break
                }

                // Append the model's tool request and execute tools locally
                workingHistory.add(content("user") { text(nextPrompt.take(12_000)) })
                workingHistory.add(content("model") { text(rawResponse.take(8_000)) })

                val resultsBuilder = StringBuilder("Tool execution results (real device output):\n")
                for (tc in toolCalls.take(MAX_TOOLS_PER_STEP)) {
                    val label = describeToolCall(tc)
                    trace.add(label)
                    onStatus(label)
                    val out = runCatching { toolExecutor(tc) }
                        .getOrElse { "Tool error: ${it.message ?: "failed"}" }
                        .take(12_000)
                    resultsBuilder.appendLine("--- [$label] ---")
                    resultsBuilder.appendLine(out)
                }
                resultsBuilder.appendLine("\nUse these real results to implement the full solution and emit any needed <<<DUALDEX_ACTION blocks (plus <<<DUALDEX_CONTINUE if additional phases remain).")
                nextPrompt = resultsBuilder.toString()
                onChunk("")
            }

            val actions = parseActionBlocks(finalRaw)
            val continueSignal = parseContinueSignal(finalRaw)
            val cleanText = stripControlBlocksForDisplay(finalRaw).ifBlank {
                if (actions.isNotEmpty()) "Prepared ${actions.size} action(s) below."
                else finalRaw
            }
            val wantsContinue = continueSignal != null ||
                wasTruncated ||
                detectImplicitContinuation(cleanText, actions)
            val continueReason = continueSignal.orEmpty().ifBlank {
                if (wasTruncated) "Response truncated mid-stream — continuing remaining work"
                else if (wantsContinue) "Continuing remaining implementation phases"
                else ""
            }

            Result.success(
                AiAgentTurnResult(
                    text = cleanText,
                    actions = actions,
                    toolTrace = trace,
                    wantsContinue = wantsContinue,
                    continueReason = continueReason
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out", e)
            Result.failure(
                IllegalStateException("Request timed out (${reasoningLevel.label}). Tap Retry or Continue to resume.")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic error", e)
            val rawMsg = e.message?.takeIf { it.isNotBlank() } ?: "AI request failed."
            val enhanced = if ("something unexpected" in rawMsg.lowercase()) {
                "$rawMsg (Network/stream limit hit — tap Retry or switch to Fast mode)"
            } else rawMsg
            Result.failure(IllegalStateException(enhanced, e))
        }
    }

    internal fun detectImplicitContinuation(cleanText: String, actions: List<AiProposedAction>): Boolean {
        if (actions.isEmpty()) return false
        val lower = cleanText.lowercase()
        return CONTINUATION_TEXT_HINTS.any { it in lower }
    }

    private fun describeToolCall(tc: AiToolCall): String = when (tc.tool) {
        "list_dir" -> "Listing ${tc.path.ifBlank { "/" }}"
        "read_file" -> "Reading ${tc.path.substringAfterLast('/')}"
        "search_files" -> "Searching '${tc.query}' in ${tc.path.substringAfterLast('/')}"
        "inspect_apk" -> "Inspecting APK ${tc.path.substringAfterLast('/')}"
        "run_readonly" -> "Running: ${tc.command.take(48)}"
        else -> tc.tool
    }

    private fun unwrapJsonPayload(rawPayload: String): String {
        var s = rawPayload.trim()
        if (s.startsWith("```")) {
            val firstNewline = s.indexOf('\n')
            if (firstNewline != -1) {
                s = s.substring(firstNewline + 1).trim()
            }
            if (s.endsWith("```")) {
                s = s.removeSuffix("```").trim()
            }
        }
        return s
    }

    /**
     * Scans `<<<MARKER ... >>>` blocks safely even when code inside JSON `"content"` contains `>>>`
     * (e.g. Kotlin/Java unsigned shift `>>>` or shell/HTML tokens).
     */
    internal fun extractControlBlocks(raw: String, marker: String): List<IntRange> {
        val ranges = mutableListOf<IntRange>()
        var searchFrom = 0
        while (searchFrom < raw.length) {
            val start = raw.indexOf(marker, searchFrom)
            if (start == -1) break
            var i = start + marker.length
            while (i < raw.length && raw[i].isWhitespace()) i++
            // Optional ```json fence
            if (raw.startsWith("```", i)) {
                val nl = raw.indexOf('\n', i)
                if (nl != -1) i = nl + 1
                while (i < raw.length && raw[i].isWhitespace()) i++
            }
            if (i < raw.length && raw[i] == '{') {
                var depth = 0
                var inString = false
                var escaped = false
                var jsonEnd = -1
                var j = i
                while (j < raw.length) {
                    val ch = raw[j]
                    if (inString) {
                        if (escaped) {
                            escaped = false
                        } else if (ch == '\\') {
                            escaped = true
                        } else if (ch == '"') {
                            inString = false
                        }
                    } else {
                        when (ch) {
                            '"' -> inString = true
                            '{' -> depth++
                            '}' -> {
                                depth--
                                if (depth == 0) {
                                    jsonEnd = j + 1
                                    break
                                }
                            }
                        }
                    }
                    j++
                }
                if (jsonEnd != -1) {
                    val closeIdx = raw.indexOf(">>>", jsonEnd)
                    if (closeIdx != -1) {
                        ranges.add(start until (closeIdx + 3))
                        searchFrom = closeIdx + 3
                        continue
                    }
                }
            }
            // Fallback for simple/invalid blocks without balanced JSON braces
            val closeIdx = raw.indexOf(">>>", start + marker.length)
            if (closeIdx != -1) {
                ranges.add(start until (closeIdx + 3))
                searchFrom = closeIdx + 3
            } else {
                break
            }
        }
        return ranges
    }

    private fun extractBlockInner(raw: String, range: IntRange, marker: String): String {
        val inner = raw.substring(range.first + marker.length, range.last + 1 - 3)
        return unwrapJsonPayload(inner)
    }

    fun parseToolCalls(raw: String): List<AiToolCall> {
        val list = mutableListOf<AiToolCall>()
        val marker = "<<<DUALDEX_TOOL"
        extractControlBlocks(raw, marker).forEach { range ->
            val jsonStr = extractBlockInner(raw, range, marker)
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
        val marker = "<<<DUALDEX_ACTION"
        val baseId = System.currentTimeMillis()
        extractControlBlocks(raw, marker).forEachIndexed { idx, range ->
            val jsonStr = extractBlockInner(raw, range, marker)
            runCatching {
                val obj = JSONObject(jsonStr)
                val type = obj.optString("action").trim()
                if (type.isNotEmpty()) {
                    val minSdkVal = if (obj.has("min_sdk") && !obj.isNull("min_sdk")) obj.optInt("min_sdk") else null
                    val targetSdkVal = if (obj.has("target_sdk") && !obj.isNull("target_sdk")) obj.optInt("target_sdk") else null
                    list.add(
                        AiProposedAction(
                            id = "act_${baseId}_$idx",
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

    fun parseContinueSignal(raw: String): String? {
        val marker = "<<<DUALDEX_CONTINUE"
        val blocks = extractControlBlocks(raw, marker)
        if (blocks.isEmpty()) return null
        val inner = extractBlockInner(raw, blocks.last(), marker)
        if (inner.isBlank()) return "Continuing next phase"
        return runCatching {
            val obj = JSONObject(inner)
            obj.optString("reason").ifBlank { "Continuing next phase" }
        }.getOrElse { inner.take(120) }
    }

    private fun removeRanges(raw: String, ranges: List<IntRange>): String {
        if (ranges.isEmpty()) return raw
        val sb = StringBuilder(raw.length)
        var cursor = 0
        for (r in ranges.sortedBy { it.first }) {
            if (r.first > cursor) {
                sb.append(raw, cursor, r.first)
            }
            cursor = maxOf(cursor, r.last + 1)
        }
        if (cursor < raw.length) {
            sb.append(raw, cursor, raw.length)
        }
        return sb.toString()
    }

    fun stripActionBlocksForDisplay(raw: String): String {
        val ranges = extractControlBlocks(raw, "<<<DUALDEX_ACTION")
        return removeRanges(raw, ranges).trim()
    }

    fun stripControlBlocksForDisplay(raw: String): String {
        val allRanges = buildList {
            addAll(extractControlBlocks(raw, "<<<DUALDEX_ACTION"))
            addAll(extractControlBlocks(raw, "<<<DUALDEX_TOOL"))
            addAll(extractControlBlocks(raw, "<<<DUALDEX_CONTINUE"))
        }
        var cleaned = removeRanges(raw, allRanges)
        // If streaming stopped mid-way inside an unclosed <<<DUALDEX_* block, hide raw incomplete JSON tail from chat display
        val trailingIdx = listOf("<<<DUALDEX_ACTION", "<<<DUALDEX_TOOL", "<<<DUALDEX_CONTINUE")
            .map { cleaned.indexOf(it) }
            .filter { it >= 0 }
            .minOrNull()
        if (trailingIdx != null) {
            cleaned = cleaned.substring(0, trailingIdx)
        }
        return cleaned.trim()
    }
}
