package com.example.data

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
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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
    val isError: Boolean = false
)

/**
 * Firebase AI Logic (Gemini) helper for DualDex.
 * - Requires NO GEMINI_API_KEY (protected by Firebase App Check).
 * - Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic transient failover
 *   to gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 * - Acts as an Android Reverse Engineering expert that knows the strip -> patch -> repack -> re-sign
 *   workflow, Android API level migrations (e.g. Android 13 / SDK 33), and logcat crash analysis.
 */
object AiAssistant {

    private val systemInstructionText = """
        You are DualDex AI, an expert Android Reverse Engineering & APK Compatibility engineer built inside an MT Manager-style dual-pane file manager.
        You specialize in:
        - Android APK structure (binary AXML `AndroidManifest.xml`, `resources.arsc`, multi-DEX `classes*.dex`, Smali bytecode, native `.so` ABIs `arm64-v8a` / `armeabi-v7a`).
        - Upgrading/adapting APKs across Android versions (e.g. Android 13 / API 33, Android 14 / API 34, Android 15 / API 35): `minSdkVersion`, `targetSdkVersion`, `android:exported`, `POST_NOTIFICATIONS`, foreground service types, `RECEIVER_EXPORTED`/`RECEIVER_NOTEXPORTED`, `FileProvider`, scoped storage, 64-bit native lib requirements, deprecated APIs.
        - Mandatory APK modification rule: ALWAYS strip old `META-INF/*` signatures BEFORE/WHEN modifying an APK, repack with proper alignment, and RE-SIGN before installing! Also honestly remind users that Android 11+ requires APK Signature Scheme v2/v3 (e.g. `apksigner`) for targetSdk 30+ APKs, whereas DualDex's built-in keystore signer produces JAR v1 (SHA-256).
        - Diagnosing real `logcat` crashes (`FATAL EXCEPTION`, `VerifyError`, `UnsatisfiedLinkError`, `NoSuchMethodError`, `ClassNotFoundException`, `SecurityException`) and pinpointing the exact package, class, method, or manifest attribute to fix.

        Respond concisely in the same language the user writes (Arabic or English).

        When the user explicitly asks to modify files, run commands, patch an APK's SDK version, strip signatures, re-sign an APK, or inspect crash logs, emit structured proposal blocks (one JSON object per block):
        <<<DUALDEX_ACTION
        {"action":"patch_apk_sdk","path":"/full/path/app.apk","target_sdk":33,"description":"Patch targetSdkVersion to Android 13 (API 33), strip old signatures, repack"}
        >>>

        Supported actions:
        - "patch_apk_sdk": requires "path", optional "min_sdk" (int), optional "target_sdk" (int), "description". Automatically strips old META-INF signatures and repacks into a new unsigned APK (and prompts signing!).
        - "strip_apk_signature": requires "path", "description". Removes META-INF signatures and repacks.
        - "sign_apk": requires "path", "description". Opens DualDex's custom keystore signer for that APK.
        - "read_logcat": requires "description", optional "command" (filter keyword or package name). Reads live logcat into chat.
        - "create_file": requires "path", "content", "description"
        - "edit_file": requires "path", "content", "description"
        - "create_folder": requires "path", "description"
        - "rename_file": requires "path", "new_name", "description"
        - "delete_file": requires "path", "description"
        - "run_command": requires "command", "description"

        Never claim an APK is automatically guaranteed to run on Android 13/14 just by changing `targetSdkVersion`—be honest about required bytecode/Smali/native lib/v2-signing checks alongside proposing real executable steps.
    """.trimIndent()

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content { text(systemInstructionText) }
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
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

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamReply(
        history: List<AiChatMessage>,
        userPrompt: String,
        onChunk: (accumulated: String) -> Unit
    ): Result<Pair<String, List<AiProposedAction>>> {
        return try {
            val sdkHistory: List<Content> = history
                .filter { !it.isError && it.text.isNotBlank() }
                .takeLast(10)
                .map { msg ->
                    content(if (msg.isUser) "user" else "model") { text(msg.text) }
                }

            val fullText = runWithFallback { model ->
                val chat = model.startChat(history = sdkHistory)
                val sb = StringBuilder()
                chat.sendMessageStream(userPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        sb.append(delta)
                        onChunk(stripActionBlocksForDisplay(sb.toString()))
                    }
                }
                sb.toString()
            }

            if (fullText.isBlank()) {
                Result.failure(IllegalStateException("Gemini returned an empty response."))
            } else {
                val actions = parseActionBlocks(fullText)
                val cleanText = stripActionBlocksForDisplay(fullText).ifBlank {
                    if (actions.isNotEmpty()) "Proposed ${actions.size} action(s) below. Review before tapping Apply."
                    else fullText
                }
                Result.success(cleanText to actions)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out", e)
            Result.failure(IllegalStateException("Request timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI Logic error", e)
            Result.failure(e)
        }
    }

    private val ACTION_BLOCK_REGEX = Regex("<<<DUALDEX_ACTION\\s*([\\s\\S]*?)\\s*>>>")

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

    fun stripActionBlocksForDisplay(raw: String): String {
        return ACTION_BLOCK_REGEX.replace(raw, "").trim()
    }
}
