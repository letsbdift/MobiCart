package com.mobicart.ui.screens.sales

import android.net.Uri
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mobicart.data.model.*
import com.mobicart.ui.components.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.Formatters

data class SoldPhoneRecord(
    val device: PhoneDevice,
    val saleTransaction: Transaction,
    val purchaseTransaction: Transaction?,
    val relatedLedgerEntries: List<LedgerEntry>,
    val totalPaidAmount: Double,
    val outstandingDueAmount: Double,
    val resolvedPaymentStatus: String
)

/**
 * Builds a deduplicated list of Sold phone records linking each sold device to its
 * purchase transaction, selling transaction, and live due/partial-payment ledger state.
 */
fun buildSoldPhoneRecords(
    devices: List<PhoneDevice>,
    transactions: List<Transaction>,
    ledgerEntries: List<LedgerEntry>
): List<SoldPhoneRecord> {
    val soldDevices = devices
        .filter { it.status == DeviceStatus.SOLD }
        .sortedByDescending { maxOf(it.soldAt, it.purchasedAt) }
        .distinctBy { dev ->
            val imeiKey = dev.imei.trim()
            if (imeiKey.isNotBlank()) "imei:$imeiKey" else "id:${dev.id}"
        }

    return soldDevices.map { dev ->
        val matchedSaleTxn = transactions.firstOrNull { txn ->
            txn.type == TransactionType.PHONE_SALE &&
                (txn.deviceId == dev.id ||
                    (dev.imei.isNotBlank() && txn.imei.split(",").any { it.trim() == dev.imei }))
        } ?: Transaction(
            id = "synth-${dev.id}",
            branchId = dev.branchId,
            type = TransactionType.PHONE_SALE,
            invoiceNumber = "INV-${dev.branchId.takeLast(4).uppercase()}-${dev.id.takeLast(4).uppercase().ifBlank { "SOLD" }}",
            deviceId = dev.id,
            imei = dev.imei,
            itemTitle = dev.displayTitle(),
            partyName = dev.soldToCustomerName.ifBlank { "Walk-in Customer" },
            partyPhone = dev.soldToCustomerPhone,
            amount = (dev.soldPrice - dev.discount).coerceAtLeast(0.0),
            discount = dev.discount,
            costBasis = dev.totalCost(),
            profit = dev.netProfit(),
            paidAmount = dev.paidAmount,
            cashAmount = dev.cashPaid,
            upiAmount = dev.upiPaid,
            dueAmount = ((dev.soldPrice - dev.discount).coerceAtLeast(0.0) - dev.paidAmount).coerceAtLeast(0.0),
            warrantyDays = dev.warrantyDays,
            paymentMode = dev.paymentMode,
            paymentStatus = dev.paymentStatus,
            timestamp = dev.soldAt.takeIf { it > 0L } ?: dev.purchasedAt
        )

        val matchedPurchaseTxn = transactions.firstOrNull { txn ->
            (txn.type == TransactionType.CUSTOMER_BUY || txn.type == TransactionType.DEALER_BUY) &&
                (txn.deviceId == dev.id || (dev.imei.isNotBlank() && txn.imei == dev.imei))
        }

        val relatedLedgers = ledgerEntries.filter { entry ->
            (entry.referenceId.isNotBlank() && entry.referenceId == matchedSaleTxn.id) ||
                (dev.imei.isNotBlank() &&
                    entry.imei.split(",").any { it.trim() == dev.imei } &&
                    entry.partyType == "Customer")
        }

        val openCustomerDues = relatedLedgers.filter { it.entryType == "Credit" && !it.settled }
        val settledCustomerDues = relatedLedgers.filter { it.entryType == "Credit" && it.settled }
        val netSellingAmt = matchedSaleTxn.amount.takeIf { it > 0.0 }
            ?: (dev.soldPrice - dev.discount).coerceAtLeast(0.0)

        val liveDue = when {
            openCustomerDues.isNotEmpty() -> openCustomerDues.sumOf { it.amount }.coerceAtLeast(0.0)
            settledCustomerDues.isNotEmpty() -> 0.0
            else -> matchedSaleTxn.dueAmount.coerceAtLeast(0.0)
        }
        val livePaid = (netSellingAmt - liveDue).coerceIn(0.0, netSellingAmt)
        val liveStatus = when {
            liveDue <= 0.0 -> PaymentStatus.PAID
            livePaid <= 0.0 -> PaymentStatus.DUE
            else -> PaymentStatus.PARTIAL
        }

        SoldPhoneRecord(
            device = dev,
            saleTransaction = matchedSaleTxn,
            purchaseTransaction = matchedPurchaseTxn,
            relatedLedgerEntries = relatedLedgers.sortedByDescending { it.timestamp },
            totalPaidAmount = livePaid,
            outstandingDueAmount = liveDue,
            resolvedPaymentStatus = liveStatus
        )
    }
}

@Composable
fun SoldPhonesScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val devices by vm.devices.collectAsState()
    val transactions by vm.transactions.collectAsState()
    val ledgerEntries by vm.ledgerEntries.collectAsState()
    val branches by vm.branches.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()

    val canSeeSellingPrice = activeRole.allowsFinancial(FinancialFieldPermission.SELLING_PRICE) || !isSeller
    val canSeeDues = activeRole.allowsFinancial(FinancialFieldPermission.OUTSTANDING_DUES)

    var search by remember { mutableStateOf("") }
    var paymentFilter by remember { mutableStateOf("All") }
    var dateFilter by remember { mutableStateOf(DateFilterState(DateRangePreset.ALL)) }
    var sortCol by remember { mutableStateOf<String?>("date") }
    var sortAsc by remember { mutableStateOf(false) }
    var activeRecord by remember { mutableStateOf<SoldPhoneRecord?>(null) }
    var previewPdf by remember { mutableStateOf<Pair<Uri, String>?>(null) }

    val allSoldRecords = remember(devices, transactions, ledgerEntries) {
        buildSoldPhoneRecords(devices, transactions, ledgerEntries)
    }

    val filteredRecords = remember(allSoldRecords, search, paymentFilter, dateFilter, sortCol, sortAsc) {
        val base = allSoldRecords.filter { rec ->
            val dev = rec.device
            val txn = rec.saleTransaction
            val matchPay = paymentFilter == "All" || rec.resolvedPaymentStatus == paymentFilter
            val matchDate = dateFilter.matches(txn.timestamp)
            val matchQuery = search.isBlank() ||
                dev.displayTitle().contains(search, ignoreCase = true) ||
                dev.imei.contains(search) ||
                txn.partyName.contains(search, ignoreCase = true) ||
                txn.partyPhone.contains(search) ||
                txn.invoiceNumber.contains(search, ignoreCase = true)
            matchPay && matchDate && matchQuery
        }
        val cmp = when (sortCol) {
            "name" -> compareBy<SoldPhoneRecord> { it.device.displayTitle().lowercase() }
            "brand" -> compareBy<SoldPhoneRecord> { it.device.brand.lowercase() }
            "imei" -> compareBy<SoldPhoneRecord> { it.device.imei }
            "sell" -> compareBy<SoldPhoneRecord> { it.saleTransaction.amount }
            "status" -> compareBy<SoldPhoneRecord> { it.resolvedPaymentStatus }
            else -> compareBy<SoldPhoneRecord> { it.saleTransaction.timestamp }
        }
        if (sortAsc) base.sortedWith(cmp) else base.sortedWith(cmp.reversed())
    }

    previewPdf?.let { (uri, title) ->
        PdfPreviewDialog(pdfUri = uri, title = title, onDismiss = { previewPdf = null })
    }

    activeRecord?.let { rec ->
        SoldDeviceDetailDialog(
            record = rec,
            vm = vm,
            onRequestPin = onRequestPin,
            onPreviewPdf = { uri, title -> previewPdf = uri to title },
            onDismiss = { activeRecord = null }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Sold Phones (${filteredRecords.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    if (canSeeSellingPrice) {
                        "Total Sales: ${Formatters.currency(filteredRecords.sumOf { it.saleTransaction.amount })} • Read-only archive"
                    } else {
                        "Completed sales & invoice register • Read-only"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MobiColors.TextMuted
                )
            }
        }

        DateFilterBar(state = dateFilter, onStateChange = { dateFilter = it })

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search IMEI, model, customer, phone, invoice #...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("All", PaymentStatus.PAID, PaymentStatus.PARTIAL, PaymentStatus.DUE).forEach { st ->
                FilterChip(selected = paymentFilter == st, onClick = { paymentFilter = st }, label = { Text(st) })
            }
        }

        if (filteredRecords.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No sold phones matching filters.", color = MobiColors.TextMuted)
            }
        } else {
            val soldCols = remember(canSeeSellingPrice, canSeeDues, isSeller) {
                buildList {
                    add(DataTableColumn("name", "Device Name", 170.dp))
                    add(DataTableColumn("brand", "Brand", 95.dp))
                    add(DataTableColumn("model", "Model", 120.dp, sortable = false))
                    add(DataTableColumn("imei", "IMEI / Serial", 140.dp))
                    add(DataTableColumn("customer", "Customer", 135.dp, sortable = false))
                    if (!isSeller) add(DataTableColumn("buy", "Buy Price", 105.dp, sortable = false, alignEnd = true))
                    if (canSeeSellingPrice) add(DataTableColumn("sell", "Selling Price", 115.dp, alignEnd = true))
                    if (canSeeDues) add(DataTableColumn("due", "Due", 95.dp, sortable = false, alignEnd = true))
                    add(DataTableColumn("status", "Status", 100.dp))
                    add(DataTableColumn("date", "Sold Date", 105.dp))
                    add(DataTableColumn("actions", "Actions", 168.dp, sortable = false))
                }
            }

            StandardDataTable(
                items = filteredRecords,
                columns = soldCols,
                sortColumnId = sortCol,
                sortAscending = sortAsc,
                onSortClick = { colId ->
                    if (sortCol == colId) sortAsc = !sortAsc else {
                        sortCol = colId
                        sortAsc = true
                    }
                },
                onRowClick = { activeRecord = it },
                keySelector = { it.device.id.ifBlank { it.saleTransaction.id } },
                modifier = Modifier.weight(1f)
            ) { rec, col ->
                val dev = rec.device
                val txn = rec.saleTransaction
                val branch = branches.firstOrNull { it.id == dev.branchId }
                when (col.id) {
                    "name" -> TableCellText(dev.displayTitle(), bold = true)
                    "brand" -> TableCellText(dev.brand)
                    "model" -> TableCellText(dev.model)
                    "imei" -> TableCellText(dev.imei, tabular = true)
                    "customer" -> TableCellText(txn.partyName)
                    "buy" -> TableCellText(Formatters.currency(dev.totalCost()), tabular = true)
                    "sell" -> TableCellText(Formatters.currency(txn.amount), bold = true, color = MobiColors.IndigoPrimary, tabular = true)
                    "due" -> TableCellText(
                        Formatters.currency(rec.outstandingDueAmount),
                        bold = rec.outstandingDueAmount > 0.0,
                        color = if (rec.outstandingDueAmount > 0.0) MobiColors.RoseDanger else MobiColors.EmeraldSuccess,
                        tabular = true
                    )
                    "status" -> StatusBadge(rec.resolvedPaymentStatus)
                    "date" -> TableCellText(Formatters.date(txn.timestamp), tabular = true, color = MobiColors.TextMuted)
                    "actions" -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { activeRecord = rec },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("View", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                        FilledTonalButton(
                            onClick = {
                                DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, branch, isThermal80mm = false)
                                    .onSuccess { uri -> previewPdf = uri to "Invoice ${txn.invoiceNumber}" }
                                    .onFailure { vm.showMessage("Invoice error: ${it.message}") }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.heightIn(min = 36.dp)
                        ) { Text("Invoice", maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}

@Composable
fun SoldDeviceDetailDialog(
    record: SoldPhoneRecord,
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit,
    onPreviewPdf: (Uri, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val dev = record.device
    val txn = record.saleTransaction
    val purchaseTxn = record.purchaseTransaction
    val branches by vm.branches.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val isSeller by vm.isSellerRole.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()
    val branch = branches.firstOrNull { it.id == dev.branchId }

    val canSeeSellingPrice = activeRole.allowsFinancial(FinancialFieldPermission.SELLING_PRICE) || !isSeller
    val canSeeDues = activeRole.allowsFinancial(FinancialFieldPermission.OUTSTANDING_DUES)
    val canSeePurchaseCost = !isSeller && (activeRole.allowsFinancial(FinancialFieldPermission.PURCHASE_AMOUNT) || isPinUnlocked)
    val canSeeProfit = !isSeller && (activeRole.allowsFinancial(FinancialFieldPermission.PROFIT_MARGIN) || isPinUnlocked)

    var zoomedPhoto by remember { mutableStateOf<Triple<String, String, List<String>>?>(null) }
    zoomedPhoto?.let { (url, title, urls) ->
        FullScreenPhotoDialog(url = url, title = title, galleryUrls = urls, onDismiss = { zoomedPhoto = null })
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.91f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(dev.displayTitle(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Sold Record (Read-Only) • IMEI ${dev.imei}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MobiColors.TextMuted
                        )
                    }
                    StatusBadge(record.resolvedPaymentStatus)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                }
                HorizontalDivider()

                // Read-Only Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Mobile Specs
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Mobile Specifications", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DetailMetricLine("Brand & Model", "${dev.brand} ${dev.model}")
                            DetailMetricLine("Specs", "${dev.ram} / ${dev.storage} • ${dev.color}")
                            DetailMetricLine("IMEI", dev.imei)
                            if (dev.imei2.isNotBlank()) DetailMetricLine("IMEI 2", dev.imei2)
                            DetailMetricLine("Condition Grade", dev.grade)
                            DetailMetricLine("Branch", vm.branchName(dev.branchId))
                            DetailMetricLine("Warranty", "${txn.warrantyDays} Days")
                        }
                    }

                    // Photographs (Device, KYC, Signature) - strictly read-only viewing + zoom lightbox
                    val deviceUrls = dev.devicePhotoUrls.orEmpty().filter { it.isNotBlank() }
                    val kycUrls = dev.kycImageUrls.orEmpty().filter { it.isNotBlank() }
                    PhotoGalleryStrip(
                        label = "Mobile Photographs",
                        urls = deviceUrls,
                        emptyMessage = "No mobile photos archived.",
                        onPhotoTap = { url, title -> zoomedPhoto = Triple(url, title, deviceUrls) }
                    )
                    PhotoGalleryStrip(
                        label = "KYC / ID Proof Photos",
                        urls = kycUrls,
                        emptyMessage = "No KYC ID proof photos archived.",
                        onPhotoTap = { url, title -> zoomedPhoto = Triple(url, title, kycUrls) }
                    )
                    if (dev.sellerSignatureUrl.isNotBlank()) {
                        val sigUrls = listOf(dev.sellerSignatureUrl)
                        PhotoGalleryStrip(
                            label = "Digital Signature",
                            urls = sigUrls,
                            emptyMessage = "",
                            onPhotoTap = { url, title -> zoomedPhoto = Triple(url, title, sigUrls) }
                        )
                    }

                    // Selling & Customer Details
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Selling & Customer Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DetailMetricLine("Invoice Number", txn.invoiceNumber)
                            DetailMetricLine("Selling Date", Formatters.dateTime(txn.timestamp))
                            DetailMetricLine("Customer Name", txn.partyName)
                            DetailMetricLine("Customer Phone", txn.partyPhone)
                            if (txn.gstNumber.isNotBlank()) DetailMetricLine("GSTIN", txn.gstNumber)
                            DetailMetricLine("Payment Mode", txn.paymentMode)
                            DetailMetricLine("Payment Status", record.resolvedPaymentStatus)
                            if (canSeeSellingPrice) {
                                DetailMetricLine("Gross Sell Price", Formatters.currency(dev.soldPrice.takeIf { it > 0.0 } ?: txn.amount))
                                if (txn.discount > 0.0) {
                                    DetailMetricLine("Discount", "-${Formatters.currency(txn.discount)}")
                                }
                                DetailMetricLine("Net Selling Amount", Formatters.currency(txn.amount), MobiColors.IndigoPrimary)
                            }
                            if (canSeeDues) {
                                DetailMetricLine("Paid Amount", Formatters.currency(record.totalPaidAmount), MobiColors.EmeraldSuccess)
                                DetailMetricLine(
                                    "Outstanding Due",
                                    Formatters.currency(record.outstandingDueAmount),
                                    if (record.outstandingDueAmount > 0.0) MobiColors.RoseDanger else MobiColors.EmeraldSuccess
                                )
                            }
                            if (canSeeProfit) {
                                DetailMetricLine(
                                    "Net Profit",
                                    Formatters.currency(txn.profit),
                                    if (txn.profit >= 0.0) MobiColors.EmeraldSuccess else MobiColors.RoseDanger
                                )
                            } else if (!isSeller) {
                                TextButton(onClick = { onRequestPin {} }) {
                                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Unlock PIN to view Purchase Cost & Profit")
                                }
                            }
                        }
                    }

                    // Original Purchase Details
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Original Purchase Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DetailMetricLine("Purchase Date", Formatters.date(dev.purchasedAt))
                            DetailMetricLine("Source", "${dev.sourceType} (${dev.dealerName.ifBlank { dev.customerName }.ifBlank { "-" }})")
                            if (purchaseTxn != null) {
                                DetailMetricLine("Purchase Ref #", purchaseTxn.invoiceNumber)
                            }
                            if (dev.customerPhone.isNotBlank()) {
                                DetailMetricLine("Seller Contact", dev.customerPhone)
                            }
                            if (canSeePurchaseCost) {
                                DetailMetricLine("Buy Price", Formatters.currency(dev.buyPrice))
                                DetailMetricLine("Repair Cost", Formatters.currency(dev.repairCost))
                                DetailMetricLine("Total Cost Basis", Formatters.currency(dev.totalCost()))
                            }
                        }
                    }

                    // Linked Transaction & Ledger History
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Transaction & Payment History", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            if (purchaseTxn != null) {
                                Text(
                                    "• ${purchaseTxn.type} (${purchaseTxn.invoiceNumber}) on ${Formatters.dateTime(purchaseTxn.timestamp)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                "• Sale (${txn.invoiceNumber}) on ${Formatters.dateTime(txn.timestamp)} — ${record.resolvedPaymentStatus}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            record.relatedLedgerEntries.forEach { ledger ->
                                Text(
                                    "• Ledger (${ledger.entryType}): ${Formatters.currency(ledger.amount)} • ${Formatters.dateTime(ledger.timestamp)} — ${ledger.description}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MobiColors.TextMuted
                                )
                            }
                        }
                    }
                }

                HorizontalDivider()
                // Invoice Download / Print / Share Footer
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, branch, isThermal80mm = false)
                                    .onSuccess { uri -> onPreviewPdf(uri, "Invoice ${txn.invoiceNumber}") }
                                    .onFailure { vm.showMessage("Invoice error: ${it.message}") }
                            }
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("View / Download Invoice")
                        }
                        OutlinedButton(
                            onClick = {
                                DocumentExporter.shareText(
                                    context,
                                    DocumentExporter.buildSaleBillWhatsAppText(txn, dev, shopConfig),
                                    "Share Bill on WhatsApp"
                                )
                            }
                        ) {
                            Text("WhatsApp")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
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
                        TextButton(onClick = onDismiss) { Text("Close") }
                    }
                }
            }
        }
    }
}
