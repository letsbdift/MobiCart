package com.mobicart.ui.components

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobicart.data.model.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.ExcelXlsxExporter
import com.mobicart.util.Formatters

private data class WaRecipientOption(
    val name: String,
    val phone: String,
    val tag: String
)

private const val WA_PREFS = "mobicart_wa_prefs"
private const val KEY_RECENT_WA = "recent_recipients_v1"

private fun loadRecentWaRecipients(context: Context): List<WaRecipientOption> {
    val raw = context.getSharedPreferences(WA_PREFS, Context.MODE_PRIVATE)
        .getString(KEY_RECENT_WA, null) ?: return emptyList()
    return raw.split("||").mapNotNull { entry ->
        val parts = entry.split("::")
        if (parts.size >= 2 && parts[1].isNotBlank()) {
            WaRecipientOption(parts[0], parts[1], parts.getOrElse(2) { "Recent" })
        } else null
    }
}

private fun saveRecentWaRecipient(context: Context, opt: WaRecipientOption) {
    val prefs = context.getSharedPreferences(WA_PREFS, Context.MODE_PRIVATE)
    val existing = loadRecentWaRecipients(context).filterNot { it.phone == opt.phone }
    val next = (listOf(opt) + existing).take(5)
    val serialized = next.joinToString("||") { "${it.name.replace("::", " ")}::${it.phone}::${it.tag}" }
    prefs.edit().putString(KEY_RECENT_WA, serialized).apply()
}

private fun normalizeToE164Digits(countryCode: String, rawPhone: String): String {
    val cleanCode = countryCode.filter { it.isDigit() }
    val digits = rawPhone.filter { it.isDigit() }
    return when {
        digits.length > 10 && digits.startsWith(cleanCode) -> digits
        digits.length == 10 && cleanCode.isNotBlank() -> "$cleanCode$digits"
        else -> digits
    }
}

/**
 * Single-Customer Privacy-Safe Share Preview Modal:
 * Displays device intake photos, specs, grade, age, accessories, optional hardware badge/masked IMEI,
 * selling price, and optional quotation override (never alters inventory base price).
 */
@Composable
fun SingleCustomerSharePreviewDialog(
    device: PhoneDevice,
    vm: MobiCartViewModel,
    onPreviewPdf: (Uri, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val shopConfig by vm.shopConfig.collectAsState()
    val branches by vm.branches.collectAsState()
    val branch = branches.firstOrNull { it.id == device.branchId }

    var quotePriceText by remember(device.id) {
        mutableStateOf(device.targetSellPrice.takeIf { it > 0 }?.toLong()?.toString() ?: "")
    }
    var includeHardwareBadge by remember(device.id) { mutableStateOf(true) }
    var maskImei by remember(device.id) { mutableStateOf(true) }
    var previewPhoto by remember { mutableStateOf<Triple<String, String, List<String>>?>(null) }
    var showWhatsAppPicker by remember { mutableStateOf(false) }

    val quotedPrice = quotePriceText.toDoubleOrNull()?.takeIf { it > 0.0 } ?: device.targetSellPrice
    val devicePhotos = device.devicePhotoUrls.orEmpty().filter { it.isNotBlank() }
    val ageDays = ((System.currentTimeMillis() - device.purchasedAt).coerceAtLeast(0L) / 86_400_000L).toInt()
    val accessories = buildList {
        if (device.hasBox) add("Box")
        if (device.hasCharger) add("Charger")
        if (device.hasBill) add("Bill")
    }.ifEmpty { listOf("Device Only") }.joinToString(" • ")

    previewPhoto?.let { (url, title, urls) ->
        FullScreenPhotoDialog(url = url, title = title, galleryUrls = urls, onDismiss = { previewPhoto = null })
    }

    if (showWhatsAppPicker) {
        val defaultCaption = buildString {
            appendLine("*${shopConfig.shopName.ifBlank { "Prime Mobile Store" }} — Device Offer*")
            appendLine("Model: *${device.displayTitle()}* (${device.ram}/${device.storage})")
            appendLine("Grade: ${device.grade} | Accessories: $accessories")
            if (includeHardwareBadge) {
                val diag = device.safeDiagnosticReport()
                appendLine("Quality Check: ${diag.passedCount()}/13 Passed (Battery ${diag.batteryHealthPercent}%)")
            }
            appendLine("IMEI: ${if (maskImei) Formatters.maskImei(device.imei) else device.imei}")
            appendLine("Special Price: *${Formatters.currency(quotedPrice)}*")
            append("Reply to confirm or reserve!")
        }
        WhatsAppRecipientDialog(
            vm = vm,
            defaultCaption = defaultCaption,
            modeLabel = "Customer Quote PDF",
            onSendWhatsApp = { phoneE164, caption ->
                DocumentExporter.exportSingleCustomerQuotePdf(
                    context = context,
                    device = device,
                    quotedPrice = quotedPrice,
                    shop = shopConfig,
                    branch = branch,
                    includeHardwareBadge = includeHardwareBadge,
                    maskImei = maskImei
                ).onSuccess { uri ->
                    showWhatsAppPicker = false
                    DocumentExporter.sharePdfViaWhatsApp(context, uri, caption, phoneE164)
                }.onFailure {
                    vm.showMessage("PDF error: ${it.message}")
                }
            },
            onDismiss = { showWhatsAppPicker = false }
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(18.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Customer Share Preview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        Text("Privacy-safe • Excludes buy cost, KYC & internal notes", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PhotoGalleryStrip(
                        label = "Device Photographs (${devicePhotos.size})",
                        urls = devicePhotos,
                        emptyMessage = "No mobile photographs attached.",
                        onPhotoTap = { url, title -> previewPhoto = Triple(url, title, devicePhotos) }
                    )

                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(device.displayTitle(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("${device.ram} / ${device.storage} • ${device.color} • ${device.grade}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            Text("Accessories: $accessories • Age: ${ageDays}d in store", style = MaterialTheme.typography.bodySmall)
                            Text("IMEI: ${if (maskImei) Formatters.maskImei(device.imei) else device.imei}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            if (includeHardwareBadge) {
                                val diag = device.safeDiagnosticReport()
                                Text(
                                    "Hardware Check: ${diag.passedCount()}/13 Passed • Battery ${diag.batteryHealthPercent}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MobiColors.EmeraldSuccess,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                "Catalog Selling Price: ${Formatters.currency(device.targetSellPrice)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MobiColors.IndigoPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedTextField(
                        value = quotePriceText,
                        onValueChange = { quotePriceText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Quotation Price Override (₹) — does not edit inventory") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = includeHardwareBadge, onCheckedChange = { includeHardwareBadge = it })
                            Text("Hardware Badge", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = maskImei, onCheckedChange = { maskImei = it })
                            Text("Mask IMEI", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            DocumentExporter.exportSingleCustomerQuotePdf(
                                context = context,
                                device = device,
                                quotedPrice = quotedPrice,
                                shop = shopConfig,
                                branch = branch,
                                includeHardwareBadge = includeHardwareBadge,
                                maskImei = maskImei
                            ).onSuccess { uri ->
                                onPreviewPdf(uri, "Customer Quote — ${device.displayTitle()}")
                            }.onFailure { vm.showMessage("PDF error: ${it.message}") }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Quote PDF", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { showWhatsAppPicker = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send via WhatsApp", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Bulk Multi-Select Dealer Distribution Share Modal:
 * Supports Share Date & Offer Expiry Date, Dealer Distribution PDF, Excel (.xlsx), and Direct WhatsApp.
 */
@Composable
fun BulkDealerShareDialog(
    devices: List<PhoneDevice>,
    isFilteredSelection: Boolean,
    vm: MobiCartViewModel,
    onPreviewPdf: (Uri, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val shopConfig by vm.shopConfig.collectAsState()
    val branches by vm.branches.collectAsState()
    val selectedBranchId by vm.selectedBranchId.collectAsState()
    val activeBranch = branches.firstOrNull { it.id == selectedBranchId }

    var shareDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var shareExpiryDate by remember { mutableStateOf(System.currentTimeMillis() + 7L * 86_400_000L) }
    var showWhatsAppPicker by remember { mutableStateOf(false) }

    if (showWhatsAppPicker) {
        val defaultCaption = buildString {
            appendLine("*${shopConfig.shopName.ifBlank { "Prime Mobile Store" }} — Dealer Stock Sheet (${devices.size} Units)*")
            appendLine("Share Date: ${Formatters.date(shareDate)} | Valid Until: ${Formatters.date(shareExpiryDate)}")
            devices.take(5).forEach { d ->
                val wholesale = if (d.minSellingPrice > 0) d.minSellingPrice else d.targetSellPrice
                appendLine("• ${d.displayTitle()} (${d.ram}/${d.storage}, ${d.grade}) — Wholesale ${Formatters.currency(wholesale)}")
            }
            if (devices.size > 5) appendLine("...plus ${devices.size - 5} more unit(s) in attached PDF.")
            append("Please confirm holds/dispatch!")
        }
        WhatsAppRecipientDialog(
            vm = vm,
            defaultCaption = defaultCaption,
            modeLabel = "Dealer Distribution PDF (${devices.size} Units)",
            onSendWhatsApp = { phoneE164, caption ->
                DocumentExporter.exportDealerBulkStockPdf(
                    context = context,
                    devices = devices,
                    shop = shopConfig,
                    branch = activeBranch,
                    shareDateMillis = shareDate,
                    expiryDateMillis = shareExpiryDate
                ).onSuccess { uri ->
                    showWhatsAppPicker = false
                    DocumentExporter.sharePdfViaWhatsApp(context, uri, caption, phoneE164)
                }.onFailure {
                    vm.showMessage("PDF error: ${it.message}")
                }
            },
            onDismiss = { showWhatsAppPicker = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isFilteredSelection) "Share Selected Stock (${devices.size} Units)"
                else "Share Ready Stock (${devices.size} Units)",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Dealer PDF includes: IMEI | Model | Storage/RAM | Grade | Wholesale | Retail | Margin + Terms (excludes KYC/seller/internal notes).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MobiColors.TextMuted
                )
                ReusableDateField(
                    label = "Share Date",
                    millis = shareDate,
                    onDateSelected = { shareDate = it },
                    modifier = Modifier.fillMaxWidth()
                )
                ReusableDateField(
                    label = "Stock Offer Expiry Date",
                    millis = shareExpiryDate,
                    onDateSelected = { shareExpiryDate = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { showWhatsAppPicker = true },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                ) {
                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send via WhatsApp", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onDismiss()
                ExcelXlsxExporter.exportReadyStockXlsx(context, devices)
                    .onSuccess { uri ->
                        DocumentExporter.shareUri(
                            context,
                            uri,
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "Share Stock Excel (.xlsx)"
                        )
                    }
                    .onFailure { vm.showMessage("Excel export failed: ${it.message}") }
            }) {
                Icon(Icons.Default.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Excel (.xlsx)")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = {
                onDismiss()
                DocumentExporter.exportDealerBulkStockPdf(
                    context = context,
                    devices = devices,
                    shop = shopConfig,
                    branch = activeBranch,
                    shareDateMillis = shareDate,
                    expiryDateMillis = shareExpiryDate
                )
                    .onSuccess { uri -> onPreviewPdf(uri, "Dealer Stock Sheet (${devices.size} Units)") }
                    .onFailure { vm.showMessage("PDF error: ${it.message}") }
            }) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Dealer PDF")
            }
        }
    )
}

/**
 * WhatsApp Recipient Prompt supporting Customer Directory / Dealers & Ledger search,
 * recent recipient quick-picks, and manual phone entry with country code & digit validation.
 */
@Composable
fun WhatsAppRecipientDialog(
    vm: MobiCartViewModel,
    defaultCaption: String,
    modeLabel: String,
    onSendWhatsApp: (phoneE164Digits: String, caption: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val customers by vm.customers.collectAsState()
    val dealers by vm.dealers.collectAsState()

    val directoryContacts = remember(customers, dealers) {
        val fromDealers = dealers.filter { it.phone.isNotBlank() }.map {
            WaRecipientOption(it.shopName.ifBlank { it.contactPerson }, it.phone, "Dealer")
        }
        val fromCustomers = customers.filter { it.phone.isNotBlank() }.map {
            WaRecipientOption(it.name, it.phone, "Customer")
        }
        (fromDealers + fromCustomers).distinctBy { it.phone.filter { c -> c.isDigit() } }
    }
    val recentRecipients = remember { loadRecentWaRecipients(context) }

    var searchQuery by remember { mutableStateOf("") }
    var countryCode by remember { mutableStateOf("+91") }
    var phoneInput by remember { mutableStateOf("") }
    var selectedRecipientName by remember { mutableStateOf("") }
    var caption by remember(defaultCaption) { mutableStateOf(defaultCaption) }

    val filteredDirectory = remember(directoryContacts, searchQuery) {
        if (searchQuery.isBlank()) directoryContacts.take(15)
        else directoryContacts.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.phone.contains(searchQuery)
        }.take(20)
    }

    val rawDigits = phoneInput.filter { it.isDigit() }
    val normalizedE164 = normalizeToE164Digits(countryCode, phoneInput)
    val isPhoneValid = when {
        countryCode == "+91" -> rawDigits.length == 10 || (rawDigits.length == 12 && rawDigits.startsWith("91"))
        else -> rawDigits.length in 7..15
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(18.dp),
            color = Color.White
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("WhatsApp Recipient", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        Text("Attaching $modeLabel", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close") }
                }
                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (recentRecipients.isNotEmpty()) {
                        Text("Recent Recipients", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            recentRecipients.forEach { rec ->
                                FilterChip(
                                    selected = rawDigits.endsWith(rec.phone.filter { c -> c.isDigit() }.takeLast(10)),
                                    onClick = {
                                        val d = rec.phone.filter { c -> c.isDigit() }
                                        phoneInput = if (d.length >= 10) d.takeLast(10) else d
                                        selectedRecipientName = rec.name
                                    },
                                    label = { Text("${rec.name} (${rec.phone.takeLast(4)})", maxLines = 1) }
                                )
                            }
                        }
                    }

                    Text("1. Manual Phone Entry", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DropdownField(
                            label = "Code",
                            selected = countryCode,
                            options = listOf("+91", "+1", "+971", "+44", "+65"),
                            onSelected = { countryCode = it },
                            modifier = Modifier.weight(0.36f)
                        )
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = {
                                phoneInput = it.filter { c -> c.isDigit() || c == '+' }.take(15)
                                selectedRecipientName = ""
                            },
                            label = { Text("Phone Number (10-digit or E.164) *") },
                            isError = phoneInput.isNotBlank() && !isPhoneValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.weight(0.64f)
                        )
                    }
                    if (phoneInput.isNotBlank() && !isPhoneValid) {
                        Text(
                            if (countryCode == "+91") "Enter a valid 10-digit mobile number." else "Enter 7–15 digits.",
                            color = MobiColors.RoseDanger,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Text("2. Or Pick from Customer & Dealer Directory", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search customer or dealer name / phone...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (filteredDirectory.isEmpty()) {
                        Text("No matching contacts in directory — use manual entry above.", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                    } else {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF8FAFC),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(6.dp)) {
                                filteredDirectory.forEach { contact ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val d = contact.phone.filter { c -> c.isDigit() }
                                                phoneInput = if (d.length >= 10) d.takeLast(10) else d
                                                selectedRecipientName = contact.name
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(contact.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(contact.phone, style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                        }
                                        Surface(
                                            color = if (contact.tag == "Dealer") Color(0xFFE0E7FF) else Color(0xFFD1FAE5),
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                contact.tag,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = Color(0xFFE2E8F0))
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        label = { Text("Editable WhatsApp Caption") },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(0.8f).heightIn(min = 46.dp)
                    ) { Text("Cancel") }
                    Button(
                        enabled = isPhoneValid,
                        onClick = {
                            saveRecentWaRecipient(
                                context,
                                WaRecipientOption(
                                    name = selectedRecipientName.ifBlank { phoneInput },
                                    phone = phoneInput,
                                    tag = "Recent"
                                )
                            )
                            onSendWhatsApp(normalizedE164, caption)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        modifier = Modifier.weight(1.4f).heightIn(min = 46.dp)
                    ) {
                        Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send on WhatsApp", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
