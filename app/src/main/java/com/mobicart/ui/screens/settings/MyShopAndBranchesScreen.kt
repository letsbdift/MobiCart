package com.mobicart.ui.screens.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mobicart.BuildConfig
import com.mobicart.data.model.Branch
import com.mobicart.data.model.SubscriptionPlan
import com.mobicart.data.model.UserRole
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.DocumentExporter
import com.mobicart.util.Formatters
import com.mobicart.util.GeminiModelManager
import kotlinx.coroutines.launch

@Composable
fun CustomerDirectoryScreen(vm: MobiCartViewModel) {
    val customers by vm.customers.collectAsState()
    var search by remember { mutableStateOf("") }

    val filtered = remember(customers, search) {
        customers.filter {
            search.isBlank() ||
                it.name.contains(search, ignoreCase = true) ||
                it.phone.contains(search)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Customer Directory (${filtered.size})", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search customer name or phone...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { "${it.name}_${it.phone}" }) { c ->
                ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, fontWeight = FontWeight.Bold)
                            Text(c.phone.ifBlank { "No phone" }, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                            Text(
                                "Sold to: ${c.devicesSoldToCount} | Bought from: ${c.devicesBoughtFromCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MobiColors.TextMuted
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Formatters.currency(c.totalSpend), fontWeight = FontWeight.Bold, color = MobiColors.IndigoPrimary)
                            if (c.pendingDue > 0) {
                                Text("Due: ${Formatters.currency(c.pendingDue)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.RoseDanger)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MyShopAndBranchesScreen(
    vm: MobiCartViewModel,
    onRequestPin: (() -> Unit) -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shopConfig by vm.shopConfig.collectAsState()
    val metrics by vm.dashboardMetrics.collectAsState()
    val branches by vm.branches.collectAsState()
    val transfers by vm.stockTransfers.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val isSuperAdmin = UserRole.isSuperAdminOrOwner(currentUser?.role)
    val activeModel by GeminiModelManager.activeModelFlow.collectAsState()

    var shopName by remember(shopConfig) { mutableStateOf(shopConfig.shopName) }
    var ownerName by remember(shopConfig) { mutableStateOf(shopConfig.ownerName) }
    var gstin by remember(shopConfig) { mutableStateOf(shopConfig.gstin) }
    var phone by remember(shopConfig) { mutableStateOf(shopConfig.phone) }
    var address by remember(shopConfig) { mutableStateOf(shopConfig.address) }
    var invoiceFooter by remember(shopConfig) { mutableStateOf(shopConfig.invoiceFooter) }
    var staffPin by remember(shopConfig) { mutableStateOf(shopConfig.staffPin) }
    var defaultWarranty by remember(shopConfig) { mutableStateOf(shopConfig.defaultWarrantyDays.toString()) }
    var defaultPrintFormat by remember(shopConfig) { mutableStateOf(shopConfig.defaultPrintFormat) }
    var subscriptionPlan by remember(shopConfig) { mutableStateOf(shopConfig.subscriptionPlan) }
    var backupPassphrase by remember { mutableStateOf("mobicart2026") }
    var geminiKey by remember { mutableStateOf(GeminiModelManager.getApiKey(context)) }
    var showAddBranch by remember { mutableStateOf(false) }

    // SAF Google Drive / Local Storage Backup Creator (.mbk)
    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                vm.buildEncryptedBackupString(backupPassphrase).onSuccess { enc ->
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(enc.toByteArray(Charsets.UTF_8))
                        }
                        vm.showMessage("Encrypted backup saved successfully!")
                    } catch (e: Exception) {
                        vm.showMessage("Save failed: ${e.message}")
                    }
                }.onFailure { vm.showMessage("Backup failed: ${it.message}") }
            }
        }
    }

    // SAF Google Drive / Local Storage Restore Picker
    val restoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                    vm.restoreEncryptedBackup(raw, backupPassphrase)
                } catch (e: Exception) {
                    vm.showMessage("Read backup failed: ${e.message}")
                }
            }
        }
    }

    if (showAddBranch && isSuperAdmin) {
        var bName by remember { mutableStateOf("") }
        var bCode by remember { mutableStateOf("") }
        var bPhone by remember { mutableStateOf("") }
        var bAddress by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddBranch = false },
            title = { Text("Add Store Branch", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bName, onValueChange = { bName = it }, label = { Text("Branch Name *") }, singleLine = true)
                    OutlinedTextField(value = bCode, onValueChange = { bCode = it }, label = { Text("Branch Code (e.g. BLR-04) *") }, singleLine = true)
                    OutlinedTextField(value = bPhone, onValueChange = { bPhone = it }, label = { Text("Phone") }, singleLine = true)
                    OutlinedTextField(value = bAddress, onValueChange = { bAddress = it }, label = { Text("Address") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (bName.isBlank() || bCode.isBlank()) return@Button
                    vm.saveBranch(Branch(name = bName, code = bCode, phone = bPhone, address = bAddress)) {
                        showAddBranch = false
                    }
                }) { Text("Create Branch") }
            },
            dismissButton = { TextButton(onClick = { showAddBranch = false }) { Text("Cancel") } }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("My Shop, Backup & Plan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // Signed-in Profile Card
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(currentUser?.name ?: "Guest", fontWeight = FontWeight.Bold)
                    Text("${currentUser?.role ?: ""} • ${currentUser?.email?.ifBlank { currentUser?.phone } ?: ""}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                }
                OutlinedButton(onClick = onLogout) {
                    Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Sign Out")
                }
            }
        }

        // Subscription & Plan Management
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Subscription & Plan Management", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Monthly Purchases: ${metrics.monthlyPurchaseCount}" +
                        if (subscriptionPlan == SubscriptionPlan.BASIC) " / 45 (Basic Cap)" else " (Unlimited)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MobiColors.TealAccent,
                    fontWeight = FontWeight.SemiBold
                )
                DropdownField("Active Plan", subscriptionPlan, SubscriptionPlan.ALL, { subscriptionPlan = it })
                Button(
                    onClick = {
                        vm.saveShopConfig(shopConfig.copy(subscriptionPlan = subscriptionPlan))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Update Subscription Plan") }
            }
        }

        // Encrypted Backup & Restore (Google Drive / Local / WhatsApp)
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Encrypted Backup & Restore (Drive / WhatsApp)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (shopConfig.lastBackupAt > 0) {
                    Text("Last Backup: ${Formatters.dateTime(shopConfig.lastBackupAt)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                }
                OutlinedTextField(
                    value = backupPassphrase,
                    onValueChange = { backupPassphrase = it },
                    label = { Text("AES-256 Encryption Passphrase") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { saveBackupLauncher.launch("MobiCart_Backup_${System.currentTimeMillis()}.mbk") }
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Drive / Local")
                    }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = { restoreBackupLauncher.launch(arrayOf("*/*")) }
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Restore")
                    }
                }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        scope.launch {
                            vm.createShareableBackupUri(backupPassphrase)
                                .onSuccess { uri -> DocumentExporter.shareUri(context, uri, "application/octet-stream", "Share Encrypted Backup via WhatsApp") }
                                .onFailure { vm.showMessage("Share error: ${it.message}") }
                        }
                    }
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share Encrypted Backup via WhatsApp")
                }
            }
        }

        // Business Profile, Warranty, Print Format & Staff PIN
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Business Profile, Billing & Staff PIN", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (!isSuperAdmin) {
                    Surface(color = MobiColors.AmberBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MobiColors.AmberWarning)
                            Text("Business Details are Super Admin Only (read-only for Branch Manager).", style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                OutlinedTextField(value = shopName, onValueChange = { shopName = it }, enabled = isSuperAdmin, label = { Text("Shop Name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = ownerName, onValueChange = { ownerName = it }, enabled = isSuperAdmin, label = { Text("Owner") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = gstin, onValueChange = { gstin = it }, enabled = isSuperAdmin, label = { Text("GSTIN") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = phone, onValueChange = { phone = it }, enabled = isSuperAdmin, label = { Text("Phone") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = address, onValueChange = { address = it }, enabled = isSuperAdmin, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = defaultWarranty,
                        onValueChange = { defaultWarranty = it.filter { c -> c.isDigit() } },
                        label = { Text("Default Warranty (Days)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    DropdownField(
                        label = "Print Format",
                        selected = defaultPrintFormat,
                        options = listOf("A4", "Thermal 80mm"),
                        onSelected = { defaultPrintFormat = it },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(value = invoiceFooter, onValueChange = { invoiceFooter = it }, label = { Text("Invoice Footer Terms") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = staffPin,
                    onValueChange = { staffPin = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text("4-Digit Staff PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        onRequestPin {
                            vm.saveShopConfig(
                                shopConfig.copy(
                                    shopName = shopName,
                                    ownerName = ownerName,
                                    gstin = gstin,
                                    phone = phone,
                                    address = address,
                                    invoiceFooter = invoiceFooter,
                                    staffPin = staffPin.ifBlank { "1234" },
                                    defaultWarrantyDays = defaultWarranty.toIntOrNull() ?: 7,
                                    defaultPrintFormat = defaultPrintFormat,
                                    subscriptionPlan = subscriptionPlan
                                )
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Shop Settings") }
            }
        }

        // Branches
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Store Branches (${branches.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    if (isSuperAdmin) {
                        TextButton(onClick = { showAddBranch = true }) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Branch")
                        }
                    } else {
                        AssistChip(
                            onClick = {},
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            label = { Text("Super Admin Only", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                branches.forEach { b ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("${b.name} (${b.code})", fontWeight = FontWeight.SemiBold)
                            Text(b.address, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                        }
                        if (b.isHeadquarters) {
                            AssistChip(onClick = {}, label = { Text("HQ", style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    HorizontalDivider()
                }
            }
        }

        // Inter-Branch Transfer Audit Log
        if (transfers.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Inter-Branch Stock Transfer Audit Log", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    transfers.take(8).forEach { xfer ->
                        Text("${xfer.deviceTitle} (${xfer.imei.takeLast(6)}): ${xfer.fromBranchName} -> ${xfer.toBranchName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                        Text("By ${xfer.transferredBy} • ${Formatters.dateTime(xfer.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        HorizontalDivider()
                    }
                }
            }
        }

        // Gemini AI Configuration
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Gemini AI Assistant (Optional)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("Active Model: $activeModel", style = MaterialTheme.typography.labelSmall, color = MobiColors.TealAccent)
                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    label = { Text("Google Gemini API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            GeminiModelManager.saveApiKey(context, geminiKey)
                            vm.showMessage("Gemini API key saved — syncing models...")
                            scope.launch {
                                GeminiModelManager.refreshAvailableModels(context)
                                    .onSuccess { vm.showMessage("Key saved & synced ${it.size} Gemini models") }
                                    .onFailure { vm.showMessage("Key saved (sync note: ${it.message})") }
                            }
                        }
                    ) { Text("Save Key") }
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            GeminiModelManager.saveApiKey(context, geminiKey)
                            scope.launch {
                                GeminiModelManager.refreshAvailableModels(context)
                                    .onSuccess { vm.showMessage("Synced ${it.size} Gemini models") }
                                    .onFailure { vm.showMessage("Sync error: ${it.message}") }
                            }
                        }
                    ) { Text("Sync Models") }
                }
            }
        }

        if (BuildConfig.IS_DEMO) {
            OutlinedButton(
                onClick = { vm.resetDemoDatabase() },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MobiColors.RoseDanger),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.RestartAlt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Reset Offline Demo Database")
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
