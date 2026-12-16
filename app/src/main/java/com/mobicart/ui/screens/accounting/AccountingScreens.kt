package com.mobicart.ui.screens.accounting

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters

@Composable
fun DealersLedgerScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit
) {
    val dealers by vm.dealers.collectAsState()
    val ledgerEntries by vm.ledgerEntries.collectAsState()

    var showAddDealer by remember { mutableStateOf(false) }
    var paymentDealer by remember { mutableStateOf<Dealer?>(null) }
    var selectedDealerFilter by remember { mutableStateOf<Dealer?>(null) }

    if (showAddDealer) {
        var shopName by remember { mutableStateOf("") }
        var contact by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var gstin by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDealer = false },
            title = { Text("Add B2B Dealer", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = shopName, onValueChange = { shopName = it }, label = { Text("Shop / Firm Name *") }, singleLine = true)
                    OutlinedTextField(value = contact, onValueChange = { contact = it }, label = { Text("Contact Person") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone *") }, singleLine = true)
                    OutlinedTextField(value = gstin, onValueChange = { gstin = it }, label = { Text("GSTIN (Optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (shopName.isBlank() || phone.isBlank()) {
                        vm.showMessage("Enter dealer shop name and phone.")
                        return@Button
                    }
                    vm.saveDealer(Dealer(shopName = shopName, contactPerson = contact, phone = phone, gstin = gstin)) {
                        showAddDealer = false
                    }
                }) { Text("Save Dealer") }
            },
            dismissButton = { TextButton(onClick = { showAddDealer = false }) { Text("Cancel") } }
        )
    }

    paymentDealer?.let { d ->
        var amtText by remember { mutableStateOf(d.currentBalance.toLong().toString()) }
        var mode by remember { mutableStateOf(PaymentMode.BANK) }
        var note by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { paymentDealer = null },
            title = { Text("Record Dealer Payment", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dealer: ${d.shopName}", fontWeight = FontWeight.SemiBold)
                    Text("Outstanding Balance: ${Formatters.currency(d.currentBalance)}", color = MobiColors.RoseDanger)
                    OutlinedTextField(
                        value = amtText,
                        onValueChange = { amtText = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Payment Amount (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    DropdownField("Mode", mode, PaymentMode.ALL, { mode = it })
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Reference / UTR Note") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val amt = amtText.toDoubleOrNull() ?: 0.0
                    if (amt > 0) {
                        onRequestPin {
                            vm.recordDealerPayment(d, amt, mode, note)
                            paymentDealer = null
                        }
                    }
                }) { Text("Confirm Payment") }
            },
            dismissButton = { TextButton(onClick = { paymentDealer = null }) { Text("Cancel") } }
        )
    }

    val dealerLedger = remember(ledgerEntries, selectedDealerFilter) {
        val base = ledgerEntries.filter { it.partyType == "Dealer" }
        selectedDealerFilter?.let { d -> base.filter { it.partyId == d.id } } ?: base
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Dealers & Ledger", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = {
                onRequestPin { showAddDealer = true }
            }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add Dealer")
            }
        }
        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(dealers, key = { it.id }) { dealer ->
                ElevatedCard(
                    onClick = { selectedDealerFilter = if (selectedDealerFilter?.id == dealer.id) null else dealer },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(dealer.shopName, fontWeight = FontWeight.Bold)
                                Text("${dealer.contactPerson} • ${dealer.phone}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Payable", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                Text(
                                    Formatters.currency(dealer.currentBalance),
                                    fontWeight = FontWeight.Bold,
                                    color = if (dealer.currentBalance > 0) MobiColors.RoseDanger else MobiColors.EmeraldSuccess
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Bought: ${Formatters.currency(dealer.totalPurchased)} | Paid: ${Formatters.currency(dealer.totalPaid)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.TextMuted
                            )
                            TextButton(onClick = { paymentDealer = dealer }) { Text("Record Pay") }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(6.dp))
                Text(
                    selectedDealerFilter?.let { "Ledger: ${it.shopName}" } ?: "Recent Dealer Ledger Entries",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            items(dealerLedger, key = { it.id }) { entry ->
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.partyName, fontWeight = FontWeight.SemiBold)
                            Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            Text("${entry.paymentMode} • ${Formatters.dateTime(entry.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val isDebit = entry.entryType == "Debit"
                            Text(
                                (if (isDebit) "- " else "+ ") + Formatters.currency(entry.amount),
                                fontWeight = FontWeight.Bold,
                                color = if (isDebit) MobiColors.EmeraldSuccess else MobiColors.AmberWarning
                            )
                            Text(entry.entryType, style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DuesManagementScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit
) {
    val ledgerEntries by vm.ledgerEntries.collectAsState()
    var tabIndex by remember { mutableStateOf(0) } // 0 = Customer Receivables, 1 = Dealer Payables

    val receivables = remember(ledgerEntries) {
        ledgerEntries.filter { !it.settled && it.partyType == "Customer" }
    }
    val payables = remember(ledgerEntries) {
        ledgerEntries.filter { !it.settled && it.partyType != "Customer" && it.entryType == "Credit" }
    }
    val list = if (tabIndex == 0) receivables else payables
    val now = System.currentTimeMillis()

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Dues Management", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))

        TabRow(selectedTabIndex = tabIndex) {
            Tab(
                selected = tabIndex == 0,
                onClick = { tabIndex = 0 },
                text = { Text("Receivables (${receivables.size})") }
            )
            Tab(
                selected = tabIndex == 1,
                onClick = { tabIndex = 1 },
                text = { Text("Payables (${payables.size})") }
            )
        }
        Spacer(Modifier.height(10.dp))

        if (list.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text("No pending dues in this category!", modifier = Modifier.padding(16.dp))
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(list, key = { it.id }) { entry ->
                    val overdue = entry.dueDate > 0L && entry.dueDate < now
                    ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.partyName, fontWeight = FontWeight.Bold)
                                Text(entry.description, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                                Text(
                                    "Due: ${Formatters.date(entry.dueDate)}" + if (overdue) " (OVERDUE)" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (overdue) MobiColors.RoseDanger else MobiColors.TextMuted,
                                    fontWeight = if (overdue) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(Formatters.currency(entry.amount), fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                                TextButton(onClick = {
                                    onRequestPin { vm.settleDue(entry) }
                                }) { Text("Mark Settled") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PendingItemsScreen(vm: MobiCartViewModel) {
    val pendingItems by vm.pendingItems.collectAsState()
    var filterCat by remember { mutableStateOf("All") }
    var showAddDialog by remember { mutableStateOf(false) }

    if (showAddDialog) {
        var deviceTitle by remember { mutableStateOf("") }
        var imei by remember { mutableStateOf("") }
        var category by remember { mutableStateOf(PendingCategory.REPAIR_PARTS) }
        var desc by remember { mutableStateOf("") }
        var estCost by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Pending Item", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField("Category", category, PendingCategory.ALL, { category = it })
                    OutlinedTextField(value = deviceTitle, onValueChange = { deviceTitle = it }, label = { Text("Device Model *") }, singleLine = true)
                    OutlinedTextField(value = imei, onValueChange = { imei = it }, label = { Text("IMEI") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Pending Reason *") })
                    OutlinedTextField(
                        value = estCost,
                        onValueChange = { estCost = it.filter { c -> c.isDigit() } },
                        label = { Text("Estimated Cost (₹)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (deviceTitle.isBlank() || desc.isBlank()) return@Button
                    vm.addPendingItem(
                        PendingItem(
                            deviceTitle = deviceTitle,
                            imei = imei,
                            category = category,
                            description = desc,
                            estimatedCost = estCost.toDoubleOrNull() ?: 0.0
                        )
                    )
                    showAddDialog = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    val filtered = remember(pendingItems, filterCat) {
        pendingItems.filter { !it.resolved && (filterCat == "All" || it.category == filterCat) }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pending Items (${filtered.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Add")
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + PendingCategory.ALL) { cat ->
                FilterChip(selected = filterCat == cat, onClick = { filterCat = cat }, label = { Text(cat) })
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(filtered, key = { it.id }) { item ->
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.category, style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning, fontWeight = FontWeight.Bold)
                            Text(item.deviceTitle, fontWeight = FontWeight.Bold)
                            Text(item.description, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            if (item.estimatedCost > 0) {
                                Text("Est. Cost: ${Formatters.currency(item.estimatedCost)}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        FilledTonalButton(onClick = { vm.resolvePendingItem(item) }) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resolve")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KycManagementScreen(vm: MobiCartViewModel) {
    val devices by vm.devices.collectAsState()
    var search by remember { mutableStateOf("") }

    val kycDevices = remember(devices, search) {
        devices.filter {
            it.sourceType == "Customer" && (search.isBlank() ||
                it.customerName.contains(search, ignoreCase = true) ||
                it.customerPhone.contains(search) ||
                it.imei.contains(search) ||
                it.kycDocNumber.contains(search, ignoreCase = true))
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("KYC & Agreements Vault (${kycDevices.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search customer, phone, ID #, or IMEI...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(kycDevices, key = { it.id }) { dev ->
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(dev.customerName.ifBlank { "Walk-in Customer" }, fontWeight = FontWeight.Bold)
                            Surface(
                                color = if (dev.kycComplete) MobiColors.EmeraldSuccess.copy(alpha = 0.14f) else MobiColors.RoseDanger.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    if (dev.kycComplete) "KYC Verified" else "KYC Incomplete",
                                    color = if (dev.kycComplete) MobiColors.EmeraldSuccess else MobiColors.RoseDanger,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text("${dev.displayTitle()} • IMEI: ${dev.imei}", style = MaterialTheme.typography.bodySmall)
                        Text("Phone: ${dev.customerPhone} • ${dev.kycDocType}: ${dev.kycDocNumber.ifBlank { "Not entered" }}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                        if (dev.kycImageUrls.isNotEmpty() || dev.devicePhotoUrls.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(dev.kycImageUrls + dev.devicePhotoUrls) { url ->
                                    AsyncImage(
                                        model = url,
                                        contentDescription = "KYC/Device image",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                }
                            }
                        }
                        if (!dev.kycComplete) {
                            TextButton(onClick = { vm.updateDevice(dev.copy(kycComplete = true), "KYC marked verified") }) {
                                Text("Mark KYC Complete")
                            }
                        }
                    }
                }
            }
        }
    }
}
