package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

private data class ChatLine(val role: String, val text: String)
private val aiHttpClient = OkHttpClient()

@Composable
fun AssistantScreen() {
    var prompt by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val lines = remember { mutableStateListOf(ChatLine("assistant", "أهلاً! أنا مساعد SciWrite Lab الذكي. اسألني عن أي موضوع، وسأحاول مساعدتك بوضوح ودقة.")) }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("المساعد الذكي", color = Color(0xFF142D3B), fontSize = 21.sp, style = MaterialTheme.typography.titleLarge)
            Text("مساعد عام يعمل عبر Cloudflare Workers AI", color = Color(0xFF71818A), fontSize = 11.sp)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            lines.forEach { line ->
                Surface(
                    modifier = Modifier.fillMaxWidth(if (line.role == "user") .88f else 1f),
                    color = if (line.role == "user") Color(0xFFE5F5F1) else Color.White,
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 1.dp
                ) {
                    Text(line.text, Modifier.padding(14.dp), color = Color(0xFF142D3B), fontSize = 13.sp, lineHeight = 20.sp)
                }
            }
            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("يفكر الآن…", color = Color(0xFF71818A), fontSize = 11.sp)
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it; error = null },
                modifier = Modifier.weight(1f),
                placeholder = { Text("اكتب سؤالك هنا…", fontSize = 12.sp) },
                shape = RoundedCornerShape(15.dp),
                maxLines = 4
            )
            FilledIconButton(
                onClick = {
                    val question = prompt.trim()
                    if (question.isNotEmpty() && !loading) {
                        lines.add(ChatLine("user", question))
                        prompt = ""
                        loading = true
                        error = null
                        scope.launch {
                            try {
                                val answer = withContext(Dispatchers.IO) { askSciWriteAI(question) }
                                lines.add(ChatLine("assistant", answer))
                            } catch (e: Exception) {
                                error = "تعذر الاتصال بالمساعد حالياً. تحقق من الإنترنت وحاول مجدداً."
                            } finally {
                                loading = false
                            }
                        }
                    }
                },
                enabled = prompt.isNotBlank() && !loading,
                modifier = Modifier.size(52.dp)
            ) { Icon(Icons.Default.Send, contentDescription = "إرسال") }
        }
        Text("قد يخطئ المساعد؛ تحقق من المعلومات المهمة والمراجع بنفسك.", color = Color(0xFF71818A), fontSize = 10.sp)
    }
}

private fun askSciWriteAI(message: String): String {
    val json = JSONObject().put("message", message).put("history", JSONArray()).toString()
    val request = Request.Builder()
        .url("https://sciwrite-lab-ai.nasmeimad.workers.dev/api/chat")
        .post(json.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()
    aiHttpClient.newCall(request).execute().use { response ->
        val raw = response.body?.string().orEmpty()
        val payload = JSONObject(raw.ifBlank { "{}" })
        if (!response.isSuccessful) throw IllegalStateException(payload.optString("error", "AI request failed"))
        return payload.optString("reply").ifBlank { "لم يصل رد من المساعد." }
    }
}
