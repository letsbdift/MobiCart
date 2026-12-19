package com.mobicart.ui.screens.diagnostics

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.*
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.components.ImeiScannerDialog
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel

private const val MODE_NEW_BUYBACK = "Assess New Device (Buyback)"
private const val MODE_EXISTING_STOCK = "Diagnose Existing Stock"

@Composable
fun BuybackCalculatorScreen(
    vm: MobiCartViewModel,
    onProceedToBuyPhone: () -> Unit
) {
    UnifiedBuybackCheckScreen(
        vm = vm,
        initialExistingStockMode = false,
        onProceedToBuyPhone = onProceedToBuyPhone
    )
}

@Composable
fun PhoneCheckScreen(
    vm: MobiCartViewModel,
    onProceedToBuyPhone: () -> Unit = {}
) {
    UnifiedBuybackCheckScreen(
        vm = vm,
        initialExistingStockMode = true,
        onProceedToBuyPhone = onProceedToBuyPhone
    )
}

@Composable
fun UnifiedBuybackCheckScreen(
    vm: MobiCartViewModel,
    initialExistingStockMode: Boolean = false,
    onProceedToBuyPhone: () -> Unit
) {
    val tacSpecs by vm.tacSpecs.collectAsState()
    val devices by vm.devices.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val aiResponse by vm.aiResponse.collectAsState()
    val aiError by vm.aiError.collectAsState()
    val isAiLoading by vm.isAiLoading.collectAsState()

    val canSaveDiagnostics = activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.CREATE) ||
        activeRole.hasModulePermission(AppModuleKey.PHONE_CHECK, PermissionAction.EDIT)
    val canBuyPhone = activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.VIEW)

    var selectedMode by remember(initialExistingStockMode) {
        mutableStateOf(if (initialExistingStockMode) MODE_EXISTING_STOCK else MODE_NEW_BUYBACK)
    }

    // Mode 1: Assess New Device before Purchase
    val modelLabels = remember(tacSpecs) {
        (tacSpecs + TacCatalog.builtInSpecs)
            .distinctBy { "${it.brand} ${it.model} ${it.storage}" }
            .map { "${it.brand} ${it.model} (${it.storage})" }
    }
    var imei by remember { mutableStateOf("") }
    var selectedSpec by remember { mutableStateOf(TacCatalog.builtInSpecs.first()) }
    var conditionGrade by remember { mutableStateOf(DeviceGrade.A) }
    var ageBracket by remember { mutableStateOf("6-12 Months (-10%)") }
    var hasBox by remember { mutableStateOf(true) }
    var hasCharger by remember { mutableStateOf(true) }
    var hasBill by remember { mutableStateOf(false) }

    // Mode 2: Existing Stock Selection
    val inspectable = remember(devices) { devices.filter { it.status != DeviceStatus.SOLD } }
    var selectedDeviceId by remember { mutableStateOf(inspectable.firstOrNull()?.id.orEmpty()) }
    LaunchedEffect(inspectable) {
        if (inspectable.none { it.id == selectedDeviceId }) {
            selectedDeviceId = inspectable.firstOrNull()?.id.orEmpty()
        }
    }
    val selectedDevice = inspectable.firstOrNull { it.id == selectedDeviceId } ?: inspectable.firstOrNull()

    // Shared 13-Point Diagnostic Checklist State (drives both Existing Stock saves & New Buyback assessment)
    var newDeviceReport by remember {
        mutableStateOf(DiagnosticReport(technicianName = currentUser?.name ?: "Technician"))
    }
    val activeStockId = selectedDevice?.id.orEmpty()
    var stockDeviceReport by remember(activeStockId) {
        mutableStateOf(
            selectedDevice?.safeDiagnosticReport()
                ?: DiagnosticReport(technicianName = currentUser?.name ?: "Technician")
        )
    }
    val activeReport = if (selectedMode == MODE_EXISTING_STOCK) stockDeviceReport else newDeviceReport
    fun updateReport(updated: DiagnosticReport) {
        if (selectedMode == MODE_EXISTING_STOCK) stockDeviceReport = updated else newDeviceReport = updated
    }

    var showScanner by remember { mutableStateOf(false) }

    if (showScanner) {
        ImeiScannerDialog(
            title = if (selectedMode == MODE_EXISTING_STOCK) "Scan Stock IMEI" else "Scan IMEI to Identify Model",
            onImeiScanned = { scanned ->
                showScanner = false
                if (selectedMode == MODE_EXISTING_STOCK) {
                    val match = inspectable.firstOrNull { it.imei == scanned || it.imei.endsWith(scanned.takeLast(6)) }
                    if (match != null) {
                        selectedDeviceId = match.id
                        vm.showMessage("Loaded ${match.displayTitle()}")
                    } else {
                        vm.showMessage("IMEI not found in active stock")
                    }
                } else {
                    imei = scanned
                    val found = TacCatalog.lookupByImei(scanned, tacSpecs)
                    if (found != null) {
                        selectedSpec = found
                        vm.showMessage("Loaded ${found.brand} ${found.model}")
                    } else {
                        vm.showMessage("TAC not found in catalog — select model below")
                    }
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
                Text("Buy back & Phone check", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Unified 13-point hardware test & AI valuation", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
            }
            IconButton(onClick = { showScanner = true }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan IMEI", tint = MobiColors.IndigoPrimary)
            }
        }

        // Unified Workflow Selector Dropdown (New Intake vs Existing Stock)
        DropdownField(
            label = "Inspection Mode",
            selected = selectedMode,
            options = listOf(MODE_NEW_BUYBACK, MODE_EXISTING_STOCK),
            onSelected = { selectedMode = it },
            modifier = Modifier.fillMaxWidth()
        )

        if (selectedMode == MODE_EXISTING_STOCK) {
            if (inspectable.isEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No active stock devices available. Switch to \"$MODE_NEW_BUYBACK\" to assess a new intake.",
                        modifier = Modifier.padding(16.dp),
                        color = MobiColors.TextMuted
                    )
                }
            } else {
                DropdownField(
                    label = "Select Existing Stock Device",
                    selected = selectedDevice?.let(::safeDeviceLabel) ?: "",
                    options = inspectable.map(::safeDeviceLabel),
                    onSelected = { label ->
                        inspectable.firstOrNull { safeDeviceLabel(it) == label }
                            ?.let { selectedDeviceId = it.id }
                    }
                )
            }
        } else {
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
                            if (found != null) selectedSpec = found
                        }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownField(
                            label = "Grade",
                            selected = conditionGrade,
                            options = DeviceGrade.ALL,
                            onSelected = { conditionGrade = it },
                            modifier = Modifier.weight(1f)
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
                            onSelected = { ageBracket = it },
                            modifier = Modifier.weight(1.3f)
                        )
                    }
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
                }
            }
        }

        // Integrated 13-Point Hardware Diagnostic Checklist (shared across both modes)
        if (selectedMode == MODE_NEW_BUYBACK || inspectable.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Phone Check (13-Point Hardware Test)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${activeReport.passedCount()}/13 Passed",
                            fontWeight = FontWeight.Bold,
                            color = if (activeReport.isOverallPassed()) MobiColors.EmeraldSuccess else MobiColors.AmberWarning
                        )
                    }
                    HorizontalDivider()

                    DiagToggle("1. Display Quality (No Dead Pixels / Burn-in)", activeReport.displayOk) {
                        updateReport(activeReport.copy(displayOk = it))
                    }
                    DiagToggle("2. Multi-Touch Responsiveness", activeReport.touchOk) {
                        updateReport(activeReport.copy(touchOk = it))
                    }
                    DiagToggle("3. Front Selfie Camera", activeReport.frontCameraOk) {
                        updateReport(activeReport.copy(frontCameraOk = it))
                    }
                    DiagToggle("4. Back Camera & Autofocus", activeReport.backCameraOk) {
                        updateReport(activeReport.copy(backCameraOk = it))
                    }
                    DiagToggle("5. Microphone Recording", activeReport.micOk) {
                        updateReport(activeReport.copy(micOk = it))
                    }
                    DiagToggle("6. Loudspeaker Audio", activeReport.speakerOk) {
                        updateReport(activeReport.copy(speakerOk = it))
                    }
                    DiagToggle("7. Call Earpiece & Proximity", activeReport.earpieceOk) {
                        updateReport(activeReport.copy(earpieceOk = it))
                    }
                    DiagToggle("8. Charging Port & Fast Charge", activeReport.chargingPortOk) {
                        updateReport(activeReport.copy(chargingPortOk = it))
                    }
                    DiagToggle("9. Wi-Fi & Bluetooth Connectivity", activeReport.wifiBluetoothOk) {
                        updateReport(activeReport.copy(wifiBluetoothOk = it))
                    }
                    DiagToggle("10. Biometrics (Fingerprint / FaceID)", activeReport.biometricsOk) {
                        updateReport(activeReport.copy(biometricsOk = it))
                    }
                    DiagToggle("11. Network & SIM Slot Signal", activeReport.networkSimOk) {
                        updateReport(activeReport.copy(networkSimOk = it))
                    }
                    DiagToggle("12. Physical Frame & Buttons", activeReport.physicalFrameOk) {
                        updateReport(activeReport.copy(physicalFrameOk = it))
                    }

                    Spacer(Modifier.height(6.dp))
                    Text("13. Battery Health: ${activeReport.batteryHealthPercent}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Slider(
                        value = activeReport.batteryHealthPercent.toFloat().coerceIn(50f, 100f),
                        onValueChange = { updateReport(activeReport.copy(batteryHealthPercent = it.toInt())) },
                        valueRange = 50f..100f
                    )

                    @Suppress("USELESS_ELVIS")
                    OutlinedTextField(
                        value = (activeReport.notes as String?) ?: "",
                        onValueChange = { updateReport(activeReport.copy(notes = it)) },
                        label = { Text("Technician Notes") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (selectedMode == MODE_EXISTING_STOCK) {
            if (canSaveDiagnostics && selectedDevice != null) {
                Button(
                    onClick = {
                        vm.saveDiagnostics(
                            selectedDevice,
                            activeReport.copy(
                                technicianName = currentUser?.name ?: "Technician",
                                checkedAt = System.currentTimeMillis()
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Default.FactCheck, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Diagnostics to Device", fontWeight = FontWeight.Bold)
                }
            }
        } else {
            // Exclusively Gemini AI Valuation powered by live 13-point diagnostics
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MobiColors.IndigoPrimary, modifier = Modifier.size(18.dp))
                        Text("Gemini AI Valuation Estimate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "${selectedSpec.brand} ${selectedSpec.model} (${selectedSpec.storage}) • $conditionGrade • ${activeReport.passedCount()}/13 Hardware OK",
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
                            Text(aiResponse!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                        }
                    } else if (!aiError.isNullOrBlank()) {
                        Surface(
                            color = MobiColors.RoseDanger.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Gemini AI Unavailable: ${aiError!!}",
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
                                "Tap \"AI Valuation\" for a live Gemini offer factored with your 13-point check.",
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
                                val r = activeReport
                                val failedChecks = listOfNotNull(
                                    if (!r.displayOk) "Display" else null,
                                    if (!r.touchOk) "Touch" else null,
                                    if (!r.frontCameraOk || !r.backCameraOk) "Camera" else null,
                                    if (!r.micOk || !r.speakerOk || !r.earpieceOk) "Audio" else null,
                                    if (!r.chargingPortOk) "ChargingPort" else null,
                                    if (!r.wifiBluetoothOk || !r.networkSimOk) "Connectivity" else null,
                                    if (!r.biometricsOk) "Biometrics" else null,
                                    if (!r.physicalFrameOk) "Frame" else null
                                ).ifEmpty { listOf("None") }.joinToString(",")
                                val summary = "${selectedSpec.brand} ${selectedSpec.model} (${selectedSpec.ram}/${selectedSpec.storage}), " +
                                    "Grade=$conditionGrade, Age=$ageBracket, Box=$hasBox, Charger=$hasCharger, Bill=$hasBill, " +
                                    "HardwarePassed=${r.passedCount()}/13, Battery=${r.batteryHealthPercent}%, FailedChecks=[$failedChecks]"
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
                        if (canBuyPhone) {
                            OutlinedButton(
                                onClick = {
                                    val draftQuote = BuybackQuote(
                                        imei = imei,
                                        brand = selectedSpec.brand,
                                        model = selectedSpec.model,
                                        ram = selectedSpec.ram,
                                        storage = selectedSpec.storage,
                                        conditionGrade = conditionGrade
                                    )
                                    vm.setBuybackHandoff(
                                        spec = selectedSpec,
                                        offer = null,
                                        floorPrice = null,
                                        quote = draftQuote,
                                        diagnosticReport = activeReport.copy(
                                            technicianName = currentUser?.name ?: "Technician",
                                            checkedAt = System.currentTimeMillis()
                                        )
                                    )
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
