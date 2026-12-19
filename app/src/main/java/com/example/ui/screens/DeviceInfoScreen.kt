package com.example.ui.screens

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FileRepository
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalDualDexColors
import java.io.File
import java.util.Locale

private data class DeviceInfoSection(
    val title: String,
    val rows: List<Pair<String, String>>
)

@Composable
fun DeviceInfoScreen(
    rootReady: Boolean,
    shizukuLabel: String,
    onAskAi: (String) -> Unit,
    onMessage: (String) -> Unit,
    onClose: () -> Unit
) {
    val ext = LocalDualDexColors.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val sections = remember(rootReady, shizukuLabel) {
        collectDeviceInfo(context, rootReady, shizukuLabel)
    }
    val fullReport = remember(sections) {
        buildString {
            sections.forEach { sec ->
                appendLine("=== ${sec.title} ===")
                sec.rows.forEach { (k, v) -> appendLine("$k: $v") }
                appendLine()
            }
        }.trim()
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
            IconButton(onClick = onClose, modifier = Modifier.testTag("device_info_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close")
            }
            Icon(Icons.Filled.PhoneAndroid, null, tint = ext.activePaneBorder, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Device Info", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                Text(
                    "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(fullReport))
                    onMessage("Device info copied")
                },
                modifier = Modifier.testTag("device_info_copy")
            ) {
                Icon(Icons.Filled.ContentCopy, "Copy report", modifier = Modifier.size(19.dp))
            }
        }

        HorizontalDivider(color = ext.borderSubtle)

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Button(
                    onClick = { onAskAi(fullReport) },
                    modifier = Modifier.fillMaxWidth().testTag("device_info_ask_ai")
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ask AI About My Device Compatibility")
                }
            }

            sections.forEach { sec ->
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                sec.title.uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = androidx.compose.ui.unit.TextUnit(1f, androidx.compose.ui.unit.TextUnitType.Sp)
                                ),
                                color = ext.activePaneBorder
                            )
                            HorizontalDivider(color = ext.borderSubtle)
                            sec.rows.forEach { (label, value) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(0.42f)
                                    )
                                    Text(
                                        value,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFont,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(0.58f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun collectDeviceInfo(
    context: Context,
    rootReady: Boolean,
    shizukuLabel: String
): List<DeviceInfoSection> {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    am?.getMemoryInfo(memInfo)

    val internalDir = Environment.getExternalStorageDirectory() ?: File("/storage/emulated/0")
    val stat = runCatching { StatFs(internalDir.absolutePath) }.getOrNull()
    val totalStorage = stat?.totalBytes ?: internalDir.totalSpace
    val freeStorage = stat?.availableBytes ?: internalDir.freeSpace

    val dm = context.resources.displayMetrics
    val batteryIntent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val batLevel = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val batScale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val batPct = if (batLevel >= 0 && batScale > 0) "${(batLevel * 100) / batScale}%" else "Unknown"
    val batTempC = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.let {
        String.format(Locale.US, "%.1f °C", it / 10f)
    } ?: "Unknown"
    val batStatus = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
        BatteryManager.BATTERY_STATUS_FULL -> "Full"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
        else -> "Unknown"
    }

    val uptimeMin = SystemClock.elapsedRealtime() / 60_000L
    val uptimeStr = "${uptimeMin / 60}h ${uptimeMin % 60}m"
    val kernel = runCatching { File("/proc/version").readText().trim().take(120) }
        .getOrElse { System.getProperty("os.version").orEmpty().ifBlank { "Unknown" } }

    val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}".trim().ifBlank { Build.HARDWARE }
    } else {
        Build.HARDWARE
    }

    val securityPatch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        Build.VERSION.SECURITY_PATCH
    } else "N/A"

    return listOf(
        DeviceInfoSection(
            "Device & Android",
            listOf(
                "Manufacturer" to Build.MANUFACTURER,
                "Model" to Build.MODEL,
                "Brand / Device" to "${Build.BRAND} / ${Build.DEVICE}",
                "Android Version" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "Security Patch" to securityPatch,
                "Build ID" to Build.DISPLAY,
                "Fingerprint" to Build.FINGERPRINT.take(64)
            )
        ),
        DeviceInfoSection(
            "CPU & Hardware",
            listOf(
                "SoC / Hardware" to soc,
                "Board" to Build.BOARD,
                "Supported ABIs" to Build.SUPPORTED_ABIS.joinToString(", "),
                "CPU Cores" to Runtime.getRuntime().availableProcessors().toString(),
                "64-bit Support" to if (Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) "Yes (${Build.SUPPORTED_64_BIT_ABIS.joinToString()})" else "32-bit only",
                "Kernel" to kernel,
                "Uptime" to uptimeStr
            )
        ),
        DeviceInfoSection(
            "Memory & Storage",
            listOf(
                "RAM Total" to FileRepository.formatSize(memInfo.totalMem),
                "RAM Available" to FileRepository.formatSize(memInfo.availMem),
                "Low Memory" to if (memInfo.lowMemory) "Yes" else "No",
                "Internal Path" to internalDir.absolutePath,
                "Storage Total" to FileRepository.formatSize(totalStorage),
                "Storage Free" to FileRepository.formatSize(freeStorage)
            )
        ),
        DeviceInfoSection(
            "Display & Battery",
            listOf(
                "Resolution" to "${dm.widthPixels} × ${dm.heightPixels} px",
                "Density" to "${dm.densityDpi} dpi (${String.format(Locale.US, "%.2f", dm.density)}x)",
                "Battery Level" to "$batPct ($batStatus)",
                "Battery Temp" to batTempC
            )
        ),
        DeviceInfoSection(
            "Privileges & Access",
            listOf(
                "Root (su)" to if (rootReady) "Available & Enabled" else "Not active",
                "Shizuku" to shizukuLabel,
                "App Version" to "${context.packageName}"
            )
        )
    )
}
