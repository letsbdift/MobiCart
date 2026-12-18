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
    val cashifyRates by vm.cashifyRates.collectAsState()
    val isSyncingCashify by vm.isSyncingCashify.collectAsState()
    val aiResponse by vm.aiResponse.collectAsState()
    val isAiLoading by vm.isAiLoading.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val isAdminOrOwner = UserRole.isAdminOrOwner(activeRole.name)

    val modelLabels = remember(tacSpecs) {
        (tacSpecs + TacCatalog.builtInSpecs)
            .distinctBy { "${it.brand} ${it.model}" }
            .map { "${it.brand} ${it.model} (${it.storage})" }
    }
    var imei by remember { mutableStateOf("") }
    var selectedSpec by remember { mutableStateOf(TacCatalog.builtInSpecs.first()) }
    var conditionGrade by remember { mutableStateOf(DeviceGrade.A) }
    var baseValueText by remember { mutableStateOf(selectedSpec.baseBuybackPrice.toLong().toString()) }
    var ageBracket by remember { mutableStateOf("6-12 Months (-10%)") }

    var screenOk by remember { mutableStateOf(true) }
    var bodyOk by remember { mutableStateOf(true) }
    var cameraOk by remember { mutableStateOf(true) }
    var batteryOk by remember { mutableStateOf(true) }
    var hasBox by remember { mutableStateOf(true) }
    var hasCharger by remember { mutableStateOf(true) }
    var hasBill by remember { mutableStateOf(false) }

    var selectedPricingMode by remember { mutableStateOf(CashifySourceMode.AUTO_SYNC) }
    var overrideLocked by remember { mutableStateOf(true) }
    var adminOverrideText by remember { mutableStateOf("") }
    var adminFloorText by remember { mutableStateOf("") }
    var manualWebViewQuote by remember { mutableStateOf<BuybackQuote?>(null) }
    var showCashifyBrowser by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }

    if (showScanner) {
        ImeiScannerDialog(
            title = "Scan IMEI for Base Value",
            onImeiScanned = { scanned ->
                showScanner = false
                imei = scanned
                val found = TacCatalog.lookupByImei(scanned, tacSpecs)
                if (found != null) {
                    selectedSpec = found
                    baseValueText = found.baseBuybackPrice.toLong().toString()
                    manualWebViewQuote = null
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
    val checklist = BuybackDeductionChecklist(
        screenOk = screenOk,
        bodyOk = bodyOk,
        cameraOk = cameraOk,
        batteryOk = batteryOk,
        hasBox = hasBox,
        hasCharger = hasCharger,
        hasBill = hasBill
    )
    val internalOfferAmount = CashifySyncEngine.calculateInternalOffer(baseVal, ageFactor, conditionGrade, checklist)
    val defaultFloor = CashifySyncEngine.recommendedAdminFloorPrice(internalOfferAmount, selectedSpec.typicalRetailPrice)
    val effectiveFloorPrice = adminFloorText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: defaultFloor

    val cacheKey = CashifySyncEngine.cacheKey(selectedSpec.brand, selectedSpec.model, selectedSpec.storage, conditionGrade)
    val cachedRate = remember(cashifyRates, cacheKey) {
        cashifyRates.firstOrNull { it.id == cacheKey }
    }
    val activeCashifyRateAmount: Double? = when {
        selectedPricingMode == CashifySourceMode.MANUAL_WEBVIEW && manualWebViewQuote?.cashifyRateAmount != null ->
            manualWebViewQuote?.cashifyRateAmount
        cachedRate != null && cachedRate.rateAmount > 0.0 -> cachedRate.rateAmount
        else -> manualWebViewQuote?.cashifyRateAmount
    }
    val activeCashifySourceMode = when {
        selectedPricingMode == CashifySourceMode.MANUAL_WEBVIEW && manualWebViewQuote?.cashifyRateAmount != null ->
            CashifySourceMode.MANUAL_WEBVIEW
        cachedRate != null && cachedRate.rateAmount > 0.0 -> cachedRate.sourceMode
        manualWebViewQuote?.cashifyRateAmount != null -> CashifySourceMode.MANUAL_WEBVIEW
        else -> CashifySourceMode.UNAVAILABLE
    }
    val freshnessLabel = CashifySyncEngine.formatFreshnessLabel(cachedRate)
    val variance = CashifySyncEngine.computeVariance(internalOfferAmount, activeCashifyRateAmount)
    val finalOfferAmount = if (isAdminOrOwner && !overrideLocked && (adminOverrideText.toDoubleOrNull() ?: 0.0) > 0.0) {
        adminOverrideText.toDouble()
    } else if (selectedPricingMode == CashifySourceMode.MANUAL_WEBVIEW && (activeCashifyRateAmount ?: 0.0) > 0.0 && !overrideLocked) {
        activeCashifyRateAmount!!
    } else {
        internalOfferAmount
    }
    val pricingRuleId = "MK-RULE-${conditionGrade.uppercase().replace(" ", "")}-V1"

    if (showCashifyBrowser) {
        CashifyBrowserModal(
            initialUrl = cachedRate?.quoteReferenceUrl?.takeIf { CashifySyncEngine.isAllowedCashifyUrl(it) }
                ?: CashifySyncEngine.buildCashifyUrl(selectedSpec.brand, selectedSpec.model),
            deviceLabel = "${selectedSpec.brand} ${selectedSpec.model}",
            onQuoteCaptured = { capturedAmt, refUrl ->
                showCashifyBrowser = false
                selectedPricingMode = CashifySourceMode.MANUAL_WEBVIEW
                vm.captureWebViewCashifyQuote(
                    spec = selectedSpec,
                    imei = imei,
                    grade = conditionGrade,
                    checklist = checklist,
                    internalOffer = internalOfferAmount,
                    adminFloor = effectiveFloorPrice,
                    capturedAmount = capturedAmt,
                    referenceUrl = refUrl
                ) { savedQuote ->
                    manualWebViewQuote = savedQuote
                }
            },
            onDismiss = { showCashifyBrowser = false }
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
                Text("M K COMMUNICATION • Dual-Mode Pricing", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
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
                            baseValueText = found.baseBuybackPrice.toLong().toString()
                            manualWebViewQuote = null
                        }
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField(
                        label = "Grade",
                        selected = conditionGrade,
                        options = DeviceGrade.ALL,
                        onSelected = { conditionGrade = it },
                        modifier = Modifier.weight(0.9f)
                    )
                    OutlinedTextField(
                        value = baseValueText,
                        onValueChange = { baseValueText = it.filter { c -> c.isDigit() } },
                        label = { Text("Base Value (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1.1f)
                    )
                }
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

        // Side-by-Side Dual-Mode Buyback Comparison Card
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Dual-Mode Rate Comparison", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (variance != null) {
                        val isHigher = variance.deltaAmount >= 0
                        Surface(
                            color = (if (isHigher) MobiColors.TealAccent else MobiColors.AmberWarning).copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                variance.badgeText,
                                color = if (isHigher) MobiColors.TealAccent else MobiColors.AmberWarning,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                // Side-by-side Internal Offer vs Cashify Market Rate
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Internal Offer", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            Text(
                                Formatters.currency(finalOfferAmount),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MobiColors.IndigoPrimary
                            )
                            Text("Rule: $pricingRuleId", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            Text(
                                "Floor: ${Formatters.currency(effectiveFloorPrice)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.EmeraldSuccess,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Cashify Rate", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            Text(
                                if (activeCashifyRateAmount != null) Formatters.currency(activeCashifyRateAmount) else "Unavailable",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (activeCashifyRateAmount != null) MobiColors.TealAccent else MobiColors.TextMuted
                            )
                            Text("Mode: $activeCashifySourceMode", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            Text(
                                freshnessLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (freshnessLabel.startsWith("STALE") || freshnessLabel == "Unavailable") MobiColors.RoseDanger else MobiColors.TealAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                // Pricing Mode Toggle & Sync / Embedded WebView Actions
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedPricingMode == CashifySourceMode.AUTO_SYNC,
                        onClick = { selectedPricingMode = CashifySourceMode.AUTO_SYNC },
                        label = { Text("Auto-Synced Rate") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = selectedPricingMode == CashifySourceMode.MANUAL_WEBVIEW,
                        onClick = { selectedPricingMode = CashifySourceMode.MANUAL_WEBVIEW },
                        label = { Text("Manual WebView") },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = !isSyncingCashify,
                        onClick = { vm.refreshCashifyRate(selectedSpec, conditionGrade, baseVal) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isSyncingCashify) "Syncing..." else "Sync Rate")
                    }
                    Button(
                        onClick = { showCashifyBrowser = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MobiColors.TealAccent),
                        modifier = Modifier.weight(1.2f)
                    ) {
                        Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Open Cashify In-App", maxLines = 1)
                    }
                }

                // Admin-Only Guardrail Override Lock
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            if (overrideLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = if (overrideLocked) MobiColors.AmberWarning else MobiColors.EmeraldSuccess
                        )
                        Text(
                            if (isAdminOrOwner) "Admin Guardrail Lock" else "Pricing Guardrails Locked (Admin Only)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (isAdminOrOwner) {
                        Switch(checked = !overrideLocked, onCheckedChange = { overrideLocked = !it })
                    }
                }
                if (isAdminOrOwner && !overrideLocked) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = adminOverrideText,
                            onValueChange = { adminOverrideText = it.filter { c -> c.isDigit() } },
                            label = { Text("Override Offer (₹)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = adminFloorText,
                            onValueChange = { adminFloorText = it.filter { c -> c.isDigit() } },
                            label = { Text("Min Resale Floor (₹)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val now = System.currentTimeMillis()
                            val quoteToLog = (manualWebViewQuote ?: BuybackQuote()).copy(
                                imei = imei,
                                brand = selectedSpec.brand,
                                model = selectedSpec.model,
                                ram = selectedSpec.ram,
                                storage = selectedSpec.storage,
                                conditionGrade = conditionGrade,
                                deductionChecklist = checklist,
                                internalOfferAmount = finalOfferAmount,
                                internalPricingRuleId = pricingRuleId,
                                adminFloorMinSellingPrice = effectiveFloorPrice,
                                cashifyRateAmount = activeCashifyRateAmount,
                                cashifySourceMode = activeCashifySourceMode,
                                cashifySyncedAt = cachedRate?.fetchedAt ?: now,
                                cashifySyncedAtIso = CashifySyncEngine.formatIsoTimestamp(cachedRate?.fetchedAt ?: now),
                                cashifyQuoteReferenceUrl = cachedRate?.quoteReferenceUrl ?: CashifySyncEngine.CASHIFY_BASE_URL,
                                selectedMode = selectedPricingMode,
                                adminOverrideAmount = adminOverrideText.toDoubleOrNull(),
                                overrideLocked = overrideLocked,
                                capturedByUserId = currentUser?.id.orEmpty(),
                                createdAt = now
                            )
                            vm.saveBuybackQuoteAudit(quoteToLog) { saved ->
                                vm.setBuybackHandoff(selectedSpec, finalOfferAmount, effectiveFloorPrice, saved)
                                onProceedToBuyPhone()
                            }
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
                                "Grade=$conditionGrade, Age=$ageBracket, Box=$hasBox, Charger=$hasCharger, " +
                                "Issues=[ScreenOK=$screenOk, BodyOK=$bodyOk, CameraOK=$cameraOk, BatteryOK=$batteryOk], " +
                                "Cashify=$activeCashifyRateAmount"
                            vm.askGeminiBuyback(
                                modelSummary = summary,
                                estimatedOffer = finalOfferAmount,
                                typicalRetail = selectedSpec.typicalRetailPrice
                            )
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
