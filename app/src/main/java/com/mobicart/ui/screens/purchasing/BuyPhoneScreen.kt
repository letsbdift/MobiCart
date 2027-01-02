package com.mobicart.ui.screens.purchasing

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.mobicart.data.model.*
import com.mobicart.data.repository.ImeiLookupResult
import com.mobicart.data.repository.ImeiLookupState
import kotlinx.coroutines.Job
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.components.EditableDropdownField
import com.mobicart.ui.components.FullScreenPhotoDialog
import com.mobicart.ui.components.ImeiScannerDialog
import com.mobicart.ui.components.PdfPreviewDialog
import com.mobicart.ui.components.PhotoGalleryStrip
import com.mobicart.ui.components.ReusableDateField
import com.mobicart.ui.components.ReusableDateTimeField
import com.mobicart.ui.components.SignaturePadDialog
import com.mobicart.ui.components.TransactionReminderToggleBlock
import com.mobicart.ui.components.createTempCameraPhotoUri
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import kotlinx.coroutines.launch

@Composable
fun BuyPhoneScreen(
    vm: MobiCartViewModel,
    onPurchased: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tacSpecs by vm.tacSpecs.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val buybackDraft by vm.buybackDraft.collectAsState()
    val buybackOffer by vm.buybackSuggestedOffer.collectAsState()
    val buybackFloor by vm.buybackFloorPrice.collectAsState()
    val buybackQuote by vm.buybackQuoteDraft.collectAsState()
    val buybackDiag by vm.buybackDiagnosticDraft.collectAsState()

    var imei by remember { mutableStateOf(buybackQuote?.imei.orEmpty()) }
    var duplicateWarning by remember { mutableStateOf<String?>(null) }
    var lookupJob by remember { mutableStateOf<Job?>(null) }
    var imeiLookup by remember { mutableStateOf(ImeiLookupResult(ImeiLookupState.IDLE, "")) }
    var lastLookedUpImei by remember { mutableStateOf("") }
    var selectedVariantKey by remember { mutableStateOf("") }
    var filledBrand by remember { mutableStateOf(false) }
    var filledModel by remember { mutableStateOf(false) }
    var filledRam by remember { mutableStateOf(false) }
    var filledStorage by remember { mutableStateOf(false) }
    var filledColor by remember { mutableStateOf(false) }
    var editedBrand by remember { mutableStateOf(false) }
    var editedModel by remember { mutableStateOf(false) }
    var editedRam by remember { mutableStateOf(false) }
    var editedStorage by remember { mutableStateOf(false) }
    var editedColor by remember { mutableStateOf(false) }
    var autoFilledBuyPrice by remember { mutableStateOf(false) }
    var autoFilledTargetSell by remember { mutableStateOf(false) }

    var brand by remember { mutableStateOf(buybackDraft?.brand ?: TacCatalog.brands.first()) }
    var model by remember { mutableStateOf(buybackDraft?.model ?: "") }
    var ram by remember { mutableStateOf(buybackDraft?.ram ?: "8 GB") }
    var storage by remember { mutableStateOf(buybackDraft?.storage.orEmpty()) }
    var color by remember { mutableStateOf(buybackDraft?.color.orEmpty()) }
    var grade by remember { mutableStateOf(buybackQuote?.conditionGrade ?: DeviceGrade.A) }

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
    var cashSplitText by remember { mutableStateOf("") }
    var upiSplitText by remember { mutableStateOf("") }
    var partialOutflowMode by remember { mutableStateOf(PaymentMode.CASH) }

    var runDiagPassed by remember { mutableStateOf(buybackDiag?.isOverallPassed() ?: true) }
    var batteryHealth by remember { mutableStateOf((buybackDiag?.batteryHealthPercent ?: 90).toString()) }
    var notes by remember { mutableStateOf(buybackDiag?.notes.orEmpty()) }
    var selectedTags by remember { mutableStateOf<List<String>>(listOf("Walk-in KYC")) }

    var devicePhotoUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var kycPhotoUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var purchaseDocumentUrls by remember { mutableStateOf<List<String>>(emptyList()) }
    var signatureUrl by remember { mutableStateOf("") }
    var isCompressing by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }
    var showSignaturePad by remember { mutableStateOf(false) }
    var tacAutoFillMsg by remember { mutableStateOf<String?>(null) }

    var purchaseDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var followUpAt by remember { mutableStateOf<Long?>(null) }
    var followUpNote by remember { mutableStateOf("") }
    var remindMissingAccessory by remember { mutableStateOf(false) }
    var missingAccessoryNote by remember { mutableStateOf("") }
    var missingAccessoryAt by remember { mutableStateOf<Long?>(System.currentTimeMillis() + 86_400_000L) }
    var remindPartialPayment by remember { mutableStateOf(false) }
    var partialPaymentNote by remember { mutableStateOf("") }
    var partialPaymentAt by remember { mutableStateOf<Long?>(System.currentTimeMillis() + 86_400_000L) }
    val activeRole by vm.activeRole.collectAsState()
    val canPickCustomDate = activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.CREATE) ||
        activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.EDIT) ||
        activeRole.calendarPermissions.allows(CalendarPermissionAction.CUSTOM_TXN_DATE)
    val canCreateReminder = activeRole.calendarPermissions.allows(CalendarPermissionAction.CREATE_REMINDER) ||
        activeRole.hasModulePermission(AppModuleKey.BUY_PHONE, PermissionAction.CREATE)

    var pendingCameraTarget by rememberSaveable { mutableStateOf("device") } // "device" or "kyc"
    var tempCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var purchasedDeviceForShapath by remember { mutableStateOf<PhoneDevice?>(null) }
    var shapathLang by remember { mutableStateOf(ShapathLanguage.BILINGUAL) }
    var previewPdfUri by remember { mutableStateOf<Uri?>(null) }
    var showMinPhotoWarning by remember { mutableStateOf(false) }

    fun applyImeiLookup(scanned: String) {
        val clean = scanned.filter(Char::isDigit).take(15)
        // Prevent duplicate API requests when input value is unchanged (e.g. non-digit key or extra digit > 15)
        if (clean == imei && lastLookedUpImei == clean && clean.length == 15 &&
            (imeiLookup.state == ImeiLookupState.LOADING ||
                imeiLookup.state == ImeiLookupState.VERIFIED ||
                imeiLookup.state == ImeiLookupState.NOT_FOUND ||
                imeiLookup.state == ImeiLookupState.ERROR)
        ) {
            return
        }
        imei = clean
        lookupJob?.cancel()

        val dup = if (clean.length >= 8) vm.findActiveDuplicateByImei(clean) else null
        duplicateWarning = dup?.let { "Duplicate Stock Alert: ${it.displayTitle()} is already ${it.status}!" }

        if (clean.isEmpty()) {
            imeiLookup = ImeiLookupResult(ImeiLookupState.IDLE, "")
            tacAutoFillMsg = null
            selectedVariantKey = ""
            filledBrand = false; filledModel = false; filledRam = false; filledStorage = false; filledColor = false
            if (lastLookedUpImei.isNotBlank()) {
                brand = TacCatalog.brands.first()
                model = ""
                ram = "8 GB"
                storage = ""
                color = ""
                if (autoFilledBuyPrice) { buyPriceText = ""; autoFilledBuyPrice = false }
                if (autoFilledTargetSell) { targetSellText = ""; autoFilledTargetSell = false }
                editedBrand = false; editedModel = false; editedRam = false; editedStorage = false; editedColor = false
                lastLookedUpImei = ""
            }
            return
        }
        if (clean.length < 15) {
            imeiLookup = ImeiLookupResult(
                state = ImeiLookupState.INCOMPLETE,
                imei = clean,
                tac = clean.take(8),
                message = "Checking IMEI... (${clean.length}/15 digits)"
            )
            tacAutoFillMsg = null
            selectedVariantKey = ""
            filledBrand = false; filledModel = false; filledRam = false; filledStorage = false; filledColor = false
            if (lastLookedUpImei.isNotBlank() && !lastLookedUpImei.startsWith(clean)) {
                brand = TacCatalog.brands.first()
                model = ""
                ram = "8 GB"
                storage = ""
                color = ""
                if (autoFilledBuyPrice) { buyPriceText = ""; autoFilledBuyPrice = false }
                if (autoFilledTargetSell) { targetSellText = ""; autoFilledTargetSell = false }
                editedBrand = false; editedModel = false; editedRam = false; editedStorage = false; editedColor = false
                lastLookedUpImei = ""
            }
            return
        }
        if (!TacCatalog.isValidLuhnImei(clean)) {
            imeiLookup = ImeiLookupResult(
                state = ImeiLookupState.INVALID,
                imei = clean,
                tac = clean.take(8),
                luhnValid = false,
                message = "INVALID IMEI — Luhn checksum failed. Please check or re-scan."
            )
            tacAutoFillMsg = null
            selectedVariantKey = ""
            filledBrand = false; filledModel = false; filledRam = false; filledStorage = false; filledColor = false
            return
        }

        // Prevent previous device info from carrying over to a DIFFERENT 15-digit IMEI
        val isNewImei = lastLookedUpImei.isNotBlank() && lastLookedUpImei != clean
        if (isNewImei) {
            brand = TacCatalog.brands.first()
            model = ""
            ram = "8 GB"
            storage = ""
            color = ""
            if (autoFilledBuyPrice) { buyPriceText = ""; autoFilledBuyPrice = false }
            if (autoFilledTargetSell) { targetSellText = ""; autoFilledTargetSell = false }
            selectedVariantKey = ""
            filledBrand = false; filledModel = false; filledRam = false; filledStorage = false; filledColor = false
            editedBrand = false; editedModel = false; editedRam = false; editedStorage = false; editedColor = false
        }
        lastLookedUpImei = clean
        imeiLookup = ImeiLookupResult(
            state = ImeiLookupState.LOADING,
            imei = clean,
            tac = clean.take(8),
            luhnValid = true,
            message = "Fetching device information..."
        )
        tacAutoFillMsg = null

        lookupJob = scope.launch {
            val res = vm.lookupImeiDetails(clean)
            // Ignore stale response if IMEI changed while request was in flight
            if (imei != res.imei) return@launch
            imeiLookup = res
            if (res.state == ImeiLookupState.VERIFIED) {
                val skipBrand = !isNewImei && editedBrand
                val skipModel = !isNewImei && editedModel
                val skipRam = !isNewImei && editedRam
                val skipStorage = !isNewImei && editedStorage
                val skipColor = !isNewImei && editedColor
                filledBrand = res.brand.isNotBlank() && !skipBrand
                filledModel = res.model.isNotBlank() && !skipModel
                filledRam = res.ram.isNotBlank() && !skipRam
                filledStorage = res.storage.isNotBlank() && !skipStorage
                filledColor = res.color.isNotBlank() && !skipColor
                if (filledBrand) brand = res.brand
                if (filledModel) model = res.model
                if (filledRam) ram = res.ram
                if (filledStorage) storage = res.storage
                if (filledColor) color = res.color
                if (res.variants.size == 1 && !skipRam && !skipStorage && !skipColor) {
                    val v0 = res.variants.first()
                    selectedVariantKey = "${v0.ram}|${v0.storage}|${v0.color}"
                } else {
                    // Do NOT auto-select the first available variant when multiple exist
                    selectedVariantKey = ""
                }
                if (buyPriceText.isBlank() && res.baseBuybackPrice > 0) {
                    buyPriceText = res.baseBuybackPrice.toLong().toString()
                    autoFilledBuyPrice = true
                }
                if (targetSellText.isBlank() && res.typicalRetailPrice > 0) {
                    targetSellText = res.typicalRetailPrice.toLong().toString()
                    autoFilledTargetSell = true
                }
                tacAutoFillMsg = res.message
            } else {
                filledBrand = false; filledModel = false; filledRam = false; filledStorage = false; filledColor = false
                selectedVariantKey = ""
                tacAutoFillMsg = res.message
            }
        }
    }

    LaunchedEffect(Unit) {
        if (imei.filter(Char::isDigit).length == 15 && lastLookedUpImei.isBlank()) {
            applyImeiLookup(imei)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = tempCameraUriString?.let { Uri.parse(it) }
        if (success && uri != null) {
            isCompressing = true
            scope.launch {
                val folder = if (pendingCameraTarget == "kyc") "kyc" else "devices"
                vm.compressAndUploadImage(uri, folder, imei.ifBlank { folder })
                    .onSuccess { url ->
                        if (pendingCameraTarget == "kyc") kycPhotoUrls = kycPhotoUrls + url
                        else devicePhotoUrls = devicePhotoUrls + url
                        vm.showMessage("Photo saved (${if (pendingCameraTarget == "kyc") kycPhotoUrls.size else devicePhotoUrls.size})")
                    }
                    .onFailure { vm.showMessage("Photo save failed: ${it.message}") }
                isCompressing = false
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
            vm.showMessage("Camera permission is needed to take direct photos.")
        }
    }

    fun launchDirectCamera(target: String) {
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

    val deviceGalleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isCompressing = true
            scope.launch {
                var added = 0
                for (uri in uris) {
                    vm.compressAndUploadImage(uri, "devices", imei.ifBlank { "phone" })
                        .onSuccess { url ->
                            devicePhotoUrls = devicePhotoUrls + url
                            added++
                        }
                }
                isCompressing = false
                if (added > 0) vm.showMessage("Added $added photo(s) (${devicePhotoUrls.size} total)")
                else vm.showMessage("Could not read selected image(s)")
            }
        }
    }

    val kycGalleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isCompressing = true
            scope.launch {
                var added = 0
                for (uri in uris) {
                    vm.compressAndUploadImage(uri, "kyc", imei.ifBlank { "kyc" })
                        .onSuccess { url ->
                            kycPhotoUrls = kycPhotoUrls + url
                            added++
                        }
                }
                isCompressing = false
                if (added > 0) vm.showMessage("Added $added KYC photo(s)")
            }
        }
    }

    val purchaseDocPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            isCompressing = true
            scope.launch {
                var added = 0
                for (uri in uris) {
                    vm.uploadDocumentUri(uri, "purchase_documents", imei.ifBlank { "doc" })
                        .onSuccess { url ->
                            purchaseDocumentUrls = purchaseDocumentUrls + url
                            added++
                        }
                }
                isCompressing = false
                if (added > 0) vm.showMessage("Uploaded $added document(s) to Firebase Storage")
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

    if (showSignaturePad) {
        SignaturePadDialog(
            onSaveSignature = { bmp ->
                showSignaturePad = false
                isCompressing = true
                scope.launch {
                    vm.saveSignatureBitmap(bmp, imei)
                        .onSuccess { url ->
                            signatureUrl = url
                            vm.showMessage("Digital signature captured")
                        }
                        .onFailure { vm.showMessage("Signature error: ${it.message}") }
                    isCompressing = false
                }
            },
            onDismiss = { showSignaturePad = false }
        )
    }

    previewPdfUri?.let { pdf ->
        PdfPreviewDialog(
            pdfUri = pdf,
            title = "Shapath Patra (Seller Declaration)",
            onDismiss = { previewPdfUri = null }
        )
    }

    // Post-purchase Shapath Patra (Seller Declaration) dialog
    purchasedDeviceForShapath?.let { dev ->
        AlertDialog(
            onDismissRequest = {
                purchasedDeviceForShapath = null
                onPurchased()
            },
            icon = { Icon(Icons.Default.Verified, contentDescription = null, tint = MobiColors.EmeraldSuccess) },
            title = { Text("Purchase Saved! Shapath Patra", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Device ${dev.displayTitle()} added to stock.", style = MaterialTheme.typography.bodySmall)
                    DropdownField(
                        label = "Declaration Language",
                        selected = shapathLang,
                        options = ShapathLanguage.ALL,
                        onSelected = { shapathLang = it }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                DocumentExporter.exportShapathPatraPdf(context, dev, shopConfig, shapathLang)
                                    .onSuccess { uri -> previewPdfUri = uri }
                            }
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("View & Share")
                        }
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                DocumentExporter.exportShapathPatraPdf(context, dev, shopConfig, shapathLang)
                                    .onSuccess { uri ->
                                        DocumentExporter.printPdfUri(context, uri, "ShapathPatra_${dev.imei.takeLast(6)}")
                                    }
                            }
                        ) {
                            Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Print")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    purchasedDeviceForShapath = null
                    onPurchased()
                }) { Text("Done") }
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
        Text("Buy Used Phone (1-Min Flow)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // 1. IMEI & Duplicate Check & Specs
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. IMEI Scan & Device Specs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = imei,
                    onValueChange = { applyImeiLookup(it) },
                    label = { Text("15-Digit IMEI *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    isError = duplicateWarning != null || imeiLookup.state == ImeiLookupState.INVALID,
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        if (imeiLookup.state == ImeiLookupState.LOADING) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MobiColors.IndigoPrimary)
                        } else {
                            IconButton(onClick = { showScanner = true }) {
                                Icon(Icons.Default.QrCodeScanner, contentDescription = "Scan IMEI", tint = MobiColors.IndigoPrimary)
                            }
                        }
                    }
                )
                if (duplicateWarning != null) {
                    Text(duplicateWarning!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                if (imeiLookup.message.isNotBlank()) {
                    val (bg, fg) = when (imeiLookup.state) {
                        ImeiLookupState.VERIFIED -> MobiColors.EmeraldBg to MobiColors.EmeraldSuccess
                        ImeiLookupState.INVALID, ImeiLookupState.ERROR -> MobiColors.RoseBg to MobiColors.RoseDanger
                        ImeiLookupState.NOT_FOUND -> MobiColors.AmberBg to MobiColors.AmberWarning
                        else -> MobiColors.SurfaceSubtle to MobiColors.TextMuted
                    }
                    Surface(color = bg, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (imeiLookup.state == ImeiLookupState.VERIFIED) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp), tint = fg)
                            } else if (imeiLookup.state == ImeiLookupState.INVALID || imeiLookup.state == ImeiLookupState.ERROR || imeiLookup.state == ImeiLookupState.NOT_FOUND) {
                                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(15.dp), tint = fg)
                            }
                            Text(
                                text = if (imeiLookup.variant.isNotBlank() && imeiLookup.state == ImeiLookupState.VERIFIED) {
                                    "${imeiLookup.message} • Variant: ${imeiLookup.variant}"
                                } else imeiLookup.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = fg,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                if (imeiLookup.warning.isNotBlank() && imeiLookup.state == ImeiLookupState.VERIFIED) {
                    Text(imeiLookup.warning, style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning)
                }
                if (imeiLookup.variants.size > 1) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        item {
                            Text("Variants:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MobiColors.TextMuted)
                        }
                        items(imeiLookup.variants) { v ->
                            val key = "${v.ram}|${v.storage}|${v.color}"
                            FilterChip(
                                selected = selectedVariantKey == key,
                                onClick = {
                                    selectedVariantKey = key
                                    if (v.ram.isNotBlank()) { ram = v.ram; editedRam = false; filledRam = true }
                                    if (v.storage.isNotBlank()) { storage = v.storage; editedStorage = false; filledStorage = true }
                                    if (v.color.isNotBlank()) { color = v.color; editedColor = false; filledColor = true }
                                },
                                label = { Text(v.displayLabel(), style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                }

                val brandOptions = remember(brand) { if (brand.isNotBlank() && brand !in TacCatalog.brands) listOf(brand) + TacCatalog.brands else TacCatalog.brands }
                val ramOptions = remember(ram) { if (ram.isNotBlank() && ram !in TacCatalog.ramOptions) listOf(ram) + TacCatalog.ramOptions else TacCatalog.ramOptions }
                val storageOptions = remember(storage) { if (storage.isNotBlank() && storage !in TacCatalog.storageOptions) listOf(storage) + TacCatalog.storageOptions else TacCatalog.storageOptions }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField(if (filledBrand) "Brand ✓" else "Brand", brand, brandOptions, { brand = it; filledBrand = false; editedBrand = true }, Modifier.weight(1f))
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it; filledModel = false; editedModel = true },
                        label = { Text(if (filledModel) "Model * ✓" else "Model *") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditableDropdownField(
                        label = if (filledRam) "RAM ✓" else "RAM",
                        value = ram,
                        options = ramOptions,
                        onValueChange = { ram = it; filledRam = false; editedRam = true },
                        placeholder = "e.g. 8 GB",
                        modifier = Modifier.weight(1f)
                    )
                    EditableDropdownField(
                        label = if (filledStorage) "Storage ✓" else "Storage",
                        value = storage,
                        options = storageOptions,
                        onValueChange = { storage = it; filledStorage = false; editedStorage = true },
                        placeholder = "e.g. 128 GB",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = color,
                        onValueChange = { color = it; filledColor = false; editedColor = true },
                        label = { Text(if (filledColor) "Colour ✓" else "Colour") },
                        placeholder = { Text("Enter colour") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    DropdownField("Grade", grade, DeviceGrade.ALL, { grade = it }, Modifier.weight(1f))
                }
            }
        }

        // 2. Direct Camera & Gallery Photos + Signature
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("2. Phone Photos, ID Proof & Digital Signature", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (isCompressing) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                Text(
                    "Mobile Photos (${devicePhotoUrls.size} / min 6)",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (devicePhotoUrls.size >= 6) MobiColors.EmeraldSuccess else MobiColors.AmberWarning,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Capture or multi-select Front, Back, Screen, Sides & Box (6+ photos supported)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MobiColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { launchDirectCamera("device") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Camera", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { deviceGalleryPicker.launch("image/*") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Gallery", fontWeight = FontWeight.Bold)
                    }
                }

                Text("Seller ID / KYC Photos (${kycPhotoUrls.size})", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { launchDirectCamera("kyc") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ID Camera")
                    }
                    OutlinedButton(
                        onClick = { kycGalleryPicker.launch("image/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("ID Gallery")
                    }
                }

                OutlinedButton(
                    onClick = { showSignaturePad = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Draw, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (signatureUrl.isBlank()) "Capture Seller Digital Signature" else "Signature Captured ✓ (Tap to Re-sign)")
                }

                OutlinedButton(
                    onClick = { purchaseDocPicker.launch("*/*") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (purchaseDocumentUrls.isEmpty()) "Attach Bills / PDF Documents (Optional)"
                        else "${purchaseDocumentUrls.size} Document(s) Attached (Add More)"
                    )
                }

                var previewPhoto by remember { mutableStateOf<Triple<String, String, List<String>>?>(null) }
                previewPhoto?.let { (url, title, urls) ->
                    FullScreenPhotoDialog(url = url, title = title, galleryUrls = urls, onDismiss = { previewPhoto = null })
                }
                if (devicePhotoUrls.isNotEmpty()) {
                    PhotoGalleryStrip(
                        label = "Captured Mobile Photos",
                        urls = devicePhotoUrls,
                        emptyMessage = "",
                        onPhotoTap = { url, title -> previewPhoto = Triple(url, title, devicePhotoUrls) },
                        onRemovePhoto = { url -> devicePhotoUrls = devicePhotoUrls - url }
                    )
                }
                if (kycPhotoUrls.isNotEmpty()) {
                    PhotoGalleryStrip(
                        label = "Captured KYC Photos",
                        urls = kycPhotoUrls,
                        emptyMessage = "",
                        onPhotoTap = { url, title -> previewPhoto = Triple(url, title, kycPhotoUrls) },
                        onRemovePhoto = { url -> kycPhotoUrls = kycPhotoUrls - url }
                    )
                }
                if (signatureUrl.isNotBlank()) {
                    PhotoGalleryStrip(
                        label = "Captured Digital Signature",
                        urls = listOf(signatureUrl),
                        emptyMessage = "",
                        onPhotoTap = { url, title -> previewPhoto = Triple(url, title, listOf(signatureUrl)) }
                    )
                }
            }
        }

        // 3. Seller KYC Details
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("3. Seller KYC Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Seller Full Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it },
                    label = { Text("Contact Number *") },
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

        // 4. Pricing, Accessories & Payment
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("4. Buy Price, Accessories & Payment", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                        onValueChange = { buyPriceText = it.filter { c -> c.isDigit() || c == '.' }; autoFilledBuyPrice = false },
                        label = { Text("Buy Price (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = targetSellText,
                        onValueChange = { targetSellText = it.filter { c -> c.isDigit() || c == '.' }; autoFilledTargetSell = false },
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

                if (paymentMode == PaymentMode.SPLIT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = cashSplitText,
                            onValueChange = { cashSplitText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("Cash Outflow (₹)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = upiSplitText,
                            onValueChange = { upiSplitText = it.filter { c -> c.isDigit() || c == '.' } },
                            label = { Text("UPI Outflow (₹)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else if (paymentStatus == PaymentStatus.PARTIAL || paymentMode == PaymentMode.DUE) {
                    OutlinedTextField(
                        value = paidAmountText,
                        onValueChange = { paidAmountText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Upfront Paid Now (₹)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if ((paidAmountText.toDoubleOrNull() ?: 0.0) > 0.0 && paymentMode != PaymentMode.CASH && paymentMode != PaymentMode.UPI) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Paid Via:", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            listOf(PaymentMode.CASH, PaymentMode.UPI).forEach { mode ->
                                FilterChip(
                                    selected = partialOutflowMode == mode,
                                    onClick = { partialOutflowMode = mode },
                                    label = { Text(mode) }
                                )
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = runDiagPassed, onCheckedChange = { runDiagPassed = it })
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ready to Sell Immediately", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (runDiagPassed) "Routes to: Ready Stock" else "Routes to: Repair Pipeline (Under Repair)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (runDiagPassed) MobiColors.EmeraldSuccess else MobiColors.AmberWarning
                        )
                    }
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
                Text("MobiCart Tracking Tags", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PhoneDevice.TRACKING_TAG_PRESETS) { tag ->
                        val active = tag in selectedTags
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedTags = if (active) selectedTags - tag else selectedTags + tag
                            },
                            label = { Text(tag) }
                        )
                    }
                }
                ReusableDateField(
                    label = "Purchase Date",
                    millis = purchaseDate,
                    enabled = canPickCustomDate,
                    onDateSelected = { purchaseDate = it },
                    modifier = Modifier.fillMaxWidth()
                )
                if (canCreateReminder) {
                    HorizontalDivider()
                    Text("Transaction Reminders", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    TransactionReminderToggleBlock(
                        title = "Missing Accessories to Collect",
                        enabled = remindMissingAccessory,
                        onToggle = { checked ->
                            remindMissingAccessory = checked
                            if (checked && missingAccessoryNote.isBlank()) {
                                val missing = listOfNotNull(
                                    if (!hasBox) "Box" else null,
                                    if (!hasCharger) "Charger" else null,
                                    if (!hasBill) "Bill" else null
                                ).joinToString(", ")
                                missingAccessoryNote = if (missing.isNotBlank()) "Collect: $missing" else "Collect pending accessories"
                            }
                        },
                        note = missingAccessoryNote,
                        onNoteChange = { missingAccessoryNote = it },
                        noteLabel = "Missing Accessory Details (Box / Charger / Bill)",
                        scheduledAt = missingAccessoryAt,
                        onDateTimeSelected = { missingAccessoryAt = it }
                    )
                    TransactionReminderToggleBlock(
                        title = "Partial / Balance Payment Reminder",
                        enabled = remindPartialPayment,
                        onToggle = { checked ->
                            remindPartialPayment = checked
                            if (checked && partialPaymentNote.isBlank()) {
                                val total = buyPriceText.toDoubleOrNull() ?: 0.0
                                val paid = paidAmountText.toDoubleOrNull() ?: 0.0
                                val rem = (total - paid).coerceAtLeast(0.0)
                                partialPaymentNote = if (rem > 0) "Remaining ₹${rem.toLong()} balance" else "Partial payment follow-up"
                            }
                        },
                        note = partialPaymentNote,
                        onNoteChange = { partialPaymentNote = it },
                        noteLabel = "Partial Payment Note",
                        scheduledAt = partialPaymentAt,
                        onDateTimeSelected = { partialPaymentAt = it }
                    )
                    ReusableDateTimeField(
                        label = "Schedule General Follow-up (Opt)",
                        millis = followUpAt,
                        onDateTimeSelected = { followUpAt = it },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (followUpAt != null) {
                        OutlinedTextField(
                            value = followUpNote,
                            onValueChange = { followUpNote = it },
                            label = { Text("Follow-up Note") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

    fun performPurchaseSave() {
        val buyPrice = buyPriceText.toDoubleOrNull() ?: 0.0
        val paidNowRaw = when {
            paymentMode == PaymentMode.SPLIT -> (cashSplitText.toDoubleOrNull() ?: 0.0) + (upiSplitText.toDoubleOrNull() ?: 0.0)
            paymentStatus == PaymentStatus.PARTIAL || paymentMode == PaymentMode.DUE -> paidAmountText.toDoubleOrNull() ?: 0.0
            paymentStatus == PaymentStatus.PAID -> buyPrice
            else -> 0.0
        }
        val paidNow = paidNowRaw.coerceIn(0.0, buyPrice)
        val cashAmt = when (paymentMode) {
            PaymentMode.SPLIT -> (cashSplitText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, paidNow)
            PaymentMode.CASH -> paidNow
            PaymentMode.UPI -> 0.0
            else -> if (partialOutflowMode == PaymentMode.CASH) paidNow else 0.0
        }
        val upiAmt = when (paymentMode) {
            PaymentMode.SPLIT -> (upiSplitText.toDoubleOrNull() ?: 0.0).coerceIn(0.0, paidNow)
            PaymentMode.UPI -> paidNow
            PaymentMode.CASH -> 0.0
            else -> if (partialOutflowMode == PaymentMode.UPI) paidNow else 0.0
        }
        val resolvedPayStatus = when {
            paidNow >= buyPrice - 0.01 -> PaymentStatus.PAID
            paidNow <= 0.0 -> PaymentStatus.DUE
            else -> PaymentStatus.PARTIAL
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
            kycSubmittedAt = purchaseDate,
            kycImageUrls = kycPhotoUrls,
            devicePhotoUrls = devicePhotoUrls,
            purchaseDocumentUrls = purchaseDocumentUrls,
            sellerSignatureUrl = signatureUrl,
            shapathGenerated = true,
            hasBox = hasBox,
            hasCharger = hasCharger,
            hasBill = hasBill || purchaseDocumentUrls.isNotEmpty(),
            buyPrice = buyPrice,
            targetSellPrice = targetSell,
            minSellingPrice = buybackFloor ?: 0.0,
            warrantyDays = shopConfig.defaultWarrantyDays,
            paymentMode = paymentMode,
            paymentStatus = resolvedPayStatus,
            paidAmount = paidNow,
            cashPaid = cashAmt,
            upiPaid = upiAmt,
            purchasedAt = purchaseDate,
            diagnosticPassed = runDiagPassed,
            diagnosticReport = (buybackDiag ?: DiagnosticReport()).copy(
                batteryHealthPercent = batteryHealth.toIntOrNull() ?: (buybackDiag?.batteryHealthPercent ?: 90),
                notes = notes
            ),
            cashifyRateSnapshot = buybackQuote?.cashifyRateAmount,
            cashifySourceMode = buybackQuote?.cashifySourceMode.orEmpty(),
            cashifySyncedAt = buybackQuote?.cashifySyncedAt ?: 0L,
            buybackQuoteId = buybackQuote?.id.orEmpty(),
            inventoryTags = selectedTags,
            notes = notes
        )
        val buyReminders = buildList {
            if (remindMissingAccessory && missingAccessoryAt != null) {
                add(
                    BuySellReminderDraft(
                        category = ReminderCategory.MISSING_ACCESSORY_COLLECT,
                        scheduledAt = missingAccessoryAt!!,
                        notes = missingAccessoryNote.ifBlank { "Collect missing accessories from seller" }
                    )
                )
            }
            if (remindPartialPayment && partialPaymentAt != null) {
                add(
                    BuySellReminderDraft(
                        category = ReminderCategory.PARTIAL_PAYMENT,
                        scheduledAt = partialPaymentAt!!,
                        notes = partialPaymentNote.ifBlank { "Partial payment settlement due" }
                    )
                )
            }
        }
        vm.submitCustomerPurchase(device, followUpAt, followUpNote, buyReminders) { saved ->
            purchasedDeviceForShapath = saved
            DocumentExporter.exportShapathPatraPdf(context, saved, shopConfig, shapathLang)
                .onSuccess { uri -> vm.uploadAndAttachShapathPdf(saved.id, uri) }
            purchaseDocumentUrls = emptyList()
            remindMissingAccessory = false
            missingAccessoryNote = ""
            remindPartialPayment = false
            partialPaymentNote = ""
            followUpAt = null
            followUpNote = ""
        }
    }

    if (showMinPhotoWarning) {
        AlertDialog(
            onDismissRequest = { showMinPhotoWarning = false },
            title = { Text("Less than 6 Mobile Photos", fontWeight = FontWeight.Bold) },
            text = { Text("You have uploaded ${devicePhotoUrls.size} of 6 recommended mobile photos (Front, Back, Screen, Sides, Box). Do you want to add more or save anyway?") },
            confirmButton = {
                Button(onClick = { showMinPhotoWarning = false }) { Text("Add More Photos") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showMinPhotoWarning = false
                    performPurchaseSave()
                }) { Text("Save Anyway") }
            }
        )
    }

        Button(
            enabled = duplicateWarning == null,
            onClick = {
                val buyPrice = buyPriceText.toDoubleOrNull() ?: 0.0
                if (imei.length < 8 || model.isBlank() || customerName.isBlank() || buyPrice <= 0.0) {
                    vm.showMessage("Please fill IMEI, Model, Seller Name, and Buy Price.")
                    return@Button
                }
                if (devicePhotoUrls.size < 6) {
                    showMinPhotoWarning = true
                    return@Button
                }
                performPurchaseSave()
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Save Purchase", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
    }
}
