package com.mobicart.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import java.io.File
import kotlin.math.roundToInt

/**
 * Resolves any stored photo reference (HTTPS Firebase URL, Base64 data URI, content URI,
 * or local file path/URI) into a Coil-compatible model so thumbnails and lightbox always load.
 */
@Composable
fun rememberResolvedImageModel(rawUrl: String): Any? {
    return remember(rawUrl) {
        val trimmed = rawUrl.trim()
        when {
            trimmed.isBlank() -> null
            trimmed.startsWith("data:image", ignoreCase = true) -> {
                val b64 = trimmed.substringAfter("base64,", "")
                if (b64.isNotBlank()) {
                    runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull()
                } else null
            }
            trimmed.startsWith("/") -> File(trimmed)
            trimmed.startsWith("file://", ignoreCase = true) -> {
                val path = Uri.parse(trimmed).path
                if (!path.isNullOrBlank()) File(path) else Uri.parse(trimmed)
            }
            else -> trimmed
        }
    }
}

@Composable
fun FullScreenPhotoDialog(
    url: String,
    title: String,
    galleryUrls: List<String> = listOf(url),
    onDismiss: () -> Unit
) {
    val cleanUrls = remember(galleryUrls, url) {
        galleryUrls.filter { it.isNotBlank() }.distinct().ifEmpty { listOf(url) }
    }
    var currentIndex by remember(url, cleanUrls) {
        mutableStateOf(cleanUrls.indexOf(url).coerceAtLeast(0))
    }
    val activeUrl = cleanUrls.getOrElse(currentIndex) { url }

    var scale by remember(activeUrl) { mutableFloatStateOf(1f) }
    var offsetX by remember(activeUrl) { mutableFloatStateOf(0f) }
    var offsetY by remember(activeUrl) { mutableFloatStateOf(0f) }
    var retryTick by remember(activeUrl) { mutableIntStateOf(0) }
    var isLoading by remember(activeUrl, retryTick) { mutableStateOf(true) }
    var hasError by remember(activeUrl, retryTick) { mutableStateOf(false) }

    val imageModel = rememberResolvedImageModel(activeUrl)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0F172A)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (cleanUrls.size > 1) {
                            Text(
                                "Photo ${currentIndex + 1} of ${cleanUrls.size}",
                                color = Color(0xFF94A3B8),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close Photo", tint = Color.White)
                    }
                }

                // Zoomable Photo Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(8.dp)
                        .pointerInput(activeUrl) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.1f) {
                                        scale = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(activeUrl) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = nextScale
                                if (nextScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (imageModel == null || hasError) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Icon(
                                Icons.Default.BrokenImage,
                                contentDescription = null,
                                tint = Color(0xFF94A3B8),
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                if (activeUrl.startsWith("file://")) {
                                    "Photo file is stored only on the original capture device."
                                } else {
                                    "Unable to load photograph."
                                },
                                color = Color(0xFFCBD5E1),
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                            OutlinedButton(
                                onClick = { retryTick++ },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    } else {
                        key(retryTick) {
                            AsyncImage(
                                model = imageModel,
                                contentDescription = title,
                                contentScale = ContentScale.Fit,
                                onLoading = {
                                    isLoading = true
                                    hasError = false
                                },
                                onSuccess = {
                                    isLoading = false
                                    hasError = false
                                },
                                onError = {
                                    isLoading = false
                                    hasError = true
                                },
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(
                                        scaleX = scale,
                                        scaleY = scale,
                                        translationX = offsetX,
                                        translationY = offsetY
                                    )
                            )
                        }
                        if (isLoading) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                }

                // Bottom Zoom & Gallery Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1E293B))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (cleanUrls.size > 1) {
                            IconButton(
                                enabled = currentIndex > 0,
                                onClick = { currentIndex-- }
                            ) {
                                Icon(
                                    Icons.Default.ChevronLeft,
                                    contentDescription = "Previous",
                                    tint = if (currentIndex > 0) Color.White else Color(0xFF475569)
                                )
                            }
                            IconButton(
                                enabled = currentIndex < cleanUrls.lastIndex,
                                onClick = { currentIndex++ }
                            ) {
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = "Next",
                                    tint = if (currentIndex < cleanUrls.lastIndex) Color.White else Color(0xFF475569)
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                scale = (scale - 0.5f).coerceAtLeast(1f)
                                if (scale <= 1f) {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        ) {
                            Icon(Icons.Default.ZoomOut, contentDescription = "Zoom Out", tint = Color.White)
                        }
                        Text(
                            "${(scale * 100).roundToInt()}%",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = { scale = (scale + 0.5f).coerceAtMost(5f) }) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom In", tint = Color.White)
                        }
                        if (scale > 1.05f || offsetX != 0f || offsetY != 0f) {
                            TextButton(
                                onClick = {
                                    scale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            ) {
                                Text("Reset", color = Color(0xFF38BDF8))
                            }
                        }
                    }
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
    onPhotoTap: (String, String) -> Unit,
    onRemovePhoto: ((String) -> Unit)? = null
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
                itemsIndexed(cleanUrls, key = { idx, u -> "$idx:${u.takeLast(24)}" }) { index, url ->
                    val model = rememberResolvedImageModel(url)
                    var isLoading by remember(url) { mutableStateOf(model != null) }
                    var hasError by remember(url) { mutableStateOf(model == null) }

                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFE2E8F0))
                            .clickable { onPhotoTap(url, "$label #${index + 1}") },
                        contentAlignment = Alignment.Center
                    ) {
                        if (model != null && !hasError) {
                            AsyncImage(
                                model = model,
                                contentDescription = "$label ${index + 1}",
                                contentScale = ContentScale.Crop,
                                onLoading = {
                                    isLoading = true
                                    hasError = false
                                },
                                onSuccess = {
                                    isLoading = false
                                    hasError = false
                                },
                                onError = {
                                    isLoading = false
                                    hasError = true
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else if (hasError) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.BrokenImage,
                                    contentDescription = "Photo unavailable",
                                    tint = MobiColors.TextMuted,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text("Tap", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            }
                        }
                        if (onRemovePhoto != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f))
                                    .clickable { onRemovePhoto(url) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove photo",
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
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
    valueColor: Color = MobiColors.TextPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MobiColors.TextMuted)
        Text(
            value.ifBlank { "-" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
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
    var zoomedPhoto by remember { mutableStateOf<Triple<String, String, List<String>>?>(null) }
    var previewPdfUri by remember { mutableStateOf<Uri?>(null) }

    // Editable state initialized cleanly from existing record (preserving all photos & history)
    var editBrand by remember(device.id) { mutableStateOf(device.brand) }
    var editModel by remember(device.id) { mutableStateOf(device.model) }
    var editRam by remember(device.id) { mutableStateOf(device.ram) }
    var editStorage by remember(device.id) { mutableStateOf(device.storage) }
    var editColor by remember(device.id) { mutableStateOf(device.color) }
    var editStatus by remember(device.id) { mutableStateOf(device.status) }
    var editReadyToSell by remember(device.id) { mutableStateOf(device.readyToSell || device.diagnosticPassed) }
    var showRepairDialog by remember(device.id) { mutableStateOf(false) }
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
                var added = 0
                for (uri in uris) {
                    vm.compressAndUploadImage(uri, "devices", device.imei.ifBlank { "phone" })
                        .onSuccess { url ->
                            editDevicePhotos = editDevicePhotos + url
                            added++
                        }
                        .onFailure { vm.showMessage("Photo upload failed: ${it.message}") }
                }
                isUploadingPhoto = false
                if (added > 0) vm.showMessage("Added $added photo(s)")
            }
        }
    }

    zoomedPhoto?.let { (url, title, urls) ->
        FullScreenPhotoDialog(url = url, title = title, galleryUrls = urls, onDismiss = { zoomedPhoto = null })
    }
    previewPdfUri?.let { uri ->
        PdfPreviewDialog(pdfUri = uri, title = "Shapath Patra - ${device.imei}", onDismiss = { previewPdfUri = null })
    }
    if (showRepairDialog) {
        CompleteRepairDialog(
            device = device,
            showFinancials = !isSeller,
            onConfirm = { addedCost, readyForSale, repNotes ->
                vm.completeDeviceRepair(device, addedCost, readyForSale, repNotes) {
                    showRepairDialog = false
                    onDismiss()
                }
            },
            onDismiss = { showRepairDialog = false }
        )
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
                    val shownDeviceUrls = (if (isEditing) editDevicePhotos else device.devicePhotoUrls.orEmpty())
                        .filter { it.isNotBlank() }
                    PhotoGalleryStrip(
                        label = "Mobile Photographs",
                        urls = shownDeviceUrls,
                        emptyMessage = "No mobile photos uploaded for this purchase.",
                        onPhotoTap = { url, title -> zoomedPhoto = Triple(url, title, shownDeviceUrls) },
                        onRemovePhoto = if (isEditing && canEditPurchase) { url -> editDevicePhotos = editDevicePhotos - url } else null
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

                    val shownKycUrls = (if (isEditing) editKycPhotos else device.kycImageUrls.orEmpty())
                        .filter { it.isNotBlank() }
                    PhotoGalleryStrip(
                        label = "KYC / ID Proof Photos",
                        urls = shownKycUrls,
                        emptyMessage = "No KYC ID proof photos uploaded.",
                        onPhotoTap = { url, title -> zoomedPhoto = Triple(url, title, shownKycUrls) },
                        onRemovePhoto = if (isEditing && canEditPurchase) { url -> editKycPhotos = editKycPhotos - url } else null
                    )
                    if (isEditing && canEditPurchase) {
                        OutlinedButton(onClick = { launchCamera("kyc") }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Capture Additional KYC ID Photo")
                        }
                    }
                    if (device.sellerSignatureUrl.isNotBlank()) {
                        val sigUrls = listOf(device.sellerSignatureUrl)
                        PhotoGalleryStrip(
                            label = "Digital Signature",
                            urls = sigUrls,
                            emptyMessage = "",
                            onPhotoTap = { url, title -> zoomedPhoto = Triple(url, title, sigUrls) }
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

                        if (device.status == DeviceStatus.IN_REPAIR && canEditPurchase) {
                            Button(
                                onClick = { showRepairDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MobiColors.EmeraldSuccess),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.BuildCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Complete Repair → In Stock", fontWeight = FontWeight.Bold)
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
                            DropdownField(
                                label = "Status",
                                selected = editStatus,
                                options = DeviceStatus.ALL.filter { it != DeviceStatus.SOLD },
                                onSelected = { nextStatus ->
                                    if (editStatus == DeviceStatus.IN_REPAIR && nextStatus == DeviceStatus.IN_STOCK) {
                                        editReadyToSell = true
                                    } else if (nextStatus == DeviceStatus.IN_REPAIR) {
                                        editReadyToSell = false
                                    }
                                    editStatus = nextStatus
                                },
                                modifier = Modifier.weight(1f)
                            )
                            DropdownField("Grade", editGrade, DeviceGrade.ALL, { editGrade = it }, Modifier.weight(1f))
                        }
                        if (editStatus == DeviceStatus.IN_STOCK) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFECFDF5),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = editReadyToSell,
                                        onCheckedChange = { editReadyToSell = it }
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text("Mark Ready for Sale", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                                        Text(
                                            if (editReadyToSell) "Appears in In Stock & Ready to Sell"
                                            else "In Stock (Not Ready yet)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MobiColors.TextMuted
                                        )
                                    }
                                }
                            }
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
                        Button(
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = {
                                val parsedRepair = editRepairText.toDoubleOrNull()
                                if (!isSeller && editRepairText.isNotBlank() && (parsedRepair == null || parsedRepair < 0.0)) {
                                    vm.showMessage("Enter a valid non-negative repair cost.")
                                    return@Button
                                }
                                val updatedBuy = if (!isSeller && canSeeBuyCost) (editBuyText.toDoubleOrNull() ?: device.buyPrice) else device.buyPrice
                                val updatedPaid = if (!isSeller && canSeeBuyCost) (editPaidText.toDoubleOrNull() ?: device.paidAmount) else device.paidAmount
                                val finalRepair = if (!isSeller) (parsedRepair ?: device.repairCost).coerceAtLeast(0.0) else device.repairCost
                                val repairDelta = (finalRepair - device.repairCost).coerceAtLeast(0.0)
                                val markReady = editStatus == DeviceStatus.IN_STOCK && editReadyToSell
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
                                    repairCost = finalRepair,
                                    targetSellPrice = editSellText.toDoubleOrNull() ?: device.targetSellPrice,
                                    minSellingPrice = if (!isSeller) (editMinPriceText.toDoubleOrNull() ?: device.minSellingPrice) else device.minSellingPrice,
                                    devicePhotoUrls = editDevicePhotos,
                                    kycImageUrls = editKycPhotos,
                                    readyToSell = markReady,
                                    diagnosticPassed = if (markReady) true else device.diagnosticPassed,
                                    notes = editNotes
                                )
                                vm.updatePurchaseRecord(updated, linkedPurchaseTxn, repairDelta)
                                onDismiss()
                            }
                        ) { Text("Save Changes", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable
fun CompleteRepairDialog(
    device: PhoneDevice,
    showFinancials: Boolean,
    onConfirm: (addedRepairCost: Double, markReadyForSale: Boolean, notes: String) -> Unit,
    onDismiss: () -> Unit
) {
    var addedCostText by remember(device.id) { mutableStateOf("0") }
    var markReady by remember(device.id) { mutableStateOf(true) }
    var notes by remember(device.id) { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val addedCost = addedCostText.toDoubleOrNull()
    val isValid = addedCost != null && addedCost >= 0.0 && !addedCost.isNaN()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.BuildCircle, contentDescription = null, tint = MobiColors.EmeraldSuccess) },
        title = { Text("Complete Repair → In Stock", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${device.displayTitle()} • IMEI ${device.imei}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                if (showFinancials) {
                    OutlinedTextField(
                        value = addedCostText,
                        onValueChange = { raw ->
                            addedCostText = raw.filter { c -> c.isDigit() || c == '.' }
                            errorMsg = null
                        },
                        label = { Text("Repair Cost (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        isError = !isValid || errorMsg != null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Prior Repair: ${Formatters.currency(device.repairCost)} • New Total Cost: ${Formatters.currency(device.totalCost() + (addedCost ?: 0.0))}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MobiColors.IndigoPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = markReady, onCheckedChange = { markReady = it })
                    Column {
                        Text("Ready for Sale", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                        Text(
                            if (markReady) "Visible in In Stock & Ready to Sell" else "Visible in In Stock (Not Ready)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MobiColors.TextMuted
                        )
                    }
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Repair Notes (Opt)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                errorMsg?.let { Text(it, color = MobiColors.RoseDanger, style = MaterialTheme.typography.labelSmall) }
            }
        },
        confirmButton = {
            Button(
                modifier = Modifier.heightIn(min = 46.dp),
                onClick = {
                    val cost = if (showFinancials) addedCost else 0.0
                    if (cost == null || cost < 0.0) {
                        errorMsg = "Enter a valid non-negative repair cost (0 or higher)."
                        return@Button
                    }
                    onConfirm(cost, markReady, notes.trim())
                }
            ) {
                Text("Move to In Stock", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
