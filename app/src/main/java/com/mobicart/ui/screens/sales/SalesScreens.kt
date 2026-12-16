package com.mobicart.ui.screens.sales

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.*
import com.mobicart.ui.components.*
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.Formatters

@Composable
fun SellPhoneScreen(
    vm: MobiCartViewModel,
    preselectedDeviceId: String?,
    onRequestPin: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val devices by vm.devices.collectAsState()
    val branches by vm.branches.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val isPinUnlocked by vm.isPinUnlocked.collectAsState()

    val sellable = remember(devices) {
        devices.filter { it.status == DeviceStatus.IN_STOCK || it.status == DeviceStatus.RESERVED }
    }

    var selectedDeviceId by remember(sellable, preselectedDeviceId) {
        mutableStateOf(
            preselectedDeviceId?.takeIf { id -> sellable.any { it.id == id } }
                ?: sellable.firstOrNull()?.id.orEmpty()
        )
    }
    val selectedDevice = sellable.firstOrNull { it.id == selectedDeviceId }

    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var sellPriceText by remember(selectedDeviceId) {
        mutableStateOf(selectedDevice?.targetSellPrice?.takeIf { it > 0 }?.toLong()?.toString() ?: "")
    }
    var discountText by remember { mutableStateOf("0") }
    var paymentMode by remember { mutableStateOf(PaymentMode.UPI) }
    var paymentStatus by remember { mutableStateOf(PaymentStatus.PAID) }
    var paidNowText by remember { mutableStateOf("") }
    var dueDaysText by remember { mutableStateOf("7") }
    var showScanner by remember { mutableStateOf(false) }
    var completedSale by remember { mutableStateOf<Pair<Transaction, PhoneDevice>?>(null) }

    if (showScanner) {
        ImeiScannerDialog(
            title = "Scan Phone IMEI to Sell",
            onImeiScanned = { scanned ->
                showScanner = false
                val match = sellable.firstOrNull { it.imei == scanned }
                if (match != null) {
                    selectedDeviceId = match.id
                    vm.showMessage("Loaded ${match.displayTitle()}")
                } else {
                    vm.showMessage("No in-stock phone found with IMEI $scanned")
                }
            },
            onDismiss = { showScanner = false }
        )
    }

    completedSale?.let { (txn, dev) ->
        AlertDialog(
            onDismissRequest = { completedSale = null },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MobiColors.EmeraldSuccess) },
            title = { Text("Sale Complete!", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Invoice: ${txn.invoiceNumber}", fontWeight = FontWeight.SemiBold)
                    Text("Device: ${txn.itemTitle}")
                    Text("Customer: ${txn.partyName}")
                    Text("Net Amount: ${Formatters.currency(txn.amount)}")
                    if (isPinUnlocked) {
                        Text("Net Profit: ${Formatters.currency(txn.profit)}", color = MobiColors.EmeraldSuccess, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val branch = branches.firstOrNull { it.id == txn.branchId }
                    DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, branch)
                        .onSuccess { uri ->
                            DocumentExporter.shareUri(context, uri, "application/pdf", "Share Invoice ${txn.invoiceNumber}")
                        }
                        .onFailure { vm.showMessage("Invoice error: ${it.message}") }
                }) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share PDF Invoice")
                }
            },
            dismissButton = {
                TextButton(onClick = { completedSale = null }) { Text("Done") }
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Sell Phone & Invoice", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = { showScanner = true }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Scan IMEI")
            }
        }

        if (sellable.isEmpty()) {
            Card { Text("No in-stock devices available to sell in this branch.", modifier = Modifier.padding(16.dp)) }
            return@Column
        }

        DropdownField(
            label = "Select In-Stock Device",
            selected = selectedDevice?.let { "${it.displayTitle()} (${it.imei.takeLast(6)})" } ?: "",
            options = sellable.map { "${it.displayTitle()} (${it.imei.takeLast(6)})" },
            onSelected = { label ->
                sellable.firstOrNull { "${it.displayTitle()} (${it.imei.takeLast(6)})" == label }
                    ?.let { selectedDeviceId = it.id }
            }
        )

        selectedDevice?.let { dev ->
            val sellPrice = sellPriceText.toDoubleOrNull() ?: 0.0
            val discount = discountText.toDoubleOrNull() ?: 0.0
            val netSale = (sellPrice - discount).coerceAtLeast(0.0)
            val estProfit = netSale - dev.totalCost()

            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(dev.displayTitle(), fontWeight = FontWeight.Bold)
                        GradeBadge(dev.grade)
                    }
                    Text("IMEI: ${dev.imei} • ${vm.branchName(dev.branchId)}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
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

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Buyer & Billing Details", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                    label = { Text("Customer Phone *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = sellPriceText,
                        onValueChange = { sellPriceText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Selling Price (₹) *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = discountText,
                        onValueChange = { discountText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Discount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Pay Mode", paymentMode, PaymentMode.ALL, { paymentMode = it }, Modifier.weight(1f))
                    DropdownField("Status", paymentStatus, PaymentStatus.ALL, { paymentStatus = it }, Modifier.weight(1f))
                }
                if (paymentStatus == PaymentStatus.PARTIAL || paymentStatus == PaymentStatus.DUE) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (paymentStatus == PaymentStatus.PARTIAL) {
                            OutlinedTextField(
                                value = paidNowText,
                                onValueChange = { paidNowText = it.filter { c -> c.isDigit() || c == '.' } },
                                label = { Text("Paid Now (₹)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = dueDaysText,
                            onValueChange = { dueDaysText = it.filter { c -> c.isDigit() } },
                            label = { Text("Due Days") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        Button(
            enabled = selectedDevice != null,
            onClick = {
                val dev = selectedDevice ?: return@Button
                val sell = sellPriceText.toDoubleOrNull() ?: 0.0
                val disc = discountText.toDoubleOrNull() ?: 0.0
                if (customerName.isBlank() || sell <= 0.0) {
                    vm.showMessage("Enter customer name and selling price.")
                    return@Button
                }
                val net = (sell - disc).coerceAtLeast(0.0)
                val paid = when (paymentStatus) {
                    PaymentStatus.PAID -> net
                    PaymentStatus.DUE -> 0.0
                    else -> paidNowText.toDoubleOrNull() ?: 0.0
                }
                vm.sellDevice(
                    device = dev,
                    customerName = customerName,
                    customerPhone = customerPhone,
                    sellingPrice = sell,
                    discount = disc,
                    paidAmount = paid,
                    paymentMode = paymentMode,
                    dueDays = dueDaysText.toIntOrNull() ?: 7
                ) { txn ->
                    completedSale = txn to dev
                    customerName = ""
                    customerPhone = ""
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Default.ReceiptLong, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Complete Sale & Generate Invoice")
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
        Text("SIM Sales & Activations", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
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
                    DropdownField("Mode", paymentMode, PaymentMode.ALL, { paymentMode = it }, Modifier.weight(1f))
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

    var search by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("All") }

    val filtered = remember(transactions, search, typeFilter) {
        transactions.filter { t ->
            val mt = typeFilter == "All" || t.type == typeFilter
            val mq = search.isBlank() ||
                t.itemTitle.contains(search, ignoreCase = true) ||
                t.partyName.contains(search, ignoreCase = true) ||
                t.imei.contains(search) ||
                t.invoiceNumber.contains(search, ignoreCase = true)
            mt && mq
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Sales & Transaction History (${filtered.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search invoice #, IMEI, model, or party...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All", TransactionType.PHONE_SALE, TransactionType.CUSTOMER_BUY, TransactionType.DEALER_BUY)) { tp ->
                FilterChip(selected = typeFilter == tp, onClick = { typeFilter = tp }, label = { Text(tp) })
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { txn ->
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${txn.invoiceNumber} • ${txn.type}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                            Text(Formatters.dateTime(txn.timestamp), style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                        Text(txn.itemTitle, fontWeight = FontWeight.SemiBold)
                        Text("${txn.partyName} • IMEI: ${txn.imei.ifBlank { "-" }} • ${vm.branchName(txn.branchId)}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Amount: ${Formatters.currency(txn.amount)} (${txn.paymentStatus})", fontWeight = FontWeight.Bold)
                                if (txn.type == TransactionType.PHONE_SALE) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Profit: ", style = MaterialTheme.typography.labelSmall)
                                        PinProtectedAmount(
                                            amount = txn.profit,
                                            isUnlocked = isPinUnlocked,
                                            onRequestUnlock = { onRequestPin {} },
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                            if (txn.type == TransactionType.PHONE_SALE) {
                                TextButton(onClick = {
                                    val dev = devices.firstOrNull { it.id == txn.deviceId }
                                    val br = branches.firstOrNull { it.id == txn.branchId }
                                    DocumentExporter.exportSaleInvoicePdf(context, txn, dev, shopConfig, br)
                                        .onSuccess { uri ->
                                            DocumentExporter.shareUri(context, uri, "application/pdf", "Share Invoice ${txn.invoiceNumber}")
                                        }
                                }) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Invoice")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
