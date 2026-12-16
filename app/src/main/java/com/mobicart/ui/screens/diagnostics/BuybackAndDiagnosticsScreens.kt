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
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.components.ImeiScannerDialog
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters

@Composable
fun BuybackCalculatorScreen(
    vm: MobiCartViewModel,
    onProceedToBuyPhone: () -> Unit
) {
    val tacSpecs by vm.tacSpecs.collectAsState()
    val aiResponse by vm.aiResponse.collectAsState()
    val isAiLoading by vm.isAiLoading.collectAsState()

    val modelLabels = remember(tacSpecs) {
        (tacSpecs + TacCatalog.builtInSpecs)
            .distinctBy { "${it.brand} ${it.model}" }
            .map { "${it.brand} ${it.model} (${it.storage})" }
    }
    var selectedSpec by remember { mutableStateOf(TacCatalog.builtInSpecs.first()) }
    var baseValueText by remember { mutableStateOf(selectedSpec.baseBuybackPrice.toLong().toString()) }
    var ageBracket by remember { mutableStateOf("6-12 Months (-10%)") }
    var bodyCondition by remember { mutableStateOf("Flawless (0%)") }
    var hasBox by remember { mutableStateOf(true) }
    var hasCharger by remember { mutableStateOf(true) }
    var hasBill by remember { mutableStateOf(false) }

    var dedBatteryLow by remember { mutableStateOf(false) }
    var dedScreenSpot by remember { mutableStateOf(false) }
    var dedBiometricFault by remember { mutableStateOf(false) }
    var dedSpeakerMicFault by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }

    if (showScanner) {
        ImeiScannerDialog(
            title = "Scan IMEI for Base Value",
            onImeiScanned = { imei ->
                showScanner = false
                val found = TacCatalog.lookupByImei(imei, tacSpecs)
                if (found != null) {
                    selectedSpec = found
                    baseValueText = found.baseBuybackPrice.toLong().toString()
                    vm.showMessage("Loaded ${found.brand} ${found.model}")
                } else {
                    vm.showMessage("TAC not found in catalog")
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    val baseVal = baseValueText.toDoubleOrNull() ?: 0.0
    val ageFactor = when {
        ageBracket.startsWith("0-3") -> 1.0
        ageBracket.startsWith("3-6") -> 0.95
        ageBracket.startsWith("6-12") -> 0.90
        ageBracket.startsWith("1-2") -> 0.78
        else -> 0.65
    }
    val condFactor = when {
        bodyCondition.startsWith("Flawless") -> 1.0
        bodyCondition.startsWith("Minor") -> 0.92
        else -> 0.80
    }
    var offer = baseVal * ageFactor * condFactor
    if (!hasBox) offer -= baseVal * 0.04
    if (!hasCharger) offer -= baseVal * 0.03
    if (hasBill) offer += baseVal * 0.02
    if (dedBatteryLow) offer -= baseVal * 0.08
    if (dedScreenSpot) offer -= baseVal * 0.18
    if (dedBiometricFault) offer -= baseVal * 0.15
    if (dedSpeakerMicFault) offer -= baseVal * 0.06
    val recommendedOffer = offer.coerceAtLeast(1000.0)
    val maxCeiling = recommendedOffer * 1.06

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
            Text("Buyback Calculator", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            IconButton(onClick = { showScanner = true }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan IMEI", tint = MobiColors.IndigoPrimary)
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            baseValueText = found.baseBuybackPrice.toLong().toString()
                        }
                    }
                )
                OutlinedTextField(
                    value = baseValueText,
                    onValueChange = { baseValueText = it.filter { c -> c.isDigit() } },
                    label = { Text("Base Market Buyback Value (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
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
                DropdownField(
                    label = "Physical Condition",
                    selected = bodyCondition,
                    options = listOf(
                        "Flawless (0%)",
                        "Minor Scratches (-8%)",
                        "Dents / Heavy Wear (-20%)"
                    ),
                    onSelected = { bodyCondition = it }
                )
            }
        }

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Accessories & Functional Deductions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                    Checkbox(checked = dedBatteryLow, onCheckedChange = { dedBatteryLow = it })
                    Text("Battery Health < 80% (-8%)", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = dedScreenSpot, onCheckedChange = { dedScreenSpot = it })
                    Text("Display Spot / Crack / Line (-18%)", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = dedBiometricFault, onCheckedChange = { dedBiometricFault = it })
                    Text("FaceID / Fingerprint Fault (-15%)", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = dedSpeakerMicFault, onCheckedChange = { dedSpeakerMicFault = it })
                    Text("Speaker / Mic / Port Issue (-6%)", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Result Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recommended Buyback Offer", style = MaterialTheme.typography.labelLarge)
                Text(
                    Formatters.currency(recommendedOffer),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MobiColors.IndigoPrimary
                )
                Text(
                    "Max Ceiling: ${Formatters.currency(maxCeiling)} | Typical Retail: ${Formatters.currency(selectedSpec.typicalRetailPrice)}",
                    style = MaterialTheme.typography.bodySmall
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            vm.setBuybackHandoff(selectedSpec, recommendedOffer)
                            onProceedToBuyPhone()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.AddShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Proceed to Buy")
                    }
                    OutlinedButton(
                        enabled = !isAiLoading,
                        onClick = {
                            val summary = "${selectedSpec.brand} ${selectedSpec.model} (${selectedSpec.storage}), " +
                                "Age=$ageBracket, Body=$bodyCondition, Box=$hasBox, Charger=$hasCharger, " +
                                "Issues=[BatteryLow=$dedBatteryLow, Display=$dedScreenSpot, Biometric=$dedBiometricFault]"
                            vm.askGeminiBuyback(summary)
                        }
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("AI Price")
                    }
                }
                if (isAiLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (!aiResponse.isNullOrBlank()) {
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(10.dp)) {
                        Text(aiResponse!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun PhoneCheckScreen(
    vm: MobiCartViewModel
) {
    val devices by vm.devices.collectAsState()
    val currentUser by vm.currentUser.collectAsState()

    val inspectable = remember(devices) { devices.filter { it.status != DeviceStatus.SOLD } }
    var selectedDeviceId by remember(inspectable) { mutableStateOf(inspectable.firstOrNull()?.id.orEmpty()) }
    val selectedDevice = inspectable.firstOrNull { it.id == selectedDeviceId }

    var report by remember(selectedDeviceId) {
        mutableStateOf(
            selectedDevice?.diagnosticReport ?: DiagnosticReport(technicianName = currentUser?.name ?: "Technician")
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Phone Check (13-Point Diagnostics)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        if (inspectable.isEmpty()) {
            Card { Text("No active inventory devices available for check.", modifier = Modifier.padding(16.dp)) }
            return@Column
        }

        DropdownField(
            label = "Select Device to Diagnose",
            selected = selectedDevice?.let { "${it.displayTitle()} (${it.imei.takeLast(6)})" } ?: "",
            options = inspectable.map { "${it.displayTitle()} (${it.imei.takeLast(6)})" },
            onSelected = { label ->
                inspectable.firstOrNull { "${it.displayTitle()} (${it.imei.takeLast(6)})" == label }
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
                    value = report.batteryHealthPercent.toFloat(),
                    onValueChange = { report = report.copy(batteryHealthPercent = it.toInt()) },
                    valueRange = 50f..100f
                )

                OutlinedTextField(
                    value = report.notes,
                    onValueChange = { report = report.copy(notes = it) },
                    label = { Text("Technician Notes") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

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
