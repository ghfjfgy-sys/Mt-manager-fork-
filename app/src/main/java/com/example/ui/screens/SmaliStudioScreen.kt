package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SmaliNodeKind
import com.example.data.SmaliToolkit
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors

@Composable
fun SmaliStudioScreen(
    title: String,
    initialSmali: String,
    onSaveOutput: (String, String) -> Unit,
    onAskAi: (String) -> Unit = {},
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val clipboard = LocalClipboardManager.current
    var tab by remember { mutableIntStateOf(0) }
    var smaliInput by remember(initialSmali) {
        mutableStateOf(initialSmali.ifBlank { SmaliToolkit.SAMPLE_SMALI })
    }
    var javaInput by remember {
        mutableStateOf(
            """
            package com.example;

            public class Demo {
                public static int checkCode(String code) {
                    int a = 10;
                    int b = 5;
                    int sum = a + b;
                    if (sum > 0)
                        return 1;
                    return 0;
                }
            }
            """.trimIndent()
        )
    }

    val javaOutput = remember(smaliInput) { SmaliToolkit.smaliToJava(smaliInput) }
    val smaliOutput = remember(javaInput) { SmaliToolkit.javaToSmali(javaInput) }
    val flowChart = remember(smaliInput) { SmaliToolkit.buildFlowChart(smaliInput) }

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
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Smali Studio", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = {
                val payload = if (tab == 1) "Java code:\n$javaInput" else "Smali code ($title):\n$smaliInput"
                onAskAi(payload.take(10_000))
            }) {
                Icon(Icons.Filled.AutoAwesome, "Ask AI", tint = ext.activePaneBorder)
            }
            IconButton(onClick = {
                val out = if (tab == 1) smaliOutput else javaOutput
                clipboard.setText(AnnotatedString(out))
                onMessage("Copied output to clipboard")
            }) {
                Icon(Icons.Filled.ContentCopy, "Copy output")
            }
            IconButton(onClick = {
                if (tab == 1) onSaveOutput(smaliOutput, "converted.smali")
                else onSaveOutput(javaOutput, "Converted.java")
            }) {
                Icon(Icons.Filled.Save, "Save output", tint = ext.apkColor)
            }
        }

        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Smali → Java") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Java → Smali") })
            Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Flow Chart") })
        }
        HorizontalDivider(color = ext.borderSubtle)

        when (tab) {
            0 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = smaliInput,
                        onValueChange = { smaliInput = it },
                        label = { Text("Smali Input") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth().weight(0.48f)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().weight(0.52f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Converted Java", style = MaterialTheme.typography.labelSmall, color = ext.apkColor)
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = javaOutput,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFont,
                                        fontSize = 11.5.sp,
                                        lineHeight = 17.sp
                                    ),
                                    color = ext.codeColor
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = javaInput,
                        onValueChange = { javaInput = it },
                        label = { Text("Java Input") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFont, fontSize = 11.sp),
                        modifier = Modifier.fillMaxWidth().weight(0.48f)
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().weight(0.52f)
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("Generated Smali", style = MaterialTheme.typography.labelSmall, color = ext.folderColor)
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = smaliOutput,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = JetBrainsMonoFont,
                                        fontSize = 11.5.sp,
                                        lineHeight = 17.sp
                                    ),
                                    color = ext.syntaxKeyword
                                )
                            }
                        }
                    }
                }
            }
            2 -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(12.dp)
                ) {
                    Text(
                        "CFG: ${flowChart.methodName}  (${flowChart.nodes.size} basic blocks)",
                        style = MaterialTheme.typography.titleSmall,
                        color = ext.activePaneBorder,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        items(flowChart.nodes) { node ->
                            val accent = when (node.kind) {
                                SmaliNodeKind.ENTRY -> ext.activePaneBorder
                                SmaliNodeKind.BRANCH -> ext.folderColor
                                SmaliNodeKind.RETURN -> ext.apkColor
                                SmaliNodeKind.THROW -> MaterialTheme.colorScheme.error
                                SmaliNodeKind.CALL -> ext.codeColor
                                SmaliNodeKind.BLOCK -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.4.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "B${node.id} • ${node.title}",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = JetBrainsMonoFont,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = accent
                                        )
                                        Surface(
                                            color = accent.copy(alpha = 0.16f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = node.kind.name,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                                                color = accent,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    node.instructions.forEach { ins ->
                                        Text(
                                            text = ins,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = JetBrainsMonoFont,
                                                fontSize = 10.5.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    if (node.targets.isNotEmpty()) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            node.targets.forEach { (tgtId, edgeLbl) ->
                                                Surface(
                                                    color = accent.copy(alpha = 0.12f),
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = "$edgeLbl → B$tgtId",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontFamily = JetBrainsMonoFont,
                                                            fontSize = 9.5.sp
                                                        ),
                                                        color = accent,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (node.id < flowChart.nodes.lastIndex) {
                                Canvas(modifier = Modifier.size(width = 32.dp, height = 24.dp)) {
                                    val cx = size.width / 2f
                                    drawLine(accent, Offset(cx, 0f), Offset(cx, size.height - 6f), strokeWidth = 3f)
                                    val arrow = Path().apply {
                                        moveTo(cx - 6f, size.height - 9f)
                                        lineTo(cx, size.height - 1f)
                                        lineTo(cx + 6f, size.height - 9f)
                                    }
                                    drawPath(arrow, color = accent, style = Stroke(width = 2.6f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
