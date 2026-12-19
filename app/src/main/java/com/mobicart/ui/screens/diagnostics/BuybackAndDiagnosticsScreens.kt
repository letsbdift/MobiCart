package com.mobicart.ui.screens.diagnostics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.*
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.components.ImeiScannerDialog
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel

private const val MODE_HEALTH_BUYBACK = "Assess Phone Health"
private const val MODE_EXISTING_STOCK = "Diagnose Existing Stock"
private const val OPTION_OTHER_UNLISTED = "Other / Unlisted Model"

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
        mutableStateOf(if (initialExistingStockMode) MODE_EXISTING_STOCK else MODE_HEALTH_BUYBACK)
    }

    // Mode 1: Assess Phone Health (Guess Buyback)
    val allCatalogSpecs = remember(tacSpecs) {
        (tacSpecs + TacCatalog.builtInSpecs).distinctBy { "${it.brand} ${it.model} ${it.storage}" }
    }
    var imei by remember { mutableStateOf("") }
    var unmatchedImeiNotice by remember { mutableStateOf<String?>(null) }
    var selectedSpec by remember { mutableStateOf<TacSpec?>(TacCatalog.builtInSpecs.firstOrNull()) }
    var isOtherUnlisted by remember { mutableStateOf(false) }
    var customBrand by remember { mutableStateOf(TacCatalog.brands.firstOrNull() ?: "Samsung") }
    var customModelName by remember { mutableStateOf("") }
    var customStorageRam by remember { mutableStateOf("8 GB / 128 GB") }
    var showModelPickerDialog by remember { mutableStateOf(false) }

    var conditionGrade by remember { mutableStateOf(DeviceGrade.A) }
    var ageBracket by remember { mutableStateOf("6-12 Months (-10%)") }
    var hasBox by remember { mutableStateOf(true) }
    var hasCharger by remember { mutableStateOf(true) }
    var hasBill by remember { mutableStateOf(false) }

    fun handleImeiInput(raw: String) {
        val clean = raw.filter { it.isDigit() }.take(15)
        imei = clean
        if (clean.length >= 8) {
            val found = TacCatalog.lookupByImei(clean, tacSpecs)
            if (found != null) {
                selectedSpec = found
                isOtherUnlisted = false
                unmatchedImeiNotice = null
            } else {
                unmatchedImeiNotice = "IMEI ($clean) not matched in reference catalog — search below or choose \"$OPTION_OTHER_UNLISTED\"."
            }
        } else {
            unmatchedImeiNotice = null
        }
    }

    val resolvedBrand = if (isOtherUnlisted) customBrand.trim().ifBlank { "Custom" } else (selectedSpec?.brand ?: "")
    val resolvedModel = if (isOtherUnlisted) customModelName.trim() else (selectedSpec?.model ?: "")
    val resolvedStorageRam = if (isOtherUnlisted) {
        customStorageRam.trim().ifBlank { "Standard" }
    } else {
        "${selectedSpec?.ram ?: "8 GB"}/${selectedSpec?.storage ?: "128 GB"}"
    }
    val resolvedDisplayTitle = listOf(resolvedBrand, resolvedModel).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Custom Device" }
    val isCustomModelMissingName = isOtherUnlisted && customModelName.trim().isBlank()

    // Mode 2: Existing Stock Selection
    val inspectable = remember(devices) { devices.filter { it.status != DeviceStatus.SOLD } }
    var selectedDeviceId by remember { mutableStateOf(inspectable.firstOrNull()?.id.orEmpty()) }
    LaunchedEffect(inspectable) {
        if (inspectable.none { it.id == selectedDeviceId }) {
            selectedDeviceId = inspectable.firstOrNull()?.id.orEmpty()
        }
    }
    val selectedDevice = inspectable.firstOrNull { it.id == selectedDeviceId } ?: inspectable.firstOrNull()

    // Shared 13-Point Diagnostic Checklist State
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
                    handleImeiInput(scanned)
                    val found = TacCatalog.lookupByImei(scanned, tacSpecs)
                    if (found != null) {
                        vm.showMessage("Loaded ${found.brand} ${found.model}")
                    } else {
                        vm.showMessage("IMEI retained — select model or Other / Unlisted Model")
                    }
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    // Searchable Reference Model Picker Dialog with pinned "Other / Unlisted Model"
    if (showModelPickerDialog) {
        var modelSearch by remember { mutableStateOf("") }
        val filteredSpecs = remember(allCatalogSpecs, modelSearch) {
            val q = modelSearch.trim().lowercase()
            if (q.isBlank()) allCatalogSpecs
            else allCatalogSpecs.filter {
                it.brand.lowercase().contains(q) ||
                    it.model.lowercase().contains(q) ||
                    it.storage.lowercase().contains(q) ||
                    it.ram.lowercase().contains(q)
            }
        }
        AlertDialog(
            onDismissRequest = { showModelPickerDialog = false },
            title = { Text("Select Reference Model", fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = modelSearch,
                        onValueChange = { modelSearch = it },
                        placeholder = { Text("Search brand, model, or storage...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(modifier = Modifier.weight(1f, fill = false).fillMaxWidth()) {
                        if (filteredSpecs.isEmpty()) {
                            item {
                                Text(
                                    "No catalog match for \"$modelSearch\". Use Other / Unlisted Model below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MobiColors.TextMuted,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        } else {
                            items(filteredSpecs, key = { "${it.brand}-${it.model}-${it.storage}-${it.tac}" }) { spec ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedSpec = spec
                                            isOtherUnlisted = false
                                            showModelPickerDialog = false
                                        }
                                        .padding(vertical = 10.dp, horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${spec.brand} ${spec.model} (${spec.storage})",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (!isOtherUnlisted && selectedSpec == spec) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!isOtherUnlisted && selectedSpec == spec) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = MobiColors.EmeraldSuccess, modifier = Modifier.size(18.dp))
                                    }
                                }
                                HorizontalDivider(color = androidx.compose.ui.graphics.Color(0xFFE2E8F0))
                            }
                        }
                        // Pinned Other / Unlisted Model at bottom (always visible & on 0 results)
                        item {
                            Surface(
                                color = MobiColors.IndigoPrimary.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .clickable {
                                        isOtherUnlisted = true
                                        showModelPickerDialog = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.AddCircleOutline, contentDescription = null, tint = MobiColors.IndigoPrimary, modifier = Modifier.size(18.dp))
                                    Text(
                                        OPTION_OTHER_UNLISTED,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MobiColors.IndigoPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showModelPickerDialog = false }) { Text("Close") }
            }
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
                Text("Guess Buyback & Phone check", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Assess Phone Health • 13-point check & Gemini AI offer", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
            }
            IconButton(onClick = { showScanner = true }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan IMEI", tint = MobiColors.IndigoPrimary)
            }
        }

        // Inspection Mode renamed to "Assess Phone Health"
        DropdownField(
            label = "Assess Phone Health",
            selected = selectedMode,
            options = listOf(MODE_HEALTH_BUYBACK, MODE_EXISTING_STOCK),
            onSelected = { selectedMode = it },
            modifier = Modifier.fillMaxWidth()
        )

        if (selectedMode == MODE_EXISTING_STOCK) {
            if (inspectable.isEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No active stock devices available. Switch to \"$MODE_HEALTH_BUYBACK\" to assess a new intake.",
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
                        onValueChange = { handleImeiInput(it) },
                        label = { Text("IMEI Number (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Searchable Select Reference Model Picker
                    OutlinedTextField(
                        value = if (isOtherUnlisted) OPTION_OTHER_UNLISTED else "${selectedSpec?.brand ?: ""} ${selectedSpec?.model ?: ""} (${selectedSpec?.storage ?: ""})",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Select Reference Model") },
                        trailingIcon = {
                            IconButton(onClick = { showModelPickerDialog = true }) {
                                Icon(Icons.Default.Search, contentDescription = "Search Model")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showModelPickerDialog = true }
                    )
                    TextButton(
                        onClick = { showModelPickerDialog = true },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text("Search Reference Model or Pick \"Other / Unlisted Model\"", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }

                    if (!unmatchedImeiNotice.isNullOrBlank()) {
                        Surface(
                            color = MobiColors.AmberWarning.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                unmatchedImeiNotice!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = androidx.compose.ui.graphics.Color(0xFF92400E),
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    // Inline Custom Model Fields when "Other / Unlisted Model" is chosen
                    if (isOtherUnlisted) {
                        Surface(
                            color = androidx.compose.ui.graphics.Color(0xFFF8FAFC),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Unlisted Model Details", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                                OutlinedTextField(
                                    value = customBrand,
                                    onValueChange = { customBrand = it },
                                    label = { Text("Brand") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = customModelName,
                                    onValueChange = { customModelName = it },
                                    label = { Text("Model Name *") },
                                    isError = customModelName.isBlank(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = customStorageRam,
                                    onValueChange = { customStorageRam = it },
                                    label = { Text("Storage / RAM (Optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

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
        if (selectedMode == MODE_HEALTH_BUYBACK || inspectable.isNotEmpty()) {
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
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MobiColors.IndigoPrimary, modifier = Modifier.size(18.dp))
                        Text("Gemini AI Valuation Estimate", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "$resolvedDisplayTitle ($resolvedStorageRam) • $conditionGrade • ${activeReport.passedCount()}/13 Hardware OK",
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
                                "Tap \"AI Valuation\" for a live Gemini offer factored with your 13-point health check.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MobiColors.TextMuted,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !isAiLoading && !isCustomModelMissingName,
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
                                val summary = "$resolvedDisplayTitle ($resolvedStorageRam), " +
                                    "IMEI=${imei.ifBlank { "NotEntered" }}, Grade=$conditionGrade, Age=$ageBracket, " +
                                    "Box=$hasBox, Charger=$hasCharger, Bill=$hasBill, " +
                                    "HardwarePassed=${r.passedCount()}/13, ChargingPortOK=${r.chargingPortOk}, " +
                                    "Battery=${r.batteryHealthPercent}%, FailedChecks=[$failedChecks]"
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
                                enabled = !isCustomModelMissingName,
                                onClick = {
                                    val parts = resolvedStorageRam.split("/").map { it.trim() }
                                    val parsedRam = if (isOtherUnlisted) parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: "8 GB" else (selectedSpec?.ram ?: "8 GB")
                                    val parsedStorage = if (isOtherUnlisted) parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: parts.getOrNull(0)?.takeIf { it.isNotBlank() } ?: "128 GB" else (selectedSpec?.storage ?: "128 GB")
                                    val handoffSpec = TacSpec(
                                        tac = selectedSpec?.tac.orEmpty(),
                                        brand = resolvedBrand,
                                        model = resolvedModel,
                                        ram = parsedRam,
                                        storage = parsedStorage,
                                        color = selectedSpec?.color ?: "Black",
                                        baseBuybackPrice = if (isOtherUnlisted) 0.0 else (selectedSpec?.baseBuybackPrice ?: 0.0),
                                        typicalRetailPrice = if (isOtherUnlisted) 0.0 else (selectedSpec?.typicalRetailPrice ?: 0.0)
                                    )
                                    val draftQuote = BuybackQuote(
                                        imei = imei,
                                        brand = resolvedBrand,
                                        model = resolvedModel,
                                        ram = parsedRam,
                                        storage = parsedStorage,
                                        conditionGrade = conditionGrade
                                    )
                                    vm.setBuybackHandoff(
                                        spec = handoffSpec,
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
