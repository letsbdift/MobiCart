package com.mobicart.ui.screens.purchasing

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
import com.mobicart.ui.components.GradeBadge
import com.mobicart.ui.components.ImeiScannerDialog
import com.mobicart.ui.components.ReusableDateField
import com.mobicart.ui.components.ReusableDateTimeField
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters

@Composable
fun DealerBuyScreen(
    vm: MobiCartViewModel,
    onCompleted: () -> Unit
) {
    val dealers by vm.dealers.collectAsState()
    val tacSpecs by vm.tacSpecs.collectAsState()

    var selectedDealerId by remember(dealers) { mutableStateOf(dealers.firstOrNull()?.id.orEmpty()) }
    val selectedDealer = dealers.firstOrNull { it.id == selectedDealerId } ?: dealers.firstOrNull()

    var batchDevices by remember { mutableStateOf<List<PhoneDevice>>(emptyList()) }
    var currentImei by remember { mutableStateOf("") }
    var currentBrand by remember { mutableStateOf(TacCatalog.brands.first()) }
    var currentModel by remember { mutableStateOf("") }
    var currentRam by remember { mutableStateOf("8 GB") }
    var currentStorage by remember { mutableStateOf("128 GB") }
    var currentColor by remember { mutableStateOf("Black") }
    var currentGrade by remember { mutableStateOf(DeviceGrade.A) }
    var currentBuyPrice by remember { mutableStateOf("") }
    var currentSellPrice by remember { mutableStateOf("") }
    var currentReadyNow by remember { mutableStateOf(true) }

    var paidNowText by remember { mutableStateOf("") }
    var paymentMode by remember { mutableStateOf(PaymentMode.BANK) }
    var dueDaysText by remember { mutableStateOf("7") }
    var transactionDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var followUpAt by remember { mutableStateOf<Long?>(null) }
    val activeRole by vm.activeRole.collectAsState()
    val canPickCustomDate = activeRole.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.CREATE) ||
        activeRole.hasModulePermission(AppModuleKey.DEALER_BUY, PermissionAction.EDIT) ||
        activeRole.calendarPermissions.allows(CalendarPermissionAction.CUSTOM_TXN_DATE)
    val canCreateReminder = activeRole.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER)
    var showScanner by remember { mutableStateOf(false) }

    fun applyImei(scanned: String) {
        currentImei = scanned
        val match = TacCatalog.lookupByImei(scanned, tacSpecs)
        if (match != null) {
            currentBrand = match.brand
            currentModel = match.model
            currentRam = match.ram
            currentStorage = match.storage
            currentColor = match.color
            if (currentBuyPrice.isBlank() && match.baseBuybackPrice > 0) {
                currentBuyPrice = match.baseBuybackPrice.toLong().toString()
            }
            if (currentSellPrice.isBlank() && match.typicalRetailPrice > 0) {
                currentSellPrice = match.typicalRetailPrice.toLong().toString()
            }
        }
    }

    if (showScanner) {
        ImeiScannerDialog(
            title = "Scan Dealer Lot IMEI",
            onImeiScanned = {
                showScanner = false
                applyImei(it)
            },
            onDismiss = { showScanner = false }
        )
    }

    val batchTotal = batchDevices.sumOf { it.buyPrice }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Dealer Buy (Bulk / B2B Purchase)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        if (dealers.isEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(
                    "No dealers registered yet. Add a dealer in Dealers & Ledger first.",
                    modifier = Modifier.padding(12.dp)
                )
            }
        } else {
            DropdownField(
                label = "Select Registered Dealer",
                selected = selectedDealer?.shopName ?: "",
                options = dealers.map { it.shopName },
                onSelected = { name ->
                    dealers.firstOrNull { it.shopName == name }?.let { selectedDealerId = it.id }
                }
            )
            selectedDealer?.let { d ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = if (d.isVerifiedDealer) MobiColors.EmeraldSuccess.copy(alpha = 0.12f) else MobiColors.AmberWarning.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (d.isVerifiedDealer) "B2B Verified Dealer (${d.verificationCode.ifBlank { d.gstin }})"
                            else "Pending Dealer Verification • GSTIN: ${d.gstin.ifBlank { "Not set" }}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (d.isVerifiedDealer) MobiColors.EmeraldSuccess else MobiColors.AmberWarning
                        )
                        if (!d.isVerifiedDealer) {
                            TextButton(onClick = { vm.verifyDealer(d) }) {
                                Text("Verify Now")
                            }
                        }
                    }
                }
            }
        }

        // Add Item to Batch Card
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Scan / Add Device to Batch", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = currentImei,
                    onValueChange = {
                        val clean = it.filter { c -> c.isDigit() }.take(15)
                        if (clean.length >= 8) applyImei(clean) else currentImei = clean
                    },
                    label = { Text("15-Digit IMEI *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = { showScanner = true }) {
                            Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan IMEI", tint = MobiColors.IndigoPrimary)
                        }
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Brand", currentBrand, TacCatalog.brands, { currentBrand = it }, Modifier.weight(1f))
                    OutlinedTextField(
                        value = currentModel,
                        onValueChange = { currentModel = it },
                        label = { Text("Model *") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Storage", currentStorage, TacCatalog.storageOptions, { currentStorage = it }, Modifier.weight(1f))
                    DropdownField("Grade", currentGrade, DeviceGrade.ALL, { currentGrade = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentBuyPrice,
                        onValueChange = { currentBuyPrice = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Buy Price (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = currentSellPrice,
                        onValueChange = { currentSellPrice = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Target Sell (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = currentReadyNow, onCheckedChange = { currentReadyNow = it })
                    Text(
                        if (currentReadyNow) "Ready to Sell Immediately" else "Needs Repair / Refurb (Routes to Pipeline Value)",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Button(
                    onClick = {
                        val buy = currentBuyPrice.toDoubleOrNull() ?: 0.0
                        if (currentImei.length < 8 || currentModel.isBlank() || buy <= 0.0) {
                            vm.showMessage("Enter IMEI, Model, and Buy Price.")
                            return@Button
                        }
                        val sell = currentSellPrice.toDoubleOrNull() ?: (buy * 1.2)
                        val isReady = currentReadyNow && currentGrade == DeviceGrade.A
                        val item = PhoneDevice(
                            imei = currentImei,
                            brand = currentBrand,
                            model = currentModel,
                            ram = currentRam,
                            storage = currentStorage,
                            color = currentColor,
                            grade = currentGrade,
                            status = if (isReady) DeviceStatus.IN_STOCK else DeviceStatus.IN_REPAIR,
                            readyToSell = isReady,
                            buyPrice = buy,
                            targetSellPrice = sell,
                            inventoryTags = if (selectedDealer?.isVerifiedDealer == true) {
                                listOf("B2B Verified Lot", "Dealer Liquidation")
                            } else {
                                listOf("Dealer Liquidation")
                            },
                            diagnosticPassed = isReady
                        )
                        batchDevices = batchDevices + item
                        currentImei = ""
                        currentModel = ""
                        currentBuyPrice = ""
                        currentSellPrice = ""
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Unit to Batch")
                }
            }
        }

        // Batch List
        if (batchDevices.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Batch Units (${batchDevices.size})", fontWeight = FontWeight.Bold)
                        Text("Total: ${Formatters.currency(batchTotal)}", fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                    }
                    HorizontalDivider()
                    batchDevices.forEachIndexed { idx, d ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("${idx + 1}. ${d.brand} ${d.model} (${d.storage})", fontWeight = FontWeight.SemiBold)
                                Text("IMEI: ${d.imei}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            }
                            GradeBadge(d.grade)
                            Spacer(Modifier.width(8.dp))
                            Text(Formatters.currency(d.buyPrice), fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { batchDevices = batchDevices.toMutableList().also { it.removeAt(idx) } }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MobiColors.RoseDanger)
                            }
                        }
                    }

                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = paidNowText,
                            onValueChange = { paidNowText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Paid Now (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        DropdownField("Mode", paymentMode, PaymentMode.ALL, { paymentMode = it }, Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = dueDaysText,
                        onValueChange = { dueDaysText = it.filter { c -> c.isDigit() } },
                        label = { Text("Credit Due Days (if balance remaining)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    ReusableDateField(
                        label = "Transaction Date",
                        millis = transactionDate,
                        enabled = canPickCustomDate,
                        onDateSelected = { transactionDate = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (canCreateReminder) {
                        ReusableDateTimeField(
                            label = "Schedule Dealer Reminder (Opt)",
                            millis = followUpAt,
                            onDateTimeSelected = { followUpAt = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Button(
                        enabled = selectedDealer != null,
                        onClick = {
                            val d = selectedDealer ?: return@Button
                            val paid = paidNowText.toDoubleOrNull() ?: 0.0
                            val days = dueDaysText.toIntOrNull() ?: 7
                            vm.submitDealerBulkBuy(d, batchDevices, paid, paymentMode, days, transactionDate, followUpAt) {
                                onCompleted()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Icon(Icons.Default.DoneAll, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Confirm Bulk Purchase & Update Ledger")
                    }
                }
            }
        }
    }
}
