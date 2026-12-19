package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppCheckConfig
import com.example.data.AiChatMessage
import com.example.data.AiProposedAction
import com.example.data.AiReasoningLevel
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@Composable
fun AiAssistantScreen(
    messages: List<AiChatMessage>,
    streamingText: String?,
    statusText: String?,
    isBusy: Boolean,
    reasoningLevel: AiReasoningLevel,
    contextLabel: String?,
    activePath: String,
    onSelectReasoning: (AiReasoningLevel) -> Unit,
    onSendPrompt: (String) -> Unit,
    onApplyAction: (messageId: String, action: AiProposedAction) -> Unit,
    onApplyAllActions: (messageId: String, actions: List<AiProposedAction>) -> Unit,
    onDismissAction: (messageId: String, actionId: String) -> Unit,
    onClearChat: () -> Unit,
    onClearContext: () -> Unit,
    onMessage: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var showAppCheckDialog by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, streamingText, isBusy) {
        val total = messages.size + (if (streamingText != null || isBusy) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    BackHandler(onBack = onClose)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("ai_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Icon(Icons.Filled.AutoAwesome, null, tint = ext.activePaneBorder, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("DualDex AI Agent", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${reasoningLevel.label} thinking · Tool Agent · ${AppCheckConfig.activeMode}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.apkColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { showAppCheckDialog = true },
                modifier = Modifier.testTag("ai_settings_button")
            ) {
                Icon(Icons.Filled.Settings, "AI settings", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = onClearChat) {
                Icon(Icons.Filled.DeleteSweep, "Clear chat", modifier = Modifier.size(20.dp))
            }
        }

        // Reasoning Mode bar (Fast / Smart / Deep)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Mode:",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AiReasoningLevel.entries.forEach { lvl ->
                FilterChip(
                    selected = lvl == reasoningLevel,
                    onClick = { onSelectReasoning(lvl) },
                    label = { Text(lvl.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("ai_mode_${lvl.name.lowercase()}")
                )
            }
        }

        if (!contextLabel.isNullOrBlank()) {
            Surface(
                color = ext.activePaneHeader,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Context: $contextLabel",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ext.activePaneBorder,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClearContext) {
                        Icon(Icons.Filled.Close, "Remove context", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        HorizontalDivider(color = ext.borderSubtle)

        // Quick prompt suggestions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(
                "Inspect this folder & summarize",
                "Build a complete utility script",
                "Adapt APK for Android ${android.os.Build.VERSION.RELEASE}",
                "Analyze crash logs",
                "Review & improve this code"
            ).forEach { chip ->
                FilterChip(
                    selected = false,
                    onClick = {
                        if (!isBusy) onSendPrompt(chip)
                    },
                    label = { Text(chip, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        // Chat stream
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty() && streamingText == null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Autonomous Coding & RE Agent",
                                style = MaterialTheme.typography.titleSmall,
                                color = ext.activePaneBorder
                            )
                            Text(
                                "• Active folder: $activePath\n" +
                                    "• I can browse folders, read files, search code, inspect APKs, and check logs automatically before answering.\n" +
                                    "• Ask me in Arabic or English to build apps, refactor code, debug crashes, or reverse-engineer APKs.\n" +
                                    "• Use Smart / Deep mode for complex multi-file coding and APK tasks.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val pendingActions = msg.actions.filter { !it.applied && !it.dismissed }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        color = when {
                            msg.isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                            msg.isUser -> ext.activePaneBorder.copy(alpha = 0.18f)
                            else -> MaterialTheme.colorScheme.surface
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(if (msg.isUser) 0.88f else 0.96f)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (msg.toolTrace.isNotEmpty()) {
                                Surface(
                                    color = ext.activePaneHeader,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.Build, null, tint = ext.activePaneBorder, modifier = Modifier.size(12.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                "Inspected ${msg.toolTrace.size} step(s)",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp),
                                                color = ext.activePaneBorder
                                            )
                                        }
                                        msg.toolTrace.forEach { step ->
                                            Text(
                                                "• $step",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 9.5.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                color = if (msg.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            if (msg.isError && msg.text.contains("App Check", ignoreCase = true)) {
                                TextButton(onClick = { showAppCheckDialog = true }) {
                                    Text("Open App Check Settings")
                                }
                            }
                            if (pendingActions.size > 1) {
                                Button(
                                    onClick = { onApplyAllActions(msg.id, pendingActions) },
                                    modifier = Modifier.fillMaxWidth().testTag("ai_apply_all_button")
                                ) {
                                    Icon(Icons.Filled.DoneAll, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Apply All (${pendingActions.size} actions)")
                                }
                            }
                            msg.actions.forEach { act ->
                                AiActionCard(
                                    action = act,
                                    onApply = { onApplyAction(msg.id, act) },
                                    onDismiss = { onDismissAction(msg.id, act.id) }
                                )
                            }
                        }
                    }
                }
            }

            if (isBusy || streamingText != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(0.96f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp).padding(top = 2.dp),
                                strokeWidth = 2.dp,
                                color = ext.activePaneBorder
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (!statusText.isNullOrBlank()) {
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = ext.activePaneBorder
                                    )
                                }
                                Text(
                                    text = streamingText?.ifBlank { "Thinking..." } ?: "Thinking...",
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = ext.borderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Ask AI to build, inspect, fix, or run...") },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (!isBusy && input.isNotBlank()) {
                            val prompt = input.trim()
                            input = ""
                            onSendPrompt(prompt)
                        }
                    }
                ),
                modifier = Modifier.weight(1f).testTag("ai_prompt_input")
            )
            Spacer(modifier = Modifier.width(6.dp))
            IconButton(
                enabled = !isBusy && input.isNotBlank(),
                onClick = {
                    val prompt = input.trim()
                    input = ""
                    onSendPrompt(prompt)
                },
                modifier = Modifier.testTag("ai_send_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = ext.activePaneBorder)
            }
        }
    }

    if (showAppCheckDialog) {
        var tokenInput by remember { mutableStateOf(AppCheckConfig.getCustomDebugToken(context).orEmpty()) }
        AlertDialog(
            onDismissRequest = { showAppCheckDialog = false },
            title = { Text("App Check Settings", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Active mode: ${AppCheckConfig.activeMode}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = ext.activePaneBorder
                    )
                    Text(
                        "Real phones automatically use reCAPTCHA Enterprise when no cloud debug token is injected. Only enter a Firebase Console debug token if your device lacks Play Services or rejects reCAPTCHA.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = { Text("Optional Debug Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ai_debug_token_input")
                    )
                    TextButton(
                        onClick = {
                            AppCheckConfig.clearDebugToken(context)
                            tokenInput = ""
                            showAppCheckDialog = false
                            onMessage("Reset to reCAPTCHA Enterprise — restart app to apply")
                        }
                    ) {
                        Text("Use reCAPTCHA (Default)")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        AppCheckConfig.saveCustomDebugToken(context, tokenInput)
                        showAppCheckDialog = false
                        onMessage(
                            if (tokenInput.isBlank()) "Cleared debug token — restart app to apply"
                            else "Saved debug token — close and reopen app to apply"
                        )
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAppCheckDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun AiActionCard(
    action: AiProposedAction,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val ext = LocalDualDexColors.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (action.applied) Icons.Filled.CheckCircle else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = if (action.applied) ext.apkColor else ext.folderColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    "${action.actionType.uppercase()} • ${action.description}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f)
                )
            }
            if (action.path.isNotBlank()) {
                Text(
                    action.path + (if (action.newName.isNotBlank()) " → ${action.newName}" else ""),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = ext.activePaneBorder,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (action.minSdk != null || action.targetSdk != null) {
                Text(
                    buildString {
                        if (action.minSdk != null) append("minSdk → ${action.minSdk}  ")
                        if (action.targetSdk != null) append("targetSdk → ${action.targetSdk}")
                    }.trim(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = JetBrainsMonoFont,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = ext.apkColor
                )
            }
            if (action.command.isNotBlank()) {
                Text(
                    "$ ${action.command}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = ext.codeColor
                )
            }
            if (action.content.isNotBlank()) {
                Text(
                    action.content.take(260) + if (action.content.length > 260) "..." else "",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (action.resultMessage != null) {
                Text(
                    action.resultMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.apkColor
                )
            } else if (!action.applied && !action.dismissed) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onApply, modifier = Modifier.testTag("ai_apply_action")) {
                        Text("Apply")
                    }
                    TextButton(onClick = onDismiss) {
                        Text("Dismiss")
                    }
                }
            } else if (action.dismissed) {
                Text("Dismissed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
