package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalDualDexColors

enum class SecretCodeCategory(val label: String, val icon: ImageVector) {
    ALL("All", Icons.Rounded.Dialpad),
    SAMSUNG("Samsung", Icons.Rounded.PhoneAndroid),
    TESTING("Testing", Icons.Rounded.Build),
    HARDWARE("Hardware", Icons.Rounded.Memory),
    NETWORK("Network", Icons.Rounded.CellTower),
    BATTERY("Battery", Icons.Rounded.BatteryChargingFull),
    INFO("Info & IMEI", Icons.Rounded.Info),
    RESET("Reset ⚠", Icons.Rounded.WarningAmber),
}

data class SecretDialCode(
    val code: String,
    val title: String,
    val description: String,
    val brand: String,
    val categories: Set<SecretCodeCategory>,
    val isDangerous: Boolean = false,
)

private val SECRET_DIAL_CODES: List<SecretDialCode> = listOf(
    SecretDialCode(
        code = "*#0*#",
        title = "Samsung Hardware Test Menu",
        description = "Test LCD RGB colors, touch grid, speakers, vibration, sensors, and cameras.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.TESTING, SecretCodeCategory.HARDWARE),
    ),
    SecretDialCode(
        code = "*#06#",
        title = "IMEI & Serial Number",
        description = "Instantly displays IMEI, IMEI2, MEID, and device serial number.",
        brand = "Universal",
        categories = setOf(SecretCodeCategory.INFO, SecretCodeCategory.SAMSUNG),
    ),
    SecretDialCode(
        code = "*#0228#",
        title = "Battery Status & Calibration",
        description = "Shows battery voltage, level, temperature, ADC, and Quick Start reset.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.BATTERY, SecretCodeCategory.HARDWARE),
    ),
    SecretDialCode(
        code = "*#9900#",
        title = "SysDump & Log Utilities",
        description = "Access dumpstate/logcat, delete dumpstate logs to free storage, and battery stats.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.TESTING, SecretCodeCategory.BATTERY),
    ),
    SecretDialCode(
        code = "*#1234#",
        title = "Firmware Version (AP / CP / CSC)",
        description = "Displays PDA (AP), Modem (CP), and regional CSC build strings.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#12580*369#",
        title = "Software & Hardware Info",
        description = "Shows AP/CP/CSC versions, RF cal date, and hardware revision.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.INFO, SecretCodeCategory.HARDWARE),
    ),
    SecretDialCode(
        code = "*#0011#",
        title = "Cellular ServiceMode",
        description = "Live LTE/5G NR band, RSRP/RSRQ signal metrics, CA carriers, and cell ID.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.NETWORK, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#2263#",
        title = "RF Band Selection",
        description = "Inspect or choose preferred 2G/3G/LTE/5G frequency bands (carrier-dependent).",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.NETWORK),
    ),
    SecretDialCode(
        code = "*#2663#",
        title = "Touch & S-Pen Firmware (TSP)",
        description = "Check touchscreen controller firmware version and refresh TSP/Wacom data.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#34971539#",
        title = "Camera Firmware Info",
        description = "Displays front and rear camera module firmware details (read-only info recommended).",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.HARDWARE, SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#0808#",
        title = "USB Settings Mode",
        description = "Switch USB mode between MTP, ADB, RNDIS, DM+MODEM+ADB, and AP/CP paths.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#7353#",
        title = "Quick Test Menu",
        description = "Fast list for melody, vibration, speaker, dimming, camera, VT, and Bluetooth tests.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#0283#",
        title = "Audio Loopback Control",
        description = "Test microphones and earpiece/speaker audio loopback paths.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#0782#",
        title = "Real-Time Clock Check",
        description = "Shows the device hardware RTC date and time.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#9090#",
        title = "Diagnostic Configuration",
        description = "Opens RAM dump / UART / USB diagnostic configuration menu.",
        brand = "Samsung",
        categories = setOf(SecretCodeCategory.SAMSUNG, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#4636#*#*",
        title = "Android Testing Menu",
        description = "Phone info, preferred network type, signal strength, VoLTE/VoNR status, and usage stats.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.TESTING, SecretCodeCategory.NETWORK, SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#*#232339#*#*",
        title = "WLAN / Wi-Fi Test Mode",
        description = "Diagnostics and transmit/receive test screen for Wi-Fi radio.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.NETWORK, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#232338#*#*",
        title = "Wi-Fi MAC Address",
        description = "Displays the wireless adapter hardware MAC address.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.NETWORK, SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#*#232331#*#*",
        title = "Bluetooth Radio Test",
        description = "Runs basic Bluetooth controller loopback and signal test.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.NETWORK, SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#232337#*#*",
        title = "Bluetooth Device Address",
        description = "Displays Bluetooth module hardware address.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.NETWORK, SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#*#1472365#*#*",
        title = "GPS Quick Test",
        description = "Checks GNSS/GPS receiver lock and satellite diagnostics.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#0*#*#*",
        title = "LCD Display Test",
        description = "Color purity and dead-pixel verification on supported Android builds.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#2664#*#*",
        title = "Touchscreen Test",
        description = "Draws touch coordinates to inspect unresponsive zones or ghost touches.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#0842#*#*",
        title = "Vibration & Backlight Test",
        description = "Verifies haptic motor and display backlight brightness levels.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#0588#*#*",
        title = "Proximity Sensor Test",
        description = "Tests ear-call proximity sensor near/far state transitions.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.HARDWARE, SecretCodeCategory.TESTING),
    ),
    SecretDialCode(
        code = "*#*#1111#*#*",
        title = "FTA Software Version",
        description = "Factory Test Application software revision string.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#*#2222#*#*",
        title = "FTA Hardware Version",
        description = "Factory Test Application board/hardware revision string.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.INFO, SecretCodeCategory.HARDWARE),
    ),
    SecretDialCode(
        code = "*#07#",
        title = "SAR & Regulatory Labels",
        description = "Displays Specific Absorption Rate (SAR) limit and compliance info.",
        brand = "Universal",
        categories = setOf(SecretCodeCategory.INFO),
    ),
    SecretDialCode(
        code = "*#61#",
        title = "Call Forwarding (Unanswered)",
        description = "Checks where unanswered incoming calls are forwarded.",
        brand = "GSM Carrier",
        categories = setOf(SecretCodeCategory.NETWORK),
    ),
    SecretDialCode(
        code = "*#21#",
        title = "Call Forwarding (All Calls)",
        description = "Queries unconditional call/SMS forwarding status on the SIM line.",
        brand = "GSM Carrier",
        categories = setOf(SecretCodeCategory.NETWORK),
    ),
    SecretDialCode(
        code = "*#43#",
        title = "Call Waiting Status",
        description = "Displays whether GSM call waiting is currently active.",
        brand = "GSM Carrier",
        categories = setOf(SecretCodeCategory.NETWORK),
    ),
    SecretDialCode(
        code = "*#*#7780#*#*",
        title = "Factory Data Reset (Soft)",
        description = "Removes Google accounts, app data, and settings while keeping firmware files.",
        brand = "Android",
        categories = setOf(SecretCodeCategory.RESET),
        isDangerous = true,
    ),
    SecretDialCode(
        code = "*2767*3855#",
        title = "Full Factory Hard Reset",
        description = "Immediately wipes ALL internal data and reinstalls device firmware on older builds.",
        brand = "Samsung / Legacy",
        categories = setOf(SecretCodeCategory.RESET, SecretCodeCategory.SAMSUNG),
        isDangerous = true,
    ),
)

@Composable
fun SecretCodesScreen(
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalDualDexColors.current

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(SecretCodeCategory.ALL) }
    var pendingDangerCode by remember { mutableStateOf<SecretDialCode?>(null) }

    BackHandler(onBack = onClose)

    val filteredCodes = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        SECRET_DIAL_CODES.filter { item ->
            val catOk = selectedCategory == SecretCodeCategory.ALL || selectedCategory in item.categories
            val qOk = q.isEmpty() ||
                item.code.lowercase().contains(q) ||
                item.title.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.brand.lowercase().contains(q)
            catOk && qOk
        }
    }

    fun openInDialer(code: String) {
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(code)}"))
        runCatching {
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "Could not open phone dialer", Toast.LENGTH_SHORT).show()
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("secret_codes_screen"),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            // Soft elevated header
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("secret_codes_back_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Secret & Repair Codes",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${filteredCodes.size} diagnostic & service dialer codes",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            modifier = Modifier.padding(end = 8.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Dialpad,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Dialer",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // Soft rounded search pill
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, ext.borderSubtle.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search code, IMEI, battery, sensor, *#0*#...",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 14.sp,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("secret_codes_search_input"),
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.size(24.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Category chips
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(SecretCodeCategory.entries) { category ->
                            val selected = selectedCategory == category
                            val isReset = category == SecretCodeCategory.RESET
                            FilterChip(
                                selected = selected,
                                onClick = { selectedCategory = category },
                                label = {
                                    Text(
                                        text = category.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = category.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                shape = RoundedCornerShape(16.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (isReset) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    },
                                    selectedLabelColor = if (isReset) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    selectedLeadingIconColor = if (isReset) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = ext.borderSubtle.copy(alpha = 0.7f),
                                    selectedBorderColor = if (isReset) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                    },
                                ),
                            )
                        }
                    }
                }
            }

            // Friendly info card explaining Auto Blocker / carrier restrictions
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "info_banner") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Safe Dialer Launch",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Codes open in your phone dialer without auto-calling. On Samsung One UI, disable Auto Blocker if *#0*# or service menus are blocked, and note some carriers disable specific menus.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 17.sp,
                                )
                            }
                        }
                    }
                }

                if (filteredCodes.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Dialpad,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "No matching codes",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Try another keyword or switch category to All.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                } else {
                    items(filteredCodes, key = { it.code + it.title }) { item ->
                        SecretCodeCard(
                            item = item,
                            onCopy = {
                                clipboard.setText(AnnotatedString(item.code))
                                Toast.makeText(context, "Copied ${item.code}", Toast.LENGTH_SHORT).show()
                            },
                            onOpenDialer = {
                                if (item.isDangerous) {
                                    pendingDangerCode = item
                                } else {
                                    openInDialer(item.code)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    pendingDangerCode?.let { dangerous ->
        AlertDialog(
            onDismissRequest = { pendingDangerCode = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(
                    text = "Caution: Data Loss Code",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    text = "${dangerous.code} (${dangerous.title}) can permanently erase device data or trigger a factory reset on supported phones. Only open it in the dialer if you intend to wipe the device.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDangerCode = null
                        openInDialer(dangerous.code)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Open Dialer Anyway", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDangerCode = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun SecretCodeCard(
    item: SecretDialCode,
    onCopy: () -> Unit,
    onOpenDialer: () -> Unit,
) {
    val ext = LocalDualDexColors.current
    val accent = if (item.isDangerous) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val secondaryColor = when (item.brand) {
        "Samsung" -> Color(0xFF1477FF)
        "Android" -> Color(0xFF26A69A)
        "GSM Carrier" -> Color(0xFFFFA000)
        else -> MaterialTheme.colorScheme.secondary
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenDialer)
            .testTag("secret_code_card_${item.code.filter { it.isLetterOrDigit() }}"),
        shape = RoundedCornerShape(20.dp),
        color = if (item.isDangerous) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.22f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isDangerous) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            } else {
                ext.borderSubtle.copy(alpha = 0.7f)
            },
        ),
        shadowElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Monospace code badge
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = accent.copy(alpha = 0.13f),
                ) {
                    Text(
                        text = item.code,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = accent,
                        maxLines = 1,
                    )
                }

                // Brand badge
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = secondaryColor.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = item.brand,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = secondaryColor,
                        maxLines = 1,
                    )
                }

                if (item.isDangerous) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.18f),
                    ) {
                        Text(
                            text = "DATA LOSS",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onCopy,
                        modifier = Modifier.testTag("secret_code_copy_${item.code.filter { it.isLetterOrDigit() }}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy ${item.code}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = accent,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenDialer)
                            .testTag("secret_code_dial_${item.code.filter { it.isLetterOrDigit() }}"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Open ${item.code} in dialer",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
