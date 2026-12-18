package com.mobicart.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.mobicart.data.model.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.Formatters
import kotlinx.coroutines.launch

@Composable
fun FullScreenPhotoDialog(
    url: String,
    title: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0F172A)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Photo", tint = Color.White)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = url,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
fun PhotoGalleryStrip(
    label: String,
    urls: List<String>,
    emptyMessage: String,
    onPhotoTap: (String, String) -> Unit
) {
    val cleanUrls = remember(urls) { urls.filter { it.isNotBlank() }.distinct() }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "$label (${cleanUrls.size})",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MobiColors.TextMuted
        )
        if (cleanUrls.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Text(
                    emptyMessage,
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MobiColors.TextMuted
                )
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(cleanUrls) { index, url ->
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFE2E8F0))
                            .clickable { onPhotoTap(url, "$label #${index + 1}") }
                    ) {
                        AsyncImage(
                            model = url,
                            contentDescription = "$label ${index + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DetailMetricLine(
    label: String,
    value: String,
    valueColor: Color = Color.Unspecified
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
        Text(
            value.ifBlank { "-" },
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
fun PurchaseAndDeviceDetailDialog(
    device: PhoneDevice,
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit,
    onRequestTransfer: ((PhoneDevice) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val transactions by vm.transactions.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()

    val canEditInventory = activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.EDIT)
    val canEditBuy = activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.EDIT)
    val canEditPurchase = (canEditInventory || canEditBuy) && device.status != DeviceStatus.SOLD
    val canDeleteStock = activeRole.hasModulePermission(AppModuleKey.INVENTORY_MANAGEMENT, PermissionAction.DELETE)
    val canSeeBuyCost = !isSeller && (activeRole.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT) || isPinUnlocked)

    val linkedPurchaseTxn = remember(transactions, device.id, device.imei) {
        transactions.firstOrNull {
            (it.type == TransactionType.CUSTOMER_BUY || it.type == TransactionType.DEALER_BUY) &&
                (it.deviceId == device.id || (device.imei.isNotBlank() && it.imei == device.imei))
        }
    }

    var isEditing by remember(device.id) { mutableStateOf(false) }
    var zoomedPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }
    var previewPdfUri by remember { mutableStateOf<Uri?>(null) }

    // Editable state initialized cleanly from existing record (preserving all photos & history)
    var editBrand by remember(device.id) { mutableStateOf(device.brand) }
    var editModel by remember(device.id) { mutableStateOf(device.model) }
    var editRam by remember(device.id) { mutableStateOf(device.ram) }
    var editStorage by remember(device.id) { mutableStateOf(device.storage) }
    var editColor by remember(device.id) { mutableStateOf(device.color) }
    var editStatus by remember(device.id) { mutableStateOf(device.status) }
    var editGrade by remember(device.id) { mutableStateOf(device.grade) }
    var editCustomerName by remember(device.id) { mutableStateOf(device.customerName) }
    var editCustomerPhone by remember(device.id) { mutableStateOf(device.customerPhone) }
    var editCustomerAddress by remember(device.id) { mutableStateOf(device.customerAddress) }
    var editKycType by remember(device.id) { mutableStateOf(device.kycDocType.ifBlank { "Aadhaar" }) }
    var editKycNum by remember(device.id) { mutableStateOf(device.kycDocNumber) }
    var editKycComplete by remember(device.id) { mutableStateOf(device.kycComplete) }
    var editHasBox by remember(device.id) { mutableStateOf(device.hasBox) }
    var editHasCharger by remember(device.id) { mutableStateOf(device.hasCharger) }
    var editHasBill by remember(device.id) { mutableStateOf(device.hasBill) }
    var editPurchaseDate by remember(device.id) {
        mutableStateOf(device.purchasedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
    }
    var editPaymentMode by remember(device.id) { mutableStateOf(device.paymentMode.ifBlank { PaymentMode.CASH }) }
    var editPaymentStatus by remember(device.id) { mutableStateOf(device.paymentStatus.ifBlank { PaymentStatus.PAID }) }
    var editPaidText by remember(device.id) { mutableStateOf(device.paidAmount.toLong().toString()) }
    var editBuyText by remember(device.id) { mutableStateOf(device.buyPrice.toLong().toString()) }
    var editRepairText by remember(device.id) { mutableStateOf(device.repairCost.toLong().toString()) }
    var editSellText by remember(device.id) { mutableStateOf(device.targetSellPrice.toLong().toString()) }
    var editMinPriceText by remember(device.id) { mutableStateOf(device.minSellingPrice.toLong().toString()) }
    var editNotes by remember(device.id) { mutableStateOf(device.notes) }

    var editDevicePhotos by remember(device.id) { mutableStateOf(device.devicePhotoUrls.orEmpty()) }
    var editKycPhotos by remember(device.id) { mutableStateOf(device.kycImageUrls.orEmpty()) }
    var isUploadingPhoto by remember { mutableStateOf(false) }
    var pendingCameraTarget by rememberSaveable { mutableStateOf("device") }
    var tempCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = tempCameraUriString?.let { Uri.parse(it) }
        if (success && uri != null) {
            isUploadingPhoto = true
            scope.launch {
                val folder = if (pendingCameraTarget == "kyc") "kyc" else "devices"
                vm.compressAndUploadImage(uri, folder, device.imei.ifBlank { folder })
                    .onSuccess { url ->
                        if (pendingCameraTarget == "kyc") editKycPhotos = editKycPhotos + url
                        else editDevicePhotos = editDevicePhotos + url
                        vm.showMessage("Added photo cleanly")
                    }
                    .onFailure { vm.showMessage("Photo upload failed: ${it.message}") }
                isUploadingPhoto = false
            }
        }
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempCameraPhotoUri(context, pendingCameraTarget)
            tempCameraUriString = uri.toString()
            cameraLauncher.launch(uri)
        } else {
            vm.showMessage("Camera permission required")
        }
    }

    fun launchCamera(target: String) {
        pendingCameraTarget = target
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            val uri = createTempCameraPhotoUri(context, target)
            tempCameraUriString = uri.toString()
            cameraLauncher.launch(uri)
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isUploadingPhoto = true
            scope.launch {
                for (uri in uris) {
                    vm.compressAndUploadImage(uri, "devices", device.imei.ifBlank { "phone" })
                        .onSuccess { url -> editDevicePhotos = editDevicePhotos + url }
                }
                isUploadingPhoto = false
            }
        }
    }

    zoomedPhoto?.let { (url, title) ->
        FullScreenPhotoDialog(url = url, title = title, onDismiss = { zoomedPhoto = null })
    }
    previewPdfUri?.let { uri ->
        PdfPreviewDialog(pdfUri = uri, title = "Shapath Patra - ${device.imei}", onDismiss = { previewPdfUri = null })
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            device.displayTitle(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "IMEI: ${device.imei} • ${vm.branchName(device.branchId)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MobiColors.TextMuted
                        )
                    }
                    if (canEditPurchase) {
                        FilterChip(
                            selected = isEditing,
                            onClick = { isEditing = !isEditing },
                            label = { Text(if (isEditing) "View Mode" else "Edit") },
                            leadingIcon = {
                                Icon(
                                    if (isEditing) Icons.Default.Visibility else Icons.Default.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
                HorizontalDivider()

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isUploadingPhoto) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                    // Photographs Section (always visible in both View & Edit; preserves existing photos)
                    PhotoGalleryStrip(
                        label = "Mobile Photographs",
                        urls = if (isEditing) editDevicePhotos else device.devicePhotoUrls.orEmpty(),
                        emptyMessage = "No mobile photos uploaded for this purchase.",
                        onPhotoTap = { url, title -> zoomedPhoto = url to title }
                    )
                    if (isEditing && canEditPurchase) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { launchCamera("device") }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Camera Photo")
                            }
                            OutlinedButton(onClick = { galleryPicker.launch("image/*") }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Gallery")
                            }
                        }
                    }

                    PhotoGalleryStrip(
                        label = "KYC / ID Proof Photos",
                        urls = if (isEditing) editKycPhotos else device.kycImageUrls.orEmpty(),
                        emptyMessage = "No KYC ID proof photos uploaded.",
                        onPhotoTap = { url, title -> zoomedPhoto = url to title }
                    )
                    if (isEditing && canEditPurchase) {
                        OutlinedButton(onClick = { launchCamera("kyc") }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Capture Additional KYC ID Photo")
                        }
                    }
                    if (device.sellerSignatureUrl.isNotBlank()) {
                        PhotoGalleryStrip(
                            label = "Digital Signature",
                            urls = listOf(device.sellerSignatureUrl),
                            emptyMessage = "",
                            onPhotoTap = { url, title -> zoomedPhoto = url to title }
                        )
                    }

                    HorizontalDivider()

                    if (!isEditing) {
                        // Read-Only Purchase & Payment Details View
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusBadge(device.status)
                            GradeBadge(device.grade)
                            if (device.kycComplete) StatusBadge("KYC Verified")
                        }

                        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Purchase & Seller Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                DetailMetricLine("Purchase Date", Formatters.date(device.purchasedAt))
                                DetailMetricLine("Source", "${device.sourceType} (${device.dealerName.ifBlank { device.customerName }.ifBlank { "-" }})")
                                if (linkedPurchaseTxn != null) {
                                    DetailMetricLine("Purchase Ref #", linkedPurchaseTxn.invoiceNumber)
                                }
                                DetailMetricLine("Contact", device.customerPhone)
                                if (device.customerAddress.isNotBlank()) {
                                    DetailMetricLine("Address", device.customerAddress)
                                }
                                DetailMetricLine("KYC ID", "${device.kycDocType} ${device.kycDocNumber}".trim())
                                val accessories = listOfNotNull(
                                    if (device.hasBox) "Box" else null,
                                    if (device.hasCharger) "Charger" else null,
                                    if (device.hasBill) "Bill" else null
                                ).joinToString(", ").ifBlank { "Phone Only" }
                                DetailMetricLine("Accessories", accessories)
                                DetailMetricLine("Specs", "${device.ram} / ${device.storage} • ${device.color}")
                            }
                        }

                        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Payment & Pricing Info", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                DetailMetricLine("Payment Mode", device.paymentMode)
                                DetailMetricLine("Payment Status", device.paymentStatus)
                                DetailMetricLine("Target Selling Price", Formatters.currency(device.targetSellPrice), MobiColors.IndigoPrimary)
                                if (device.minSellingPrice > 0.0) {
                                    DetailMetricLine("Admin Min Sell Price", Formatters.currency(device.minSellingPrice), MobiColors.AmberWarning)
                                }
                                if (canSeeBuyCost) {
                                    DetailMetricLine("Buy Price", Formatters.currency(device.buyPrice))
                                    DetailMetricLine("Repair Cost", Formatters.currency(device.repairCost))
                                    DetailMetricLine("Total Unit Cost", Formatters.currency(device.totalCost()), MobiColors.EmeraldSuccess)
                                    DetailMetricLine("Paid at Purchase", Formatters.currency(device.paidAmount))
                                    val balanceDue = (device.buyPrice - device.paidAmount).coerceAtLeast(0.0)
                                    if (balanceDue > 0.0) {
                                        DetailMetricLine("Purchase Balance Due", Formatters.currency(balanceDue), MobiColors.RoseDanger)
                                    }
                                } else if (!isSeller) {
                                    TextButton(onClick = { onRequestPin {} }) {
                                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Unlock PIN to view Purchase Cost & Balances")
                                    }
                                }
                                if (device.notes.isNotBlank()) {
                                    HorizontalDivider()
                                    Text("Notes: ${device.notes}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (device.sourceType == "Customer") {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        DocumentExporter.exportShapathPatraPdf(context, device, shopConfig, ShapathLanguage.BILINGUAL)
                                            .onSuccess { uri -> previewPdfUri = uri }
                                            .onFailure { vm.showMessage("Shapath PDF error: ${it.message}") }
                                    }
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Shapath PDF")
                                }
                            }
                            if (onRequestTransfer != null && canEditInventory && device.status != DeviceStatus.SOLD) {
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDismiss()
                                        onRequestTransfer(device)
                                    }
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Transfer")
                                }
                            }
                            if (!isSeller && isPinUnlocked && canDeleteStock && device.status != DeviceStatus.SOLD) {
                                OutlinedButton(
                                    onClick = {
                                        vm.deleteDevice(device)
                                        onDismiss()
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MobiColors.RoseDanger)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    } else {
                        // Edit Purchase Details Mode (strictly gated by canEditPurchase)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DropdownField("Brand", editBrand, TacCatalog.brands, { editBrand = it }, Modifier.weight(1f))
                            OutlinedTextField(
                                value = editModel,
                                onValueChange = { editModel = it },
                                label = { Text("Model") },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DropdownField("RAM", editRam, TacCatalog.ramOptions, { editRam = it }, Modifier.weight(1f))
                            DropdownField("Storage", editStorage, TacCatalog.storageOptions, { editStorage = it }, Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DropdownField("Status", editStatus, DeviceStatus.ALL.filter { it != DeviceStatus.SOLD }, { editStatus = it }, Modifier.weight(1f))
                            DropdownField("Grade", editGrade, DeviceGrade.ALL, { editGrade = it }, Modifier.weight(1f))
                        }
                        ReusableDateField(
                            label = "Purchase Date",
                            millis = editPurchaseDate,
                            enabled = true,
                            onDateSelected = { editPurchaseDate = it },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editCustomerName,
                            onValueChange = { editCustomerName = it },
                            label = { Text("Seller / Party Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editCustomerPhone,
                            onValueChange = { editCustomerPhone = it },
                            label = { Text("Phone Number") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editCustomerAddress,
                            onValueChange = { editCustomerAddress = it },
                            label = { Text("Address") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DropdownField("ID Type", editKycType, listOf("Aadhaar", "PAN", "Driving License", "Voter ID"), { editKycType = it }, Modifier.weight(1f))
                            OutlinedTextField(
                                value = editKycNum,
                                onValueChange = { editKycNum = it },
                                label = { Text("KYC ID Number") },
                                singleLine = true,
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = editHasBox, onCheckedChange = { editHasBox = it })
                                Text("Box", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = editHasCharger, onCheckedChange = { editHasCharger = it })
                                Text("Charger", style = MaterialTheme.typography.bodySmall)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = editHasBill, onCheckedChange = { editHasBill = it })
                                Text("Bill", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = editKycComplete, onCheckedChange = { editKycComplete = it })
                            Text("KYC Verification Complete", style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedTextField(
                            value = editSellText,
                            onValueChange = { editSellText = it.filter { c -> c.isDigit() } },
                            label = { Text("Target Selling Price (₹)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!isSeller) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = editMinPriceText,
                                    onValueChange = { editMinPriceText = it.filter { c -> c.isDigit() } },
                                    label = { Text("Admin Min Sell (₹)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = editRepairText,
                                    onValueChange = { editRepairText = it.filter { c -> c.isDigit() } },
                                    label = { Text("Repair Cost (₹)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (canSeeBuyCost) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = editBuyText,
                                        onValueChange = { editBuyText = it.filter { c -> c.isDigit() } },
                                        label = { Text("Buy Price (₹)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = editPaidText,
                                        onValueChange = { editPaidText = it.filter { c -> c.isDigit() } },
                                        label = { Text("Paid Amount (₹)") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DropdownField("Pay Mode", editPaymentMode, PaymentMode.ALL, { editPaymentMode = it }, Modifier.weight(1f))
                                DropdownField("Pay Status", editPaymentStatus, PaymentStatus.ALL, { editPaymentStatus = it }, Modifier.weight(1f))
                            }
                        }
                        OutlinedTextField(
                            value = editNotes,
                            onValueChange = { editNotes = it },
                            label = { Text("Condition / Intake Notes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                    if (isEditing && canEditPurchase) {
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val updatedBuy = if (!isSeller && canSeeBuyCost) (editBuyText.toDoubleOrNull() ?: device.buyPrice) else device.buyPrice
                            val updatedPaid = if (!isSeller && canSeeBuyCost) (editPaidText.toDoubleOrNull() ?: device.paidAmount) else device.paidAmount
                            val updated = device.copy(
                                brand = editBrand,
                                model = editModel.trim().ifBlank { device.model },
                                ram = editRam,
                                storage = editStorage,
                                color = editColor,
                                status = editStatus,
                                grade = editGrade,
                                customerName = editCustomerName.trim(),
                                customerPhone = editCustomerPhone.trim(),
                                customerAddress = editCustomerAddress.trim(),
                                kycDocType = editKycType,
                                kycDocNumber = editKycNum.trim(),
                                kycComplete = editKycComplete,
                                hasBox = editHasBox,
                                hasCharger = editHasCharger,
                                hasBill = editHasBill,
                                purchasedAt = editPurchaseDate,
                                paymentMode = if (!isSeller) editPaymentMode else device.paymentMode,
                                paymentStatus = if (!isSeller) editPaymentStatus else device.paymentStatus,
                                paidAmount = updatedPaid,
                                buyPrice = updatedBuy,
                                repairCost = if (!isSeller) (editRepairText.toDoubleOrNull() ?: device.repairCost) else device.repairCost,
                                targetSellPrice = editSellText.toDoubleOrNull() ?: device.targetSellPrice,
                                minSellingPrice = if (!isSeller) (editMinPriceText.toDoubleOrNull() ?: device.minSellingPrice) else device.minSellingPrice,
                                devicePhotoUrls = editDevicePhotos,
                                kycImageUrls = editKycPhotos,
                                readyToSell = editStatus == DeviceStatus.IN_STOCK && (device.diagnosticPassed || device.readyToSell),
                                notes = editNotes
                            )
                            vm.updatePurchaseRecord(updated, linkedPurchaseTxn)
                            onDismiss()
                        }) { Text("Save Changes") }
                    }
                }
            }
        }
    }
}
