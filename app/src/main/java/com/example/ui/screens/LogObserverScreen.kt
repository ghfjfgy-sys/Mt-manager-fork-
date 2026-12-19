package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ShellBackend
import com.example.data.TermuxHelper
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import kotlinx.coroutines.launch

private val CRASH_MARKERS = listOf(
    "FATAL EXCEPTION",
    "AndroidRuntime",
    "UnsatisfiedLinkError",
    "VerifyError",
    "NoSuchMethodError",
    "ClassNotFoundException",
    "SecurityException",
    "SIGSEGV",
    "crash",
    "ANR in"
)

@Composable
fun LogObserverScreen(
    shizukuReady: Boolean,
    rootReady: Boolean,
    onSendToAi: (logText: String, packageFilter: String) -> Unit,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var backend by remember {
        mutableStateOf(
            when {
                rootReady -> ShellBackend.ROOT_SU
                shizukuReady -> ShellBackend.SHIZUKU
                else -> ShellBackend.LOCAL_SH
            }
        )
    }
    var levelFilter by remember { mutableStateOf("ALL") } // ALL, E, W, I, D
    var queryFilter by remember { mutableStateOf("") }
    var crashesOnly by remember { mutableStateOf(false) }
    var rawLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var errorNote by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    fun loadLogs() {
        if (isLoading) return
        isLoading = true
        errorNote = null
        scope.launch {
            val out = TermuxHelper.runCommand(
                command = "logcat -d -t 300 -v time",
                workingDir = "/",
                backend = backend,
                timeoutSec = 15L
            )
            if (out.stdout.isNotBlank()) {
                rawLines = out.stdout.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.toList()
            } else {
                rawLines = emptyList()
            }
            if (!out.isSuccess && out.stderr.isNotBlank()) {
                errorNote = out.stderr.take(200)
            }
            isLoading = false
        }
    }

    LaunchedEffect(backend) { loadLogs() }

    val filteredLines = remember(rawLines, levelFilter, queryFilter, crashesOnly) {
        val q = queryFilter.trim().lowercase()
        rawLines.filter { line ->
            val levelOk = when (levelFilter) {
                "E" -> line.contains(" E/") || line.contains(" F/") || line.contains("FATAL")
                "W" -> line.contains(" W/")
                "I" -> line.contains(" I/")
                "D" -> line.contains(" D/")
                else -> true
            }
            val queryOk = q.isEmpty() || line.lowercase().contains(q)
            val crashOk = !crashesOnly || CRASH_MARKERS.any { line.contains(it, ignoreCase = true) }
            levelOk && queryOk && crashOk
        }
    }
    val crashCount = remember(rawLines) {
        rawLines.count { line -> CRASH_MARKERS.any { line.contains(it, ignoreCase = true) } }
    }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("log_observer_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Icon(Icons.Filled.BugReport, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Log Observer (Logcat)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${filteredLines.size} lines • $crashCount crash hits • via ${backend.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (crashCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { loadLogs() }, modifier = Modifier.testTag("log_observer_refresh")) {
                Icon(Icons.Filled.Refresh, "Refresh logs", modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = {
                    val txt = filteredLines.joinToString("\n")
                    clipboard.setText(AnnotatedString(txt))
                    onMessage("Copied ${filteredLines.size} log line(s)")
                }
            ) {
                Icon(Icons.Filled.ContentCopy, "Copy logs", modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = { rawLines = emptyList() }) {
                Icon(Icons.Filled.DeleteSweep, "Clear view", modifier = Modifier.size(19.dp))
            }
        }

        HorizontalDivider(color = ext.borderSubtle)

        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!rootReady && !shizukuReady) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Note: Without Shizuku or Root, Android restricts logcat to this app's own logs. Connect Shizuku/Root to inspect crashes from other modified APKs.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            // Backend & Level filters
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShellBackend.entries.forEach { b ->
                    FilterChip(
                        selected = backend == b,
                        onClick = { backend = b },
                        label = { Text(b.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                FilterChip(
                    selected = crashesOnly,
                    onClick = { crashesOnly = !crashesOnly },
                    label = { Text("Crashes ($crashCount)", style = MaterialTheme.typography.labelSmall) }
                )
                listOf("ALL", "E", "W", "I", "D").forEach { lvl ->
                    FilterChip(
                        selected = levelFilter == lvl,
                        onClick = { levelFilter = lvl },
                        label = { Text(lvl, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = queryFilter,
                    onValueChange = { queryFilter = it },
                    placeholder = { Text("Filter package / tag / error...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("log_filter_input")
                )
                Button(
                    onClick = {
                        val payload = filteredLines.takeLast(160).joinToString("\n")
                        if (payload.isBlank()) {
                            onMessage("No log lines to send — tap Refresh first")
                        } else {
                            onSendToAi(payload, queryFilter.trim())
                        }
                    },
                    modifier = Modifier.testTag("log_send_to_ai")
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Fix w/ AI")
                }
            }
        }

        if (errorNote != null) {
            Text(
                text = "Logcat stderr: $errorNote",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }

        HorizontalDivider(color = ext.borderSubtle)

        if (isLoading) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Reading logcat buffer...", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (filteredLines.isEmpty()) {
                    item {
                        Text(
                            "No matching log entries.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                items(filteredLines) { line ->
                    val isCrash = CRASH_MARKERS.any { line.contains(it, ignoreCase = true) }
                    val color = when {
                        isCrash || line.contains(" E/") || line.contains(" F/") -> MaterialTheme.colorScheme.error
                        line.contains(" W/") -> ext.folderColor
                        line.contains(" I/") -> ext.apkColor
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        color = if (isCrash) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFont,
                                fontSize = 10.sp,
                                lineHeight = 14.sp
                            ),
                            color = color,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}
