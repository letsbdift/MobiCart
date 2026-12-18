package com.mobicart.ui.screens.diagnostics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.*
import com.mobicart.ui.components.CashifyBrowserModal
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.components.ImeiScannerDialog
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.CashifySyncEngine
import com.mobicart.util.Formatters

@Composable
fun BuybackCalculatorScreen(
    vm: MobiCartViewModel,
    onProceedToBuyPhone: () -> Unit
) {
    val tacSpecs by vm.tacSpecs.collectAsState()
    val aiResponse by vm.aiResponse.collectAsState()
    val aiError by vm.aiError.collectAsState()
    val isAiLoading by vm.isAiLoading.collectAsState()

    val modelLabels = remember(tacSpecs) {
        (tacSpecs + TacCatalog.builtInSpecs)
            .distinctBy { "${it.brand} ${it.model}" }
            .map { "${it.brand} ${it.model} (${it.storage})" }
    }
    var imei by remember { mutableStateOf("") }
    var selectedSpec by remember { mutableStateOf(TacCatalog.builtInSpecs.first()) }
    var conditionGrade by remember { mutableStateOf(DeviceGrade.A) }
    var ageBracket by remember { mutableStateOf("6-12 Months (-10%)") }

    var screenOk by remember { mutableStateOf(true) }
    var bodyOk by remember { mutableStateOf(true) }
    var cameraOk by remember { mutableStateOf(true) }
    var batteryOk by remember { mutableStateOf(true) }
    var hasBox by remember { mutableStateOf(true) }
    var hasCharger by remember { mutableStateOf(true) }
    var hasBill by remember { mutableStateOf(false) }

    var showScanner by remember { mutableStateOf(false) }

    if (showScanner) {
        ImeiScannerDialog(
            title = "Scan IMEI to Identify Model",
            onImeiScanned = { scanned ->
                showScanner = false
                imei = scanned
                val found = TacCatalog.lookupByImei(scanned, tacSpecs)
                if (found != null) {
                    selectedSpec = found
                    vm.showMessage("Loaded ${found.brand} ${found.model}")
                } else {
                    vm.showMessage("TAC not found in catalog")
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Buy back guess", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("M K COMMUNICATION • Gemini AI Valuation", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
            }
            IconButton(onClick = { showScanner = true }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan IMEI", tint = MobiColors.IndigoPrimary)
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = imei,
                    onValueChange = { imei = it.filter { c -> c.isDigit() }.take(15) },
                    label = { Text("IMEI Number (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                DropdownField(
                    label = "Select Reference Model",
                    selected = "${selectedSpec.brand} ${selectedSpec.model} (${selectedSpec.storage})",
                    options = modelLabels,
                    onSelected = { label ->
                        val found = (tacSpecs + TacCatalog.builtInSpecs).firstOrNull {
                            "${it.brand} ${it.model} (${it.storage})" == label
                        }
                        if (found != null) {
                            selectedSpec = found
                        }
                    }
                )
                DropdownField(
                    label = "Grade",
                    selected = conditionGrade,
                    options = DeviceGrade.ALL,
                    onSelected = { conditionGrade = it },
                    modifier = Modifier.fillMaxWidth()
                )
                DropdownField(
                    label = "Device Age",
                    selected = ageBracket,
                    options = listOf(
                        "0-3 Months (0%)",
                        "3-6 Months (-5%)",
                        "6-12 Months (-10%)",
                        "1-2 Years (-22%)",
                        "2+ Years (-35%)"
                    ),
                    onSelected = { ageBracket = it }
                )
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Condition & Accessories Checklist", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = hasBox, onCheckedChange = { hasBox = it })
                        Text("Box", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = hasCharger, onCheckedChange = { hasCharger = it })
                        Text("Charger", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = hasBill, onCheckedChange = { hasBill = it })
                        Text("GST Bill", style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = screenOk, onCheckedChange = { screenOk = it })
                    Text("Screen Flawless (Spot/Crack = -18%)", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = bodyOk, onCheckedChange = { bodyOk = it })
                    Text("Body / Frame Clean (-8% if worn)", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = cameraOk, onCheckedChange = { cameraOk = it })
                    Text("Camera & Biometrics OK (-10% if faulty)", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = batteryOk, onCheckedChange = { batteryOk = it })
                    Text("Battery Health >= 80% (-8% if low)", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Exclusively Gemini AI Valuation Estimate (suppresses local baseline/fallback prices)
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MobiColors.IndigoPrimary, modifier = Modifier.size(18.dp))
                        Text("Gemini AI Valuation Estimate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    "Live AI market estimate based on ${selectedSpec.brand} ${selectedSpec.model} (${selectedSpec.storage}), $conditionGrade, $ageBracket, and selected condition flags.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MobiColors.TextMuted
                )

                if (isAiLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (!aiResponse.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            aiResponse!!,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else if (!aiError.isNullOrBlank()) {
                    Surface(
                        color = MobiColors.RoseDanger.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Gemini AI Valuation Unavailable: ${aiError!!}",
                            color = MobiColors.RoseDanger,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else if (!isAiLoading) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Tap \"Get AI Valuation\" to fetch a live Gemini buyback price estimate.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MobiColors.TextMuted,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !isAiLoading,
                        onClick = {
                            val summary = "${selectedSpec.brand} ${selectedSpec.model} (${selectedSpec.ram}/${selectedSpec.storage}), " +
                                "Grade=$conditionGrade, Age=$ageBracket, Box=$hasBox, Charger=$hasCharger, Bill=$hasBill, " +
                                "Condition=[ScreenOK=$screenOk, BodyOK=$bodyOk, CameraOK=$cameraOk, BatteryOK=$batteryOk]"
                            vm.askGeminiBuyback(modelSummary = summary)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isAiLoading) "Estimating..." else "AI Valuation", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = {
                            vm.setBuybackHandoff(selectedSpec, null, null, null)
                            onProceedToBuyPhone()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Buy Phone", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

private fun safeDeviceLabel(device: PhoneDevice): String {
    @Suppress("USELESS_ELVIS")
    val imeiTail = (device.imei as String?).orEmpty().takeLast(6).ifBlank { "NoIMEI" }
    return "${device.displayTitle()} ($imeiTail)"
}

@Composable
fun PhoneCheckScreen(
    vm: MobiCartViewModel
) {
    val devices by vm.devices.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val activeRole by vm.activeRole.collectAsState()

    val inspectable = remember(devices) { devices.filter { it.status != DeviceStatus.SOLD } }
    var selectedDeviceId by remember { mutableStateOf(inspectable.firstOrNull()?.id.orEmpty()) }

    LaunchedEffect(inspectable) {
        if (inspectable.none { it.id == selectedDeviceId }) {
            selectedDeviceId = inspectable.firstOrNull()?.id.orEmpty()
        }
    }

    val selectedDevice = inspectable.firstOrNull { it.id == selectedDeviceId } ?: inspectable.firstOrNull()
    val activeId = selectedDevice?.id.orEmpty()

    var report by remember(activeId) {
        mutableStateOf(
            selectedDevice?.safeDiagnosticReport()
                ?: DiagnosticReport(technicianName = currentUser?.name ?: "Technician")
        )
    }

    val canSaveDiagnostics = activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.CREATE) ||
        activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.EDIT)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Phone check (13-Point Diagnostics)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        if (inspectable.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "No active inventory devices available for check.",
                    modifier = Modifier.padding(16.dp),
                    color = MobiColors.TextMuted
                )
            }
        } else {
            DropdownField(
                label = "Select Device to Diagnose",
                selected = selectedDevice?.let(::safeDeviceLabel) ?: "",
                options = inspectable.map(::safeDeviceLabel),
                onSelected = { label ->
                    inspectable.firstOrNull { safeDeviceLabel(it) == label }
                        ?.let { selectedDeviceId = it.id }
                }
            )

            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Hardware Checklist", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${report.passedCount()}/13 Passed",
                            fontWeight = FontWeight.Bold,
                            color = if (report.isOverallPassed()) MobiColors.EmeraldSuccess else MobiColors.AmberWarning
                        )
                    }
                    HorizontalDivider()

                    DiagToggle("1. Display Quality (No Dead Pixels / Burn-in)", report.displayOk) {
                        report = report.copy(displayOk = it)
                    }
                    DiagToggle("2. Multi-Touch Responsiveness", report.touchOk) {
                        report = report.copy(touchOk = it)
                    }
                    DiagToggle("3. Front Selfie Camera", report.frontCameraOk) {
                        report = report.copy(frontCameraOk = it)
                    }
                    DiagToggle("4. Back Camera & Autofocus", report.backCameraOk) {
                        report = report.copy(backCameraOk = it)
                    }
                    DiagToggle("5. Microphone Recording", report.micOk) {
                        report = report.copy(micOk = it)
                    }
                    DiagToggle("6. Loudspeaker Audio", report.speakerOk) {
                        report = report.copy(speakerOk = it)
                    }
                    DiagToggle("7. Call Earpiece & Proximity", report.earpieceOk) {
                        report = report.copy(earpieceOk = it)
                    }
                    DiagToggle("8. Charging Port & Fast Charge", report.chargingPortOk) {
                        report = report.copy(chargingPortOk = it)
                    }
                    DiagToggle("9. Wi-Fi & Bluetooth Connectivity", report.wifiBluetoothOk) {
                        report = report.copy(wifiBluetoothOk = it)
                    }
                    DiagToggle("10. Biometrics (Fingerprint / FaceID)", report.biometricsOk) {
                        report = report.copy(biometricsOk = it)
                    }
                    DiagToggle("11. Network & SIM Slot Signal", report.networkSimOk) {
                        report = report.copy(networkSimOk = it)
                    }
                    DiagToggle("12. Physical Frame & Buttons", report.physicalFrameOk) {
                        report = report.copy(physicalFrameOk = it)
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("13. Battery Health: ${report.batteryHealthPercent}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Slider(
                        value = report.batteryHealthPercent.toFloat().coerceIn(50f, 100f),
                        onValueChange = { report = report.copy(batteryHealthPercent = it.toInt()) },
                        valueRange = 50f..100f
                    )

                    @Suppress("USELESS_ELVIS")
                    OutlinedTextField(
                        value = (report.notes as String?) ?: "",
                        onValueChange = { report = report.copy(notes = it) },
                        label = { Text("Technician Notes") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (canSaveDiagnostics) {
                Button(
                    enabled = selectedDevice != null,
                    onClick = {
                        selectedDevice?.let { dev ->
                            vm.saveDiagnostics(
                                dev,
                                report.copy(
                                    technicianName = currentUser?.name ?: "Technician",
                                    checkedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Diagnostic Report to Device")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DiagToggle(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}
