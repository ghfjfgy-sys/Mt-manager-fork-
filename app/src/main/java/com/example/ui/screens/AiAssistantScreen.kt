package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.AppCheckConfig
import com.example.data.AiChatMessage
import com.example.data.AiChatSession
import com.example.data.AiProposedAction
import com.example.data.AiReasoningLevel
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantScreen(
    sessions: List<AiChatSession> = emptyList(),
    activeSessionId: String = "",
    activeSessionTitle: String = "DualDex AI",
    messages: List<AiChatMessage>,
    streamingText: String?,
    statusText: String?,
    isBusy: Boolean,
    reasoningLevel: AiReasoningLevel,
    autoContinue: Boolean = true,
    autoApplyAndContinue: Boolean = false,
    continueRound: Int = 0,
    contextLabel: String?,
    activePath: String,
    onSelectReasoning: (AiReasoningLevel) -> Unit,
    onToggleAutoContinue: (Boolean) -> Unit = {},
    onToggleAutoApplyAndContinue: (Boolean) -> Unit = {},
    onAutoApplyAndRunMessage: (messageId: String, actions: List<AiProposedAction>) -> Unit = { _, _ -> },
    onNewChat: () -> Unit = {},
    onSelectSession: (String) -> Unit = {},
    onDeleteSession: (String) -> Unit = {},
    onDeleteAllSessions: () -> Unit = {},
    onSendPrompt: (String) -> Unit,
    onStopAi: () -> Unit = {},
    onRetryLast: () -> Unit = {},
    onContinueTask: (String?) -> Unit = {},
    onApplyAction: (messageId: String, action: AiProposedAction) -> Unit,
    onApplyAllActions: (messageId: String, actions: List<AiProposedAction>, forceContinue: Boolean) -> Unit,
    onDismissAction: (messageId: String, actionId: String) -> Unit,
    onClearChat: () -> Unit,
    onClearContext: () -> Unit,
    onMessage: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var input by remember { mutableStateOf("") }
    var showAppCheckDialog by remember { mutableStateOf(false) }
    var showSessionsSheet by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, streamingText, isBusy) {
        val total = messages.size + (if (streamingText != null || isBusy) 1 else 0)
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    BackHandler {
        if (showSessionsSheet) {
            showSessionsSheet = false
        } else {
            onClose()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        // ChatGPT-style Top Bar: Back | History | Active Chat Title | New Chat | Trash | Settings
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("ai_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            IconButton(
                onClick = { showSessionsSheet = true },
                modifier = Modifier.testTag("ai_history_button")
            ) {
                Icon(Icons.Filled.History, "Chat history", tint = ext.activePaneBorder, modifier = Modifier.size(21.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeSessionTitle.ifBlank { "New Chat" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(reasoningLevel.label)
                        append(" · ")
                        append(if (autoApplyAndContinue) "Auto-Apply" else "Review")
                        if (sessions.size > 1) append(" · ${sessions.size} chats")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (autoApplyAndContinue) ext.apkColor else ext.activePaneBorder,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onNewChat,
                modifier = Modifier.testTag("ai_new_chat_button")
            ) {
                Icon(Icons.Filled.AddComment, "New chat", tint = ext.activePaneBorder, modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = onClearChat,
                modifier = Modifier.testTag("ai_delete_chat_button")
            ) {
                Icon(Icons.Filled.DeleteOutline, "Delete current chat", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(21.dp))
            }
            IconButton(
                onClick = { showAppCheckDialog = true },
                modifier = Modifier.testTag("ai_settings_button")
            ) {
                Icon(Icons.Filled.Settings, "AI settings", modifier = Modifier.size(20.dp))
            }
        }

        // Mode & Autonomy Controls (Fast / Smart / Deep + Auto-Apply & Continue)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AiReasoningLevel.entries.forEach { lvl ->
                FilterChip(
                    selected = lvl == reasoningLevel,
                    onClick = { onSelectReasoning(lvl) },
                    label = { Text(lvl.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("ai_mode_${lvl.name.lowercase()}")
                )
            }
            FilterChip(
                selected = autoApplyAndContinue,
                onClick = { onToggleAutoApplyAndContinue(!autoApplyAndContinue) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                },
                label = { Text("Auto-Apply & Continue", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = ext.apkColor.copy(alpha = 0.22f),
                    selectedLabelColor = ext.apkColor,
                    selectedLeadingIconColor = ext.apkColor
                ),
                modifier = Modifier.testTag("ai_auto_apply_chip")
            )
            FilterChip(
                selected = autoContinue,
                onClick = { onToggleAutoContinue(!autoContinue) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.FastForward,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                },
                label = { Text("Auto-Finish", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.testTag("ai_auto_continue_chip")
            )
            if (continueRound > 0) {
                Text(
                    "Phase ${continueRound + 1}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = ext.activePaneBorder
                )
            }
        }

        if (!contextLabel.isNullOrBlank()) {
            Surface(
                color = ext.activePaneHeader,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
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

        // Chat Stream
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp, bottom = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(ext.activePaneBorder.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = ext.activePaneBorder,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            "DualDex Autonomous AI",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            "Workspace: $activePath",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                            color = ext.activePaneBorder,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, ext.borderSubtle),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "• Builds multi-file apps, games & scripts end-to-end inside your active folder.\n" +
                                        "• Inspects files, APKs, DEX & crash logs automatically before coding.\n" +
                                        "• Turn on Auto-Apply & Continue so I write files and finish every phase automatically.\n" +
                                        "• Switch or manage saved conversations anytime from the History icon above.",
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Inspect this folder & summarize",
                                "Build a complete 2D game here",
                                "Adapt APK for Android ${android.os.Build.VERSION.RELEASE}",
                                "Analyze crash logs",
                                "Review & fix this project"
                            ).forEach { chip ->
                                FilterChip(
                                    selected = false,
                                    onClick = { if (!isBusy) onSendPrompt(chip) },
                                    label = { Text(chip, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }
            }

            items(messages, key = { it.id }) { msg ->
                val pendingActions = msg.actions.filter { !it.applied && !it.dismissed }
                val isLatestMsg = messages.lastOrNull()?.id == msg.id
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        color = when {
                            msg.isError -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                            msg.isUser -> ext.activePaneBorder.copy(alpha = 0.2f)
                            else -> MaterialTheme.colorScheme.surface
                        },
                        shape = if (msg.isUser) {
                            RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp)
                        } else {
                            RoundedCornerShape(14.dp)
                        },
                        border = if (!msg.isUser && !msg.isError) BorderStroke(0.8.dp, ext.borderSubtle) else null,
                        modifier = Modifier.fillMaxWidth(if (msg.isUser) 0.85f else 0.98f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!msg.isUser && !msg.isError) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Filled.AutoAwesome,
                                        contentDescription = null,
                                        tint = ext.activePaneBorder,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "DualDex AI",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = ext.activePaneBorder,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(msg.text))
                                            onMessage("Copied response")
                                        }
                                    ) {
                                        Icon(
                                            Icons.Filled.ContentCopy,
                                            contentDescription = "Copy response",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            if (msg.toolTrace.isNotEmpty()) {
                                Surface(
                                    color = ext.activePaneHeader,
                                    shape = RoundedCornerShape(8.dp),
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
                            SelectionContainer {
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                                    color = if (msg.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            if (msg.isError) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!isBusy) {
                                        OutlinedButton(
                                            onClick = onRetryLast,
                                            modifier = Modifier.testTag("ai_retry_button")
                                        ) {
                                            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Retry")
                                        }
                                    }
                                    if (msg.text.contains("App Check", ignoreCase = true)) {
                                        TextButton(onClick = { showAppCheckDialog = true }) {
                                            Text("App Check Settings")
                                        }
                                    }
                                }
                            }
                            if (msg.wantsContinue && !msg.isError && pendingActions.isNotEmpty()) {
                                Surface(
                                    color = ext.activePaneHeader,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Next phase queued: ${msg.continueReason.ifBlank { "Continues after Apply" }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ext.activePaneBorder,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            if (pendingActions.isNotEmpty()) {
                                Button(
                                    onClick = { onAutoApplyAndRunMessage(msg.id, pendingActions) },
                                    modifier = Modifier.fillMaxWidth().testTag("ai_auto_apply_continue_button")
                                ) {
                                    Icon(Icons.Filled.Bolt, null, modifier = Modifier.size(17.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Auto-Apply & Continue (${pendingActions.size})")
                                }
                                if (pendingActions.size > 1) {
                                    OutlinedButton(
                                        onClick = { onApplyAllActions(msg.id, pendingActions, false) },
                                        modifier = Modifier.fillMaxWidth().testTag("ai_apply_all_button")
                                    ) {
                                        Icon(Icons.Filled.DoneAll, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Apply All (${pendingActions.size} actions)")
                                    }
                                }
                            }
                            msg.actions.forEach { act ->
                                AiActionCard(
                                    action = act,
                                    onApply = { onApplyAction(msg.id, act) },
                                    onDismiss = { onDismissAction(msg.id, act.id) }
                                )
                            }
                            if (isLatestMsg && !msg.isUser && !msg.isError && !isBusy && pendingActions.isEmpty()) {
                                if (msg.wantsContinue || msg.actions.isNotEmpty()) {
                                    TextButton(
                                        onClick = { onContinueTask(msg.continueReason.ifBlank { null }) },
                                        modifier = Modifier.testTag("ai_continue_task_button")
                                    ) {
                                        Icon(Icons.Filled.FastForward, null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            if (msg.wantsContinue) "Continue Next Phase"
                                            else "Continue / Expand Work"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isBusy || streamingText != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(0.8.dp, ext.activePaneBorder.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(0.98f)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = ext.activePaneBorder
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = statusText?.ifBlank { "Thinking..." } ?: "Thinking...",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFont,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = ext.activePaneBorder,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = onStopAi,
                                    modifier = Modifier.testTag("ai_stop_inline_button")
                                ) {
                                    Icon(Icons.Filled.Stop, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Stop", color = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (!streamingText.isNullOrBlank()) {
                                Text(
                                    text = streamingText,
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

        // ChatGPT-style Bottom Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Message DualDex AI...") },
                maxLines = 5,
                shape = RoundedCornerShape(24.dp),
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
            Spacer(modifier = Modifier.width(8.dp))
            if (isBusy) {
                FilledIconButton(
                    onClick = onStopAi,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("ai_stop_button")
                ) {
                    Icon(Icons.Filled.Stop, "Stop AI")
                }
            } else {
                FilledIconButton(
                    enabled = input.isNotBlank(),
                    onClick = {
                        val prompt = input.trim()
                        input = ""
                        onSendPrompt(prompt)
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = ext.activePaneBorder,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.testTag("ai_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send")
                }
            }
        }
    }

    // ChatGPT-style Saved Conversations Sheet (Switch, New Chat, Trash individual / Clear All)
    if (showSessionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSessionsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Conversations (${sessions.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = {
                            onNewChat()
                            showSessionsSheet = false
                        },
                        modifier = Modifier.testTag("ai_sheet_new_chat")
                    ) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New Chat")
                    }
                    if (sessions.isNotEmpty()) {
                        IconButton(
                            onClick = { confirmDeleteAll = true },
                            modifier = Modifier.testTag("ai_sheet_delete_all")
                        ) {
                            Icon(
                                Icons.Filled.DeleteSweep,
                                contentDescription = "Delete all chats",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                HorizontalDivider(color = ext.borderSubtle)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(sessions, key = { _, s -> s.id }) { idx, session ->
                        val isCurrent = session.id == activeSessionId
                        val preview = session.messages.lastOrNull()?.text
                            ?.replace('\n', ' ')
                            ?.trim()
                            ?.take(70)
                            ?: "Empty conversation"
                        Surface(
                            onClick = {
                                onSelectSession(session.id)
                                showSessionsSheet = false
                            },
                            color = if (isCurrent) ext.activePaneHeader else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(12.dp),
                            border = if (isCurrent) BorderStroke(1.2.dp, ext.activePaneBorder) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_session_item_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = session.title.ifBlank { "New Chat" },
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (isCurrent) ext.activePaneBorder else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isCurrent) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                "Active",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = ext.apkColor
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${session.messages.size} msgs · $preview",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteSession(session.id) },
                                    modifier = Modifier.testTag("ai_delete_session_$idx")
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete conversation",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Delete all conversations?") },
            text = { Text("This permanently deletes all saved AI chat history from this device.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteAll = false
                        showSessionsSheet = false
                        onDeleteAllSessions()
                    }
                ) {
                    Text("Delete All")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) {
                    Text("Cancel")
                }
            }
        )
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
        shape = RoundedCornerShape(10.dp),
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
