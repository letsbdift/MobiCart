package com.mobicart.ui.screens.sales

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.SubcomposeAsyncImage
import com.mobicart.data.model.*
import com.mobicart.ui.components.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.Formatters
import kotlinx.coroutines.launch

@Composable
fun SellPhoneScreen(
    vm: MobiCartViewModel,
    preselectedDeviceId: String?,
    onRequestPin: (() -> Unit) -> Unit,
    preselectedSaleChannel: String? = null,
    onOpenSold: () -> Unit = {}
) {
    val context = LocalContext.current
    val devices by vm.devices.collectAsState()
    val dealers by vm.dealers.collectAsState()
    val branches by vm.branches.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()

    val sellable = remember(devices) {
        devices.filter { it.status == DeviceStatus.IN_STOCK || it.status == DeviceStatus.RESERVED }
    }

    var selectedDeviceId by remember {
        mutableStateOf(
            preselectedDeviceId?.takeIf { id -> sellable.any { it.id == id } }
                ?: sellable.firstOrNull()?.id.orEmpty()
        )
    }
    LaunchedEffect(sellable, preselectedDeviceId) {
        if (preselectedDeviceId != null && sellable.any { it.id == preselectedDeviceId }) {
            selectedDeviceId = preselectedDeviceId
        } else if (sellable.none { it.id == selectedDeviceId }) {
            selectedDeviceId = sellable.firstOrNull()?.id.orEmpty()
        }
    }
    val selectedDevice = sellable.firstOrNull { it.id == selectedDeviceId }

    var saleChannel by remember(preselectedSaleChannel) {
        mutableStateOf(if (preselectedSaleChannel == "Dealer") "Dealer" else "Customer")
    }
    var selectedLotDeviceIds by remember {
        mutableStateOf(
            preselectedDeviceId?.takeIf { id -> sellable.any { it.id == id } }?.let { setOf(it) } ?: emptySet()
        )
    }
    var lotUnitPrices by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var lotSearch by remember { mutableStateOf("") }
    LaunchedEffect(sellable) {
        val validIds = sellable.map { it.id }.toSet()
        val filtered = selectedLotDeviceIds.filter { it in validIds }.toSet()
        if (filtered.size != selectedLotDeviceIds.size) {
            selectedLotDeviceIds = filtered
        }
    }
    fun defaultLotPriceText(dev: PhoneDevice): String {
        val base = dev.targetSellPrice.takeIf { it > 0.0 } ?: dev.minSellingPrice.takeIf { it > 0.0 } ?: 0.0
        return if (base > 0.0) base.toLong().toString() else ""
    }
    fun lotUnitPrice(dev: PhoneDevice): Double {
        return lotUnitPrices[dev.id]?.toDoubleOrNull()
            ?: dev.targetSellPrice.takeIf { it > 0.0 }
            ?: dev.minSellingPrice.takeIf { it > 0.0 }
            ?: 0.0
    }
    val selectedLotDevices = remember(sellable, selectedLotDeviceIds) {
        sellable.filter { it.id in selectedLotDeviceIds }
    }

    var selectedDealerId by remember(dealers) { mutableStateOf(dealers.firstOrNull()?.id.orEmpty()) }
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var sellPriceText by remember(selectedDeviceId) {
        mutableStateOf(selectedDevice?.targetSellPrice?.takeIf { it > 0 }?.toLong()?.toString() ?: "")
    }
    var discountText by remember { mutableStateOf("0") }
    var warrantyDaysText by remember(selectedDeviceId, shopConfig) {
        mutableStateOf((selectedDevice?.warrantyDays ?: shopConfig.defaultWarrantyDays).toString())
    }
    @Suppress("USELESS_ELVIS")
    var gstText by remember(shopConfig.id, shopConfig.gstin) { mutableStateOf((shopConfig.gstin as String?) ?: "") }

    var paymentMode by remember { mutableStateOf(PaymentMode.UPI) }
    var cashSplitText by remember { mutableStateOf("") }
    var upiSplitText by remember { mutableStateOf("") }
    var paidNowText by remember { mutableStateOf("") }
    var advanceMode by remember { mutableStateOf(PaymentMode.CASH) }
    var dueDaysText by remember { mutableStateOf("7") }
    var sellingDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var followUpAt by remember { mutableStateOf<Long?>(null) }
    var remindMissingAccessory by remember { mutableStateOf(false) }
    var missingAccessoryNote by remember { mutableStateOf("") }
    var missingAccessoryAt by remember { mutableStateOf<Long?>(System.currentTimeMillis() + 86_400_000L) }
    var remindPartialPayment by remember { mutableStateOf(false) }
    var partialPaymentNote by remember { mutableStateOf("") }
    var partialPaymentAt by remember { mutableStateOf<Long?>(System.currentTimeMillis() + 86_400_000L) }
    val activeRole by vm.activeRole.collectAsState()
    val canPickCustomDate = activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.CREATE) ||
        activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.EDIT) ||
        activeRole.calendarPermissions.allows(CalendarPermissionAction.CUSTOM_TXN_DATE)
    val canCreateReminder = activeRole.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER) ||
        activeRole.hasModulePermission(AppModuleKey.SELL_PHONE, PermissionAction.CREATE)
    var showScanner by remember { mutableStateOf(false) }
    var completedSale by remember { mutableStateOf<Pair<Transaction, PhoneDevice>?>(null) }
    var previewPdf by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    val scope = rememberCoroutineScope()
    var salePhotoUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var saleDocumentUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var isUploadingSaleFiles by remember { mutableStateOf(false) }
    var tempSaleCameraUri by rememberSaveable { mutableStateOf<String?>(null) }

    val saleCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = tempSaleCameraUri?.let { Uri.parse(it) }
        if (success && uri != null) {
            isUploadingSaleFiles = true
            scope.launch {
                vm.compressAndUploadImage(uri, "sales", selectedDevice?.imei?.ifBlank { "sale" } ?: "sale")
                    .onSuccess { url ->
                        salePhotoUrls = salePhotoUrls + url
                        vm.showMessage("Sale photo saved to Firebase Storage")
                    }
                    .onFailure { vm.showMessage("Photo upload failed: ${it.message}") }
                isUploadingSaleFiles = false
            }
        }
    }

    val saleCameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempCameraPhotoUri(context, "sale")
            tempSaleCameraUri = uri.toString()
            saleCameraLauncher.launch(uri)
        } else {
            vm.showMessage("Camera permission needed for handover photo.")
        }
    }

    fun launchSaleCamera() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            val uri = createTempCameraPhotoUri(context, "sale")
            tempSaleCameraUri = uri.toString()
            saleCameraLauncher.launch(uri)
        } else {
            saleCameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val saleGalleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isUploadingSaleFiles = true
            scope.launch {
                var added = 0
                for (uri in uris) {
                    vm.compressAndUploadImage(uri, "sales", selectedDevice?.imei?.ifBlank { "sale" } ?: "sale")
                        .onSuccess { url ->
                            salePhotoUrls = salePhotoUrls + url
                            added++
                        }
                }
                isUploadingSaleFiles = false
                if (added > 0) vm.showMessage("Saved $added sale photo(s) to Firebase Storage")
            }
        }
    }

    val saleDocumentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isUploadingSaleFiles = true
            scope.launch {
                var added = 0
                for (uri in uris) {
                    vm.uploadDocumentUri(uri, "sale_documents", selectedDevice?.imei?.ifBlank { "sale_doc" } ?: "sale_doc")
                        .onSuccess { url ->
                            saleDocumentUrls = saleDocumentUrls + url
                            added++
                        }
                }
                isUploadingSaleFiles = false
                if (added > 0) vm.showMessage("Saved $added document(s) to Firebase Storage")
            }
        }
    }

    previewPdf?.let { (uri, title) ->
        PdfPreviewDialog(pdfUri = uri, title = title, onDismiss = { previewPdf = null })
    }

    if (showScanner) {
        ImeiScannerDialog(
            title = if (saleChannel == "Dealer") "Scan IMEI to Add to B2B Lot" else "Scan Phone IMEI to Sell",
            onImeiScanned = { scanned ->
                showScanner = false
                val match = sellable.firstOrNull { it.imei == scanned }
                if (match != null) {
                    selectedDeviceId = match.id
                    if (saleChannel == "Dealer") {
                        val added = match.id !in selectedLotDeviceIds
                        selectedLotDeviceIds = selectedLotDeviceIds + match.id
                        if (lotUnitPrices[match.id] == null) {
                            lotUnitPrices = lotUnitPrices + (match.id to defaultLotPriceText(match))
                        }
                        vm.showMessage(
                            if (added) "Added ${match.displayTitle()} to B2B lot (${selectedLotDeviceIds.size} selected)"
                            else "${match.displayTitle()} is already in the B2B lot"
                        )
                    } else {
                        vm.showMessage("Loaded ${match.displayTitle()}")
                    }
                } else {
                    vm.showMessage("No in-stock phone found with IMEI $scanned")
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    completedSale?.let { (txn, dev) ->
        val branch = branches.firstOrNull { it.id == txn.branchId }
        AlertDialog(
            onDismissRequest = { completedSale = null },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MobiColors.EmeraldSuccess) },
            title = { Text(if (txn.itemCount > 1) "B2B Lot Sale Complete!" else "Sale Complete!", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Invoice: ${txn.invoiceNumber}", fontWeight = FontWeight.SemiBold)
                    if (txn.itemCount > 1) {
                        Text("Lot: ${txn.itemTitle} (${txn.itemCount} phones)")
                        if (txn.imei.isNotBlank()) {
                            Text("IMEIs: ${txn.imei.replace(",", ", ")}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                        }
                    } else {
                        Text("Device: ${txn.itemTitle} (${dev.ram}/${dev.storage})")
                    }
                    Text("${if (txn.itemCount > 1) "Dealer" else "Customer"}: ${txn.partyName} (${txn.partyPhone})")
                    Text("Selling Price: ${Formatters.currency(txn.amount)} | Warranty: ${txn.warrantyDays} days")
                    if (!isSeller && isPinUnlocked) {
                        Text("Net Profit: ${Formatters.currency(txn.profit)}", color = MobiColors.EmeraldSuccess, fontWeight = FontWeight.Bold)
                    }
                    HorizontalDivider()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, branch, isThermal80mm = true)
                                    .onSuccess { uri -> DocumentExporter.printPdfUri(context, uri, "Invoice_${txn.invoiceNumber}_80mm") }
                            }
                        ) { Text("Print 80mm") }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, branch, isThermal80mm = false)
                                    .onSuccess { uri -> DocumentExporter.printPdfUri(context, uri, "Invoice_${txn.invoiceNumber}_A4") }
                            }
                        ) { Text("Print A4") }
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, branch, isThermal80mm = false)
                                .onSuccess { uri -> previewPdf = uri to "Invoice ${txn.invoiceNumber}" }
                        }
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("View & Share Invoice PDF")
                    }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val text = DocumentExporter.buildSaleBillWhatsAppText(txn, dev, shopConfig)
                            DocumentExporter.shareText(context, text, "Share Bill on WhatsApp")
                        }
                    ) {
                        Text("Share Bill on WhatsApp")
                    }
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            completedSale = null
                            onOpenSold()
                        }
                    ) {
                        Text("View in Sold Register")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { completedSale = null }) { Text("Done") }
            }
        )
    }

    val isDealerLotMode = saleChannel == "Dealer"
    val sellPrice = if (isDealerLotMode) {
        selectedLotDevices.sumOf { lotUnitPrice(it) }
    } else {
        sellPriceText.toDoubleOrNull() ?: 0.0
    }
    val discount = discountText.toDoubleOrNull() ?: 0.0
    val netSale = (sellPrice - discount).coerceAtLeast(0.0)
    val lotBelowMinDevices = remember(isDealerLotMode, isSeller, selectedLotDevices, sellPrice, discount, lotUnitPrices) {
        if (!isDealerLotMode || !isSeller || selectedLotDevices.isEmpty() || sellPrice <= 0.0) {
            emptyList()
        } else {
            selectedLotDevices.filter { dev ->
                val uPrice = lotUnitPrice(dev)
                val uNet = (uPrice - discount * (uPrice / sellPrice)).coerceAtLeast(0.0)
                dev.minSellingPrice > 0.0 && uNet < dev.minSellingPrice
            }
        }
    }
    val belowMinForSeller = if (isDealerLotMode) {
        lotBelowMinDevices.isNotEmpty()
    } else {
        selectedDevice != null &&
            isSeller &&
            selectedDevice.minSellingPrice > 0.0 &&
            netSale < selectedDevice.minSellingPrice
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
            Text("Sell Mobile & Invoice", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = { showScanner = true }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan IMEI")
            }
        }

        if (sellable.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "No in-stock devices available to sell in this branch.",
                    modifier = Modifier.padding(16.dp),
                    color = MobiColors.TextMuted
                )
            }
        } else {
            @Suppress("USELESS_ELVIS")
            fun safeSellLabel(d: PhoneDevice): String {
                val tail = (d.imei as String?).orEmpty().takeLast(6).ifBlank { "NoIMEI" }
                return "${d.displayTitle()} ($tail)"
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !isDealerLotMode,
                    onClick = { saleChannel = "Customer" },
                    label = { Text("Customer (Retail)") }
                )
                FilterChip(
                    selected = isDealerLotMode,
                    onClick = {
                        saleChannel = "Dealer"
                        if (selectedLotDeviceIds.isEmpty() && selectedDeviceId.isNotBlank()) {
                            selectedLotDeviceIds = setOf(selectedDeviceId)
                            selectedDevice?.let { d ->
                                if (lotUnitPrices[d.id] == null) {
                                    lotUnitPrices = lotUnitPrices + (d.id to defaultLotPriceText(d))
                                }
                            }
                        }
                        dealers.firstOrNull { it.id == selectedDealerId }?.let { d ->
                            customerName = d.shopName
                            customerPhone = d.phone
                            if (d.gstin.isNotBlank()) gstText = d.gstin
                        }
                    },
                    label = { Text("Dealer (B2B Lot)") }
                )
            }

            if (isDealerLotMode) {
                val filteredLotPhones = remember(sellable, lotSearch) {
                    val q = lotSearch.trim()
                    if (q.isBlank()) sellable
                    else sellable.filter { d ->
                        d.displayTitle().contains(q, ignoreCase = true) ||
                            d.imei.contains(q, ignoreCase = true) ||
                            d.grade.contains(q, ignoreCase = true)
                    }
                }
                fun toggleLotDevice(dev: PhoneDevice, checked: Boolean) {
                    selectedLotDeviceIds = if (checked) {
                        selectedLotDeviceIds + dev.id
                    } else {
                        selectedLotDeviceIds - dev.id
                    }
                    if (checked && lotUnitPrices[dev.id] == null) {
                        lotUnitPrices = lotUnitPrices + (dev.id to defaultLotPriceText(dev))
                    }
                }

                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Select Mobiles for B2B Lot (${selectedLotDevices.size} selected)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    val ready = sellable.filter { it.readyToSell || it.diagnosticPassed }
                                    val updatedPrices = lotUnitPrices.toMutableMap()
                                    ready.forEach { d -> if (updatedPrices[d.id] == null) updatedPrices[d.id] = defaultLotPriceText(d) }
                                    lotUnitPrices = updatedPrices
                                    selectedLotDeviceIds = ready.map { it.id }.toSet()
                                }
                            ) { Text("Ready Only") }
                            TextButton(
                                onClick = {
                                    val updatedPrices = lotUnitPrices.toMutableMap()
                                    filteredLotPhones.forEach { d -> if (updatedPrices[d.id] == null) updatedPrices[d.id] = defaultLotPriceText(d) }
                                    lotUnitPrices = updatedPrices
                                    selectedLotDeviceIds = selectedLotDeviceIds + filteredLotPhones.map { it.id }
                                }
                            ) { Text("All") }
                            if (selectedLotDeviceIds.isNotEmpty()) {
                                TextButton(onClick = { selectedLotDeviceIds = emptySet() }) { Text("Clear") }
                            }
                        }

                        OutlinedTextField(
                            value = lotSearch,
                            onValueChange = { lotSearch = it },
                            placeholder = { Text("Search brand, model or IMEI...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (filteredLotPhones.isEmpty()) {
                            Text(
                                "No matching in-stock phones found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MobiColors.TextMuted
                            )
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 340.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                filteredLotPhones.forEach { dev ->
                                    val isChecked = dev.id in selectedLotDeviceIds
                                    @Suppress("USELESS_ELVIS")
                                    val safeImei = (dev.imei as String?).orEmpty()
                                    @Suppress("USELESS_ELVIS")
                                    val safeRam = (dev.ram as String?).orEmpty()
                                    @Suppress("USELESS_ELVIS")
                                    val safeStorage = (dev.storage as String?).orEmpty()
                                    @Suppress("USELESS_ELVIS")
                                    val safeGrade = (dev.grade as String?).orEmpty().ifBlank { DeviceGrade.A }
                                    val unitPriceVal = lotUnitPrice(dev)
                                    val unitBelowMin = isChecked && isSeller && dev.minSellingPrice > 0.0 && unitPriceVal < dev.minSellingPrice

                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { toggleLotDevice(dev, !isChecked) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isChecked) Color(0xFFF0FDF4) else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            width = if (isChecked) 1.5.dp else 1.dp,
                                            color = if (isChecked) MobiColors.EmeraldSuccess else Color(0xFFE2E8F0)
                                        )
                                    ) {
                                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = isChecked,
                                                    onCheckedChange = { checked -> toggleLotDevice(dev, checked) }
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(dev.displayTitle(), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                                        GradeBadge(safeGrade)
                                                    }
                                                    Text(
                                                        "IMEI: $safeImei • $safeRam/$safeStorage • ${vm.branchName(dev.branchId)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MobiColors.TextMuted
                                                    )
                                                    if (dev.minSellingPrice > 0.0) {
                                                        Text(
                                                            "Min Price: ${Formatters.currency(dev.minSellingPrice)}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MobiColors.AmberWarning,
                                                            fontWeight = FontWeight.SemiBold
                                                        )
                                                    }
                                                }
                                            }
                                            if (isChecked) {
                                                OutlinedTextField(
                                                    value = lotUnitPrices[dev.id] ?: defaultLotPriceText(dev),
                                                    onValueChange = { raw ->
                                                        val cleaned = raw.filter { c -> c.isDigit() || c == '.' }
                                                        lotUnitPrices = lotUnitPrices + (dev.id to cleaned)
                                                    },
                                                    label = { Text("Unit B2B Price (₹)") },
                                                    isError = unitBelowMin,
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    singleLine = true,
                                                    modifier = Modifier.fillMaxWidth()
                                                )
                                                if (unitBelowMin) {
                                                    Text(
                                                        "Below Admin minimum ₹${dev.minSellingPrice.toLong()}",
                                                        color = MobiColors.RoseDanger,
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedLotDevices.isNotEmpty()) {
                            val lotCostTotal = selectedLotDevices.sumOf { it.totalCost() }
                            val lotEstProfit = netSale - lotCostTotal
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("${selectedLotDevices.size} Phones Selected", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                    Text("Subtotal: ${Formatters.currency(sellPrice)}", fontWeight = FontWeight.Bold, color = Color(0xFF134E35))
                                }
                                if (!isSeller) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Cost: ", style = MaterialTheme.typography.labelSmall)
                                            PinProtectedAmount(
                                                amount = lotCostTotal,
                                                isUnlocked = isPinUnlocked,
                                                onRequestUnlock = { onRequestPin {} },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MobiColors.IndigoPrimary
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("Est. Profit: ", style = MaterialTheme.typography.labelSmall)
                                            PinProtectedAmount(
                                                amount = lotEstProfit,
                                                isUnlocked = isPinUnlocked,
                                                onRequestUnlock = { onRequestPin {} },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (lotEstProfit >= 0) MobiColors.EmeraldSuccess else MobiColors.RoseDanger
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                DropdownField(
                    label = "Select In-Stock Device",
                    selected = selectedDevice?.let(::safeSellLabel) ?: "",
                    options = sellable.map(::safeSellLabel),
                    onSelected = { label ->
                        sellable.firstOrNull { safeSellLabel(it) == label }
                            ?.let { selectedDeviceId = it.id }
                    }
                )

                selectedDevice?.let { dev ->
                    val estProfit = netSale - dev.totalCost()
                    @Suppress("USELESS_ELVIS")
                    val safeImei = (dev.imei as String?).orEmpty()
                    @Suppress("USELESS_ELVIS")
                    val safeRam = (dev.ram as String?).orEmpty()
                    @Suppress("USELESS_ELVIS")
                    val safeStorage = (dev.storage as String?).orEmpty()
                    @Suppress("USELESS_ELVIS")
                    val safeGrade = (dev.grade as String?).orEmpty().ifBlank { DeviceGrade.A }
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(dev.displayTitle(), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                GradeBadge(safeGrade)
                            }
                            Text("IMEI: $safeImei • $safeRam/$safeStorage • ${vm.branchName(dev.branchId)}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                        if (dev.minSellingPrice > 0) {
                            Text("Admin Minimum Price: ${Formatters.currency(dev.minSellingPrice)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning, fontWeight = FontWeight.Bold)
                        }
                        // Hide cost & profit completely from Sellers
                        if (!isSeller) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Cost Basis: ", style = MaterialTheme.typography.bodySmall)
                                    PinProtectedAmount(
                                        amount = dev.totalCost(),
                                        isUnlocked = isPinUnlocked,
                                        onRequestUnlock = { onRequestPin {} },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MobiColors.IndigoPrimary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Net Profit: ", style = MaterialTheme.typography.bodySmall)
                                    PinProtectedAmount(
                                        amount = estProfit,
                                        isUnlocked = isPinUnlocked,
                                        onRequestUnlock = { onRequestPin {} },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (estProfit >= 0) MobiColors.EmeraldSuccess else MobiColors.RoseDanger
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (isDealerLotMode) "Dealer B2B Lot Details & Payment" else "Customer, Pricing & Payment",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (isDealerLotMode && dealers.isNotEmpty()) {
                    val chosenDealer = dealers.firstOrNull { it.id == selectedDealerId } ?: dealers.first()
                    DropdownField(
                        label = "Select Verified B2B Dealer",
                        selected = "${chosenDealer.shopName}${if (chosenDealer.isVerifiedDealer) " ✓" else ""}",
                        options = dealers.map { "${it.shopName}${if (it.isVerifiedDealer) " ✓" else ""}" },
                        onSelected = { label ->
                            dealers.firstOrNull { label.startsWith(it.shopName) }?.let { d ->
                                selectedDealerId = d.id
                                customerName = d.shopName
                                customerPhone = d.phone
                                if (d.gstin.isNotBlank()) gstText = d.gstin
                            }
                        }
                    )
                }
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text(if (isDealerLotMode) "Dealer / Business Name *" else "Customer Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it },
                    label = { Text("Mobile Number *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isDealerLotMode) {
                        OutlinedTextField(
                            value = if (sellPrice > 0.0) sellPrice.toLong().toString() else "0",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Lot Total (${selectedLotDevices.size} units)") },
                            isError = belowMinForSeller,
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OutlinedTextField(
                            value = sellPriceText,
                            onValueChange = { sellPriceText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Selling Price (₹) *") },
                            isError = belowMinForSeller,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { discountText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text(if (isDealerLotMode) "Lot Discount (₹)" else "Discount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (belowMinForSeller) {
                    val warningMsg = if (isDealerLotMode) {
                        val firstBad = lotBelowMinDevices.first()
                        "Cannot sell ${firstBad.displayTitle()} below Admin Minimum Price (₹${firstBad.minSellingPrice.toLong()})."
                    } else {
                        "Cannot sell below Admin Minimum Selling Price (₹${selectedDevice?.minSellingPrice?.toLong()})."
                    }
                    Text(
                        warningMsg,
                        color = MobiColors.RoseDanger,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = warrantyDaysText,
                        onValueChange = { warrantyDaysText = it.filter { c -> c.isDigit() } },
                        label = { Text("Warranty Days") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = gstText,
                        onValueChange = { gstText = it },
                        label = { Text("GST Number (Opt)") },
                        singleLine = true,
                        modifier = Modifier.weight(1.3f)
                    )
                }

                DropdownField("Payment Mode", paymentMode, PaymentMode.ALL, { paymentMode = it })

                when (paymentMode) {
                    PaymentMode.SPLIT -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = cashSplitText,
                                onValueChange = { cashSplitText = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("Cash Amount (₹)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = upiSplitText,
                                onValueChange = { upiSplitText = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("UPI Amount (₹)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    PaymentMode.DUE -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = paidNowText,
                                onValueChange = { paidNowText = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("Advance Paid (₹)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = dueDaysText,
                                onValueChange = { dueDaysText = it.filter { c -> c.isDigit() } },
                                label = { Text("Due Days") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if ((paidNowText.toDoubleOrNull() ?: 0.0) > 0.0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("Advance Received Via:", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                listOf(PaymentMode.CASH, PaymentMode.UPI).forEach { mode ->
                                    FilterChip(
                                        selected = advanceMode == mode,
                                        onClick = { advanceMode = mode },
                                        label = { Text(mode) }
                                    )
                                }
                            }
                        }
                    }
                }

                ReusableDateField(
                    label = "Selling Date",
                    millis = sellingDate,
                    enabled = canPickCustomDate,
                    onDateSelected = { sellingDate = it },
                    modifier = Modifier.fillMaxWidth()
                )
                val previewPaid = when (paymentMode) {
                    PaymentMode.SPLIT -> (cashSplitText.toDoubleOrNull() ?: 0.0) + (upiSplitText.toDoubleOrNull() ?: 0.0)
                    PaymentMode.DUE -> paidNowText.toDoubleOrNull() ?: 0.0
                    else -> netSale
                }
                val previewDue = (netSale - previewPaid).coerceAtLeast(0.0)
                if (sellPrice > 0.0) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFF0FDF4)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Net Payable", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                Text(Formatters.currency(netSale), fontWeight = FontWeight.Bold, color = Color(0xFF134E35))
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Paid Now", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                Text(Formatters.currency(previewPaid), fontWeight = FontWeight.Bold, color = MobiColors.EmeraldSuccess)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Balance Due", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                Text(
                                    Formatters.currency(previewDue),
                                    fontWeight = FontWeight.Bold,
                                    color = if (previewDue > 0.0) MobiColors.RoseDanger else MobiColors.EmeraldSuccess
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
                Text("Handover Photos & Sale Documents", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        enabled = !isUploadingSaleFiles,
                        onClick = { launchSaleCamera() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Camera")
                    }
                    OutlinedButton(
                        enabled = !isUploadingSaleFiles,
                        onClick = { saleGalleryPicker.launch("image/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Gallery")
                    }
                    OutlinedButton(
                        enabled = !isUploadingSaleFiles,
                        onClick = { saleDocumentPicker.launch("*/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF/Doc")
                    }
                }
                if (salePhotoUrls.isNotEmpty() || saleDocumentUrls.isNotEmpty()) {
                    Text(
                        "Saved to Storage: ${salePhotoUrls.size} photo(s), ${saleDocumentUrls.size} document(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MobiColors.EmeraldSuccess,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (canCreateReminder) {
                    HorizontalDivider()
                    Text("Transaction Reminders", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    TransactionReminderToggleBlock(
                        title = "Missing Accessories to Handover",
                        enabled = remindMissingAccessory,
                        onToggle = { checked ->
                            remindMissingAccessory = checked
                            if (checked && missingAccessoryNote.isBlank()) {
                                missingAccessoryNote = "Handover Charger / Box / Bill to customer"
                            }
                        },
                        note = missingAccessoryNote,
                        onNoteChange = { missingAccessoryNote = it },
                        noteLabel = "Accessories to Handover",
                        scheduledAt = missingAccessoryAt,
                        onDateTimeSelected = { missingAccessoryAt = it }
                    )
                    TransactionReminderToggleBlock(
                        title = "Partial / Due Amount Reminder",
                        enabled = remindPartialPayment,
                        onToggle = { checked ->
                            remindPartialPayment = checked
                            if (checked && partialPaymentNote.isBlank()) {
                                val adv = paidNowText.toDoubleOrNull() ?: 0.0
                                val rem = if (paymentMode == PaymentMode.DUE) (netSale - adv).coerceAtLeast(0.0) else 0.0
                                partialPaymentNote = if (rem > 0) "Collect remaining ₹${rem.toLong()} balance" else "Collect partial balance due"
                            }
                        },
                        note = partialPaymentNote,
                        onNoteChange = { partialPaymentNote = it },
                        noteLabel = "Partial Payment Reminder Note",
                        scheduledAt = partialPaymentAt,
                        onDateTimeSelected = { partialPaymentAt = it }
                    )
                    ReusableDateTimeField(
                        label = "Schedule Customer Follow-up (Opt)",
                        millis = followUpAt,
                        onDateTimeSelected = { followUpAt = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Button(
            enabled = if (isDealerLotMode) (selectedLotDevices.isNotEmpty() && !belowMinForSeller) else (selectedDevice != null && !belowMinForSeller),
            onClick = {
                if (customerName.isBlank() || sellPrice <= 0.0) {
                    vm.showMessage(if (isDealerLotMode) "Enter dealer name and unit prices." else "Enter customer name and selling price.")
                    return@Button
                }
                val paidNow = when (paymentMode) {
                    PaymentMode.SPLIT -> ((cashSplitText.toDoubleOrNull() ?: 0.0) + (upiSplitText.toDoubleOrNull() ?: 0.0))
                    PaymentMode.DUE -> paidNowText.toDoubleOrNull() ?: 0.0
                    else -> netSale
                }
                val cashAmt = when (paymentMode) {
                    PaymentMode.CASH -> netSale
                    PaymentMode.SPLIT -> cashSplitText.toDoubleOrNull() ?: 0.0
                    PaymentMode.DUE -> if (advanceMode == PaymentMode.CASH) paidNow else 0.0
                    else -> 0.0
                }
                val upiAmt = when (paymentMode) {
                    PaymentMode.UPI -> netSale
                    PaymentMode.SPLIT -> upiSplitText.toDoubleOrNull() ?: 0.0
                    PaymentMode.DUE -> if (advanceMode == PaymentMode.UPI) paidNow else 0.0
                    else -> 0.0
                }
                if (paidNow > netSale + 0.01) {
                    vm.showMessage("Paid amount (${Formatters.currency(paidNow)}) cannot exceed Net Payable (${Formatters.currency(netSale)}).")
                    return@Button
                }
                val saleReminders = buildList {
                    if (remindMissingAccessory && missingAccessoryAt != null) {
                        add(
                            BuySellReminderDraft(
                                category = ReminderCategory.MISSING_ACCESSORY_HANDOVER,
                                scheduledAt = missingAccessoryAt!!,
                                notes = missingAccessoryNote.ifBlank { "Handover pending accessories" }
                            )
                        )
                    }
                    if (remindPartialPayment && partialPaymentAt != null) {
                        add(
                            BuySellReminderDraft(
                                category = ReminderCategory.PARTIAL_PAYMENT,
                                scheduledAt = partialPaymentAt!!,
                                notes = partialPaymentNote.ifBlank { "Collect partial balance payment" }
                            )
                        )
                    }
                }
                if (isDealerLotMode) {
                    if (selectedLotDevices.isEmpty()) {
                        vm.showMessage("Select at least one mobile for the B2B lot.")
                        return@Button
                    }
                    val lotPairs = selectedLotDevices.map { dev -> dev to lotUnitPrice(dev) }
                    if (lotPairs.any { it.second <= 0.0 }) {
                        vm.showMessage("Every selected phone in the B2B lot must have a price > ₹0.")
                        return@Button
                    }
                    vm.sellDealerLot(
                        lotItems = lotPairs,
                        dealerName = customerName,
                        dealerPhone = customerPhone,
                        discount = discount,
                        paidAmount = paidNow,
                        cashAmount = cashAmt,
                        upiAmount = upiAmt,
                        paymentMode = paymentMode,
                        dueDays = dueDaysText.toIntOrNull() ?: 7,
                        warrantyDays = warrantyDaysText.toIntOrNull() ?: shopConfig.defaultWarrantyDays,
                        gstNumber = gstText,
                        sellingDate = sellingDate,
                        soldToDealerId = selectedDealerId,
                        salePhotoUrls = salePhotoUrls,
                        saleDocumentUrls = saleDocumentUrls,
                        followUpAt = followUpAt,
                        reminders = saleReminders
                    ) { txn ->
                        val primaryLotDev = selectedLotDevices.first()
                        val soldIds = selectedLotDevices.map { it.id }
                        val br = branches.firstOrNull { it.id == txn.branchId }
                        DocumentExporter.exportSaleInvoicePdf(context, txn, primaryLotDev, shopConfig, br, isThermal80mm = false)
                            .onSuccess { pdfUri -> vm.uploadAndAttachSaleInvoicePdf(txn.id, soldIds, txn.invoiceNumber, pdfUri) }
                        completedSale = txn to primaryLotDev
                        salePhotoUrls = emptyList()
                        saleDocumentUrls = emptyList()
                        selectedLotDeviceIds = emptySet()
                        lotUnitPrices = emptyMap()
                        discountText = "0"
                        cashSplitText = ""
                        upiSplitText = ""
                        paidNowText = ""
                        customerName = ""
                        customerPhone = ""
                        remindMissingAccessory = false
                        missingAccessoryNote = ""
                        remindPartialPayment = false
                        partialPaymentNote = ""
                        followUpAt = null
                    }
                } else {
                    val dev = selectedDevice ?: return@Button
                    vm.sellDevice(
                        device = dev,
                        customerName = customerName,
                        customerPhone = customerPhone,
                        sellingPrice = sellPrice,
                        discount = discount,
                        paidAmount = paidNow,
                        cashAmount = cashAmt,
                        upiAmount = upiAmt,
                        paymentMode = paymentMode,
                        dueDays = dueDaysText.toIntOrNull() ?: 7,
                        warrantyDays = warrantyDaysText.toIntOrNull() ?: shopConfig.defaultWarrantyDays,
                        gstNumber = gstText,
                        sellingDate = sellingDate,
                        saleChannel = saleChannel,
                        soldToDealerId = "",
                        salePhotoUrls = salePhotoUrls,
                        saleDocumentUrls = saleDocumentUrls,
                        followUpAt = followUpAt,
                        reminders = saleReminders
                    ) { txn ->
                        val br = branches.firstOrNull { it.id == txn.branchId }
                        DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, br, isThermal80mm = false)
                            .onSuccess { pdfUri -> vm.uploadAndAttachSaleInvoicePdf(txn.id, listOf(dev.id), txn.invoiceNumber, pdfUri) }
                        completedSale = txn to dev
                        salePhotoUrls = emptyList()
                        saleDocumentUrls = emptyList()
                        discountText = "0"
                        cashSplitText = ""
                        upiSplitText = ""
                        paidNowText = ""
                        customerName = ""
                        customerPhone = ""
                        remindMissingAccessory = false
                        missingAccessoryNote = ""
                        remindPartialPayment = false
                        partialPaymentNote = ""
                        followUpAt = null
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Default.ReceiptLong, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                if (isDealerLotMode) "Complete B2B Lot (${selectedLotDevices.size}) & Generate Invoice"
                else "Complete Sale & Generate Invoice"
            )
        }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun SimSaleScreen(vm: MobiCartViewModel) {
    val simSales by vm.simSales.collectAsState()

    var operator by remember { mutableStateOf("Jio") }
    var mobileNumber by remember { mutableStateOf("") }
    var iccid by remember { mutableStateOf("") }
    var planName by remember { mutableStateOf("True5G ₹299 FRC") }
    var customerName by remember { mutableStateOf("") }
    var saleAmountText by remember { mutableStateOf("350") }
    var commissionText by remember { mutableStateOf("110") }
    var paymentMode by remember { mutableStateOf(PaymentMode.UPI) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("SIM Sales Register", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Operator", operator, listOf("Jio", "Airtel", "Vi", "BSNL"), { operator = it }, Modifier.weight(1f))
                    OutlinedTextField(
                        value = mobileNumber,
                        onValueChange = { mobileNumber = it.filter { c -> c.isDigit() }.take(10) },
                        label = { Text("New Mobile # *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.weight(1.3f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customerName,
                        onValueChange = { customerName = it },
                        label = { Text("Customer Name *") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = planName,
                        onValueChange = { planName = it },
                        label = { Text("Plan / FRC") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = saleAmountText,
                        onValueChange = { saleAmountText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Amount (₹)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = commissionText,
                        onValueChange = { commissionText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Commission (₹)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    DropdownField("Mode", paymentMode, listOf(PaymentMode.CASH, PaymentMode.UPI), { paymentMode = it }, Modifier.weight(1f))
                }
                Button(
                    onClick = {
                        if (mobileNumber.length < 10 || customerName.isBlank()) {
                            vm.showMessage("Enter 10-digit mobile number and customer name.")
                            return@Button
                        }
                        vm.logSimSale(
                            SimSale(
                                operatorName = operator,
                                mobileNumber = mobileNumber,
                                iccid = iccid,
                                planName = planName,
                                customerName = customerName,
                                saleAmount = saleAmountText.toDoubleOrNull() ?: 0.0,
                                commission = commissionText.toDoubleOrNull() ?: 0.0,
                                paymentMode = paymentMode
                            )
                        ) {
                            mobileNumber = ""
                            customerName = ""
                            iccid = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.SimCard, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Log SIM Activation")
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Recent SIM Sales (${simSales.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(simSales, key = { it.id }) { s ->
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("${s.operatorName} • ${s.mobileNumber}", fontWeight = FontWeight.Bold)
                            Text("${s.customerName} • ${s.planName}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            Text("${vm.branchName(s.branchId)} • ${Formatters.dateTime(s.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.currency(s.saleAmount), fontWeight = FontWeight.Bold)
                            Text("+${Formatters.currency(s.commission)} comm", style = MaterialTheme.typography.labelSmall, color = MobiColors.EmeraldSuccess)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SalesHistoryScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val transactions by vm.transactions.collectAsState()
    val devices by vm.allDevices.collectAsState()
    val branches by vm.branches.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()

    var search by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf(if (isSeller) TransactionType.PHONE_SALE else "All") }
    var dateFilter by remember { mutableStateOf(DateFilterState(DateRangePreset.ALL)) }
    var sortCol by remember { mutableStateOf<String?>("date") }
    var sortAsc by remember { mutableStateOf(false) }
    var previewPdf by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    var inspectDevice by remember { mutableStateOf<PhoneDevice?>(null) }
    var repairTargetDevice by remember { mutableStateOf<PhoneDevice?>(null) }
    var photoGalleryPreview by remember { mutableStateOf<Triple<String, String, List<String>>?>(null) }

    photoGalleryPreview?.let { (url, title, urls) ->
        FullScreenPhotoDialog(url = url, title = title, galleryUrls = urls, onDismiss = { photoGalleryPreview = null })
    }

    val liveInspectDevice = inspectDevice?.let { sel -> devices.firstOrNull { it.id == sel.id } ?: sel }
    liveInspectDevice?.let { dev ->
        PurchaseAndDeviceDetailDialog(
            device = dev,
            vm = vm,
            onRequestPin = onRequestPin,
            onDismiss = { inspectDevice = null }
        )
    }
    repairTargetDevice?.let { dev ->
        CompleteRepairDialog(
            device = dev,
            showFinancials = !isSeller,
            onConfirm = { addedCost, readyForSale, repNotes ->
                vm.completeDeviceRepair(dev, addedCost, readyForSale, repNotes) {
                    repairTargetDevice = null
                }
            },
            onDismiss = { repairTargetDevice = null }
        )
    }

    previewPdf?.let { (uri, title) ->
        PdfPreviewDialog(pdfUri = uri, title = title, onDismiss = { previewPdf = null })
    }

    val filtered = remember(transactions, search, typeFilter, dateFilter, isSeller, sortCol, sortAsc) {
        val base = transactions.filter { t ->
            val mt = if (isSeller) t.type == TransactionType.PHONE_SALE else (typeFilter == "All" || t.type == typeFilter)
            val md = dateFilter.matches(t.timestamp)
            val mq = search.isBlank() ||
                t.itemTitle.contains(search, ignoreCase = true) ||
                t.partyName.contains(search, ignoreCase = true) ||
                t.imei.contains(search) ||
                t.invoiceNumber.contains(search, ignoreCase = true)
            mt && md && mq
        }
        val cmp = when (sortCol) {
            "ref" -> compareBy<Transaction> { it.invoiceNumber }
            "type" -> compareBy<Transaction> { it.type }
            "item" -> compareBy<Transaction> { it.itemTitle.lowercase() }
            "imei" -> compareBy<Transaction> { it.imei }
            "amount" -> compareBy<Transaction> { it.amount }
            else -> compareBy<Transaction> { it.timestamp }
        }
        if (sortAsc) base.sortedWith(cmp) else base.sortedWith(cmp.reversed())
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (isSeller) "Print / Share Invoices (${filtered.size})" else "Transaction History (${filtered.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            if (!isSeller && filtered.isNotEmpty()) {
                FilledTonalButton(onClick = {
                    DocumentExporter.exportSalesHistoryTablePdf(context, filtered, shopConfig)
                        .onSuccess { uri -> previewPdf = uri to "Sales Register (Table PDF)" }
                }) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("PDF")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search invoice #, IMEI, model, or customer...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (!isSeller) {
            Spacer(Modifier.height(8.dp))
            DateFilterBar(state = dateFilter, onStateChange = { dateFilter = it })
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf("All", TransactionType.PHONE_SALE, TransactionType.CUSTOMER_BUY, TransactionType.DEALER_BUY, TransactionType.REPAIR)) { tp ->
                    FilterChip(selected = typeFilter == tp, onClick = { typeFilter = tp }, label = { Text(tp) })
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            items(filtered, key = { it.id }) { txn ->
                val imeiTokens = txn.imei.split(",").map { it.trim() }.filter { it.isNotBlank() }
                val dev = devices.firstOrNull {
                    (txn.deviceId.isNotBlank() && it.id == txn.deviceId) ||
                        (imeiTokens.isNotEmpty() && it.imei in imeiTokens)
                }
                val br = branches.firstOrNull { it.id == txn.branchId }
                // Privacy: strictly intake Mobile Photographs only (exclude KYC / ID proof photos)
                val devicePhotos = dev?.devicePhotoUrls.orEmpty().map { it.trim() }.filter { it.isNotBlank() }
                val firstPhoto = devicePhotos.firstOrNull()
                val thumbModel = firstPhoto?.let { rememberResolvedImageModel(it) }

                ElevatedCard(
                    onClick = { if (dev != null) inspectDevice = dev },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "${txn.invoiceNumber} • ${txn.type}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MobiColors.IndigoPrimary
                                )
                                Text(txn.itemTitle, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${txn.partyName.ifBlank { "Walk-in" }} • IMEI: ${txn.imei.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MobiColors.TextMuted
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Amount: ${Formatters.currency(txn.amount)} (${txn.paymentMode})",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    if (!isSeller && txn.type == TransactionType.PHONE_SALE) {
                                        PinProtectedAmount(
                                            amount = txn.profit,
                                            isUnlocked = isPinUnlocked,
                                            onRequestUnlock = { onRequestPin {} },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                Text(
                                    Formatters.dateTime(txn.timestamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MobiColors.TextMuted
                                )
                            }

                            // Right-aligned 60x60dp Mobile Photo Thumbnail (vertically centered, +N badge, neutral fallback)
                            Box(
                                modifier = Modifier
                                    .size(60.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFF1F5F9))
                                    .clickable {
                                        when {
                                            devicePhotos.isNotEmpty() -> photoGalleryPreview = Triple(
                                                devicePhotos.first(),
                                                "${txn.itemTitle} — Mobile Photos",
                                                devicePhotos
                                            )
                                            dev != null -> inspectDevice = dev
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumbModel != null) {
                                    SubcomposeAsyncImage(
                                        model = thumbModel,
                                        contentDescription = txn.itemTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                        loading = {
                                            Box(Modifier.fillMaxSize().background(Color(0xFFE2E8F0)))
                                        },
                                        error = {
                                            Box(Modifier.fillMaxSize().background(Color(0xFFF1F5F9)), contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Smartphone, contentDescription = null, tint = Color(0xFF94A3B8), modifier = Modifier.size(24.dp))
                                            }
                                        }
                                    )
                                    if (devicePhotos.size > 1) {
                                        Surface(
                                            color = Color(0xCC0F172A),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(3.dp)
                                        ) {
                                            Text(
                                                "+${devicePhotos.size - 1}",
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                } else {
                                    Icon(
                                        Icons.Default.Smartphone,
                                        contentDescription = "No photos",
                                        tint = Color(0xFF94A3B8),
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        if (dev != null && dev.status == DeviceStatus.IN_REPAIR && !isSeller) {
                            FilledTonalButton(
                                onClick = { repairTargetDevice = dev },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 42.dp)
                            ) {
                                Icon(Icons.Default.BuildCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Move to In Stock (+ Repair Cost)", fontWeight = FontWeight.Bold)
                            }
                        }

                        if (txn.type == TransactionType.PHONE_SALE) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, br, isThermal80mm = true)
                                            .onSuccess { uri -> DocumentExporter.printPdfUri(context, uri, "Invoice_${txn.invoiceNumber}_80mm") }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)
                                ) { Text("80mm", maxLines = 1, softWrap = false) }
                                FilledTonalButton(
                                    onClick = {
                                        DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, br, isThermal80mm = false)
                                            .onSuccess { uri -> previewPdf = uri to "Invoice ${txn.invoiceNumber}" }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)
                                ) { Text("PDF", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                                TextButton(
                                    onClick = {
                                        DocumentExporter.shareText(context, DocumentExporter.buildSaleBillWhatsAppText(txn, dev, shopConfig), "WhatsApp Bill")
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)
                                ) { Text("WhatsApp", maxLines = 1, softWrap = false) }
                            }
                        }
                    }
                }
            }
        }
    }
}
