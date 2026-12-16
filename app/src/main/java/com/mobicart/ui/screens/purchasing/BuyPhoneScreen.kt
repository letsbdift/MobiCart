package com.mobicart.ui.screens.purchasing

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mobicart.data.model.*
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.components.ImeiScannerDialog
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import kotlinx.coroutines.launch

@Composable
fun BuyPhoneScreen(
    vm: MobiCartViewModel,
    onPurchased: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val tacSpecs by vm.tacSpecs.collectAsState()
    val buybackDraft by vm.buybackDraft.collectAsState()
    val buybackOffer by vm.buybackSuggestedOffer.collectAsState()

    var imei by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf(buybackDraft?.brand ?: TacCatalog.brands.first()) }
    var model by remember { mutableStateOf(buybackDraft?.model ?: "") }
    var ram by remember { mutableStateOf(buybackDraft?.ram ?: "8 GB") }
    var storage by remember { mutableStateOf(buybackDraft?.storage ?: "128 GB") }
    var color by remember { mutableStateOf(buybackDraft?.color ?: "Black") }
    var grade by remember { mutableStateOf(DeviceGrade.A) }

    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var customerAddress by remember { mutableStateOf("") }
    var kycDocType by remember { mutableStateOf("Aadhaar") }
    var kycDocNumber by remember { mutableStateOf("") }
    var kycComplete by remember { mutableStateOf(true) }

    var hasBox by remember { mutableStateOf(false) }
    var hasCharger by remember { mutableStateOf(false) }
    var hasBill by remember { mutableStateOf(false) }

    var buyPriceText by remember { mutableStateOf(buybackOffer?.toLong()?.toString() ?: "") }
    var targetSellText by remember {
        mutableStateOf(buybackDraft?.typicalRetailPrice?.takeIf { it > 0 }?.toLong()?.toString() ?: "")
    }
    var paymentMode by remember { mutableStateOf(PaymentMode.UPI) }
    var paymentStatus by remember { mutableStateOf(PaymentStatus.PAID) }
    var paidAmountText by remember { mutableStateOf("") }

    var runDiagPassed by remember { mutableStateOf(true) }
    var batteryHealth by remember { mutableStateOf("90") }
    var notes by remember { mutableStateOf("") }

    var devicePhotoUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var kycPhotoUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var isCompressing by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var tacAutoFillMsg by remember { mutableStateOf<String?>(null) }

    fun applyImeiLookup(scanned: String) {
        imei = scanned
        val match = TacCatalog.lookupByImei(scanned, tacSpecs)
        if (match != null) {
            brand = match.brand
            model = match.model
            ram = match.ram
            storage = match.storage
            color = match.color
            if (buyPriceText.isBlank() && match.baseBuybackPrice > 0) {
                buyPriceText = match.baseBuybackPrice.toLong().toString()
            }
            if (targetSellText.isBlank() && match.typicalRetailPrice > 0) {
                targetSellText = match.typicalRetailPrice.toLong().toString()
            }
            tacAutoFillMsg = "TAC ${match.tac}: Auto-filled ${match.brand} ${match.model}"
        } else {
            tacAutoFillMsg = "TAC not in catalog — use dropdowns below"
        }
    }

    val devicePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isCompressing = true
            scope.launch {
                vm.compressAndUploadImage(uri, "devices", imei.ifBlank { "phone" })
                    .onSuccess { url -> devicePhotoUrls = devicePhotoUrls + url }
                    .onFailure { vm.showMessage("Photo compression/upload failed: ${it.message}") }
                isCompressing = false
            }
        }
    }

    val kycPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            isCompressing = true
            scope.launch {
                vm.compressAndUploadImage(uri, "kyc", imei.ifBlank { "kyc" })
                    .onSuccess { url -> kycPhotoUrls = kycPhotoUrls + url }
                    .onFailure { vm.showMessage("KYC photo failed: ${it.message}") }
                isCompressing = false
            }
        }
    }

    if (showScanner) {
        ImeiScannerDialog(
            onImeiScanned = { scanned ->
                showScanner = false
                applyImeiLookup(scanned)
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
        Text("Buy Phone (Customer Intake)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // IMEI & TAC Auto-Fill
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Device IMEI & Specs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = imei,
                    onValueChange = {
                        val clean = it.filter { c -> c.isDigit() }.take(15)
                        if (clean.length >= 8) applyImeiLookup(clean) else imei = clean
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
                if (tacAutoFillMsg != null) {
                    Text(tacAutoFillMsg!!, style = MaterialTheme.typography.labelSmall, color = MobiColors.TealAccent)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Brand", brand, TacCatalog.brands, { brand = it }, Modifier.weight(1f))
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model *") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("RAM", ram, TacCatalog.ramOptions, { ram = it }, Modifier.weight(1f))
                    DropdownField("Storage", storage, TacCatalog.storageOptions, { storage = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Color", color, TacCatalog.colorOptions, { color = it }, Modifier.weight(1f))
                    DropdownField("Grade", grade, DeviceGrade.ALL, { grade = it }, Modifier.weight(1f))
                }
            }
        }

        // Customer & KYC
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("2. Customer & KYC Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Customer Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it },
                    label = { Text("Phone Number *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customerAddress,
                    onValueChange = { customerAddress = it },
                    label = { Text("Address") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("ID Type", kycDocType, listOf("Aadhaar", "PAN", "Driving License", "Voter ID"), { kycDocType = it }, Modifier.weight(1f))
                    OutlinedTextField(
                        value = kycDocNumber,
                        onValueChange = { kycDocNumber = it },
                        label = { Text("ID Number") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = kycComplete, onCheckedChange = { kycComplete = it })
                    Text("KYC Verification Complete", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Photos (Native ~150-200 KB compression)
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("3. Phone & KYC Photos (Auto-Compressed ~150-200 KB)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (isCompressing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = { devicePhotoPicker.launch("image/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Phone (${devicePhotoUrls.size})")
                    }
                    OutlinedButton(
                        onClick = { kycPhotoPicker.launch("image/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Badge, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("KYC (${kycPhotoUrls.size})")
                    }
                }
                if (devicePhotoUrls.isNotEmpty() || kycPhotoUrls.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(devicePhotoUrls + kycPhotoUrls) { url ->
                            AsyncImage(
                                model = url,
                                contentDescription = "Captured photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        }
                    }
                }
            }
        }

        // Accessories, Quick Check & Pricing
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("4. Pricing, Accessories & Payment", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                        Text("Bill", style = MaterialTheme.typography.bodySmall)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = buyPriceText,
                        onValueChange = { buyPriceText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Buy Price (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = targetSellText,
                        onValueChange = { targetSellText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Target Sell (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Pay Mode", paymentMode, PaymentMode.ALL, { paymentMode = it }, Modifier.weight(1f))
                    DropdownField("Status", paymentStatus, PaymentStatus.ALL, { paymentStatus = it }, Modifier.weight(1f))
                }

                if (paymentStatus == PaymentStatus.PARTIAL) {
                    OutlinedTextField(
                        value = paidAmountText,
                        onValueChange = { paidAmountText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Paid Now (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = runDiagPassed, onCheckedChange = { runDiagPassed = it })
                    Text("Initial Check Passed (Ready to Sell)", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        value = batteryHealth,
                        onValueChange = { batteryHealth = it.filter { c -> c.isDigit() }.take(3) },
                        label = { Text("Bat %") },
                        singleLine = true,
                        modifier = Modifier.width(80.dp)
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Condition / Intake Notes") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Button(
            onClick = {
                val buyPrice = buyPriceText.toDoubleOrNull() ?: 0.0
                if (imei.length < 8 || model.isBlank() || customerName.isBlank() || buyPrice <= 0.0) {
                    vm.showMessage("Please fill IMEI, Model, Customer Name, and Buy Price.")
                    return@Button
                }
                val paidNow = when (paymentStatus) {
                    PaymentStatus.PAID -> buyPrice
                    PaymentStatus.DUE -> 0.0
                    else -> paidAmountText.toDoubleOrNull() ?: 0.0
                }
                val targetSell = targetSellText.toDoubleOrNull() ?: (buyPrice * 1.22)
                val device = PhoneDevice(
                    branchId = vm.activeWriteBranchId(),
                    imei = imei,
                    brand = brand,
                    model = model,
                    ram = ram,
                    storage = storage,
                    color = color,
                    grade = grade,
                    status = if (runDiagPassed) DeviceStatus.IN_STOCK else DeviceStatus.IN_REPAIR,
                    readyToSell = runDiagPassed,
                    sourceType = "Customer",
                    customerName = customerName,
                    customerPhone = customerPhone,
                    customerAddress = customerAddress,
                    kycDocType = kycDocType,
                    kycDocNumber = kycDocNumber,
                    kycComplete = kycComplete,
                    kycImageUrls = kycPhotoUrls,
                    devicePhotoUrls = devicePhotoUrls,
                    hasBox = hasBox,
                    hasCharger = hasCharger,
                    hasBill = hasBill,
                    buyPrice = buyPrice,
                    targetSellPrice = targetSell,
                    paymentMode = paymentMode,
                    paymentStatus = paymentStatus,
                    paidAmount = paidNow,
                    diagnosticPassed = runDiagPassed,
                    diagnosticReport = DiagnosticReport(
                        batteryHealthPercent = batteryHealth.toIntOrNull() ?: 90,
                        notes = notes
                    ),
                    notes = notes
                )
                vm.submitCustomerPurchase(device) { onPurchased() }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Save Customer Purchase")
        }
        Spacer(Modifier.height(16.dp))
    }
}
