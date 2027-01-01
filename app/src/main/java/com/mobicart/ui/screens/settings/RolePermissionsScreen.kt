package com.mobicart.ui.screens.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.*
import com.mobicart.ui.components.DropdownField
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters

@Composable
fun RolePermissionsScreen(vm: MobiCartViewModel) {
    val roles by vm.roles.collectAsState()
    val users by vm.staffUsers.collectAsState()
    val pendingUsers by vm.pendingUsers.collectAsState()
    val branches by vm.branches.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val activeRole by vm.activeRole.collectAsState()
    val isSuperAdmin = UserRole.isSuperAdminOrOwner(currentUser?.role)

    var selectedRoleId by remember(roles) { mutableStateOf(roles.firstOrNull()?.id ?: DefaultRoles.seller.id) }
    val selectedRole = roles.firstOrNull { it.id == selectedRoleId } ?: roles.firstOrNull() ?: DefaultRoles.seller

    var editableRole by remember(selectedRole) { mutableStateOf(selectedRole) }
    var showNewRoleDialog by remember { mutableStateOf(false) }

    if (showNewRoleDialog) {
        var newName by remember { mutableStateOf("") }
        var newDesc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewRoleDialog = false },
            title = { Text("Create Custom Role", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Role Name (e.g. Store Cashier) *") }, singleLine = true)
                    OutlinedTextField(value = newDesc, onValueChange = { newDesc = it }, label = { Text("Description") })
                }
            },
            confirmButton = {
                Button(enabled = newName.isNotBlank(), onClick = {
                    val custom = RoleDefinition(
                        name = newName.trim(),
                        description = newDesc.trim(),
                        isSystemRole = false,
                        branchRestriction = "ASSIGNED_BRANCH_ONLY",
                        storeRestriction = "ASSIGNED_STORE_ONLY",
                        modulePermissions = mapOf(
                            AppModuleKey.DASHBOARD_ANALYTICS.key to ModulePermissionSet.viewOnly()
                        )
                    )
                    vm.saveRoleDefinition(custom) {
                        showNewRoleDialog = false
                    }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewRoleDialog = false }) { Text("Cancel") } }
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
            Text("Role & Permission Management", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (isSuperAdmin) {
                FilledTonalButton(onClick = { showNewRoleDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Custom Role")
                }
            }
        }

        // Pending Signup Approvals Queue
        val adminBranchOpts = remember(branches, currentUser, activeRole) {
            if (!activeRole.allowsAllBranches() && currentUser?.branchId?.isNotBlank() == true && currentUser?.branchId != "ALL") {
                listOf(currentUser!!.branchId)
            } else {
                listOf("ALL") + branches.map { it.id }
            }
        }
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = if (pendingUsers.isNotEmpty()) {
                CardDefaults.elevatedCardColors(containerColor = MobiColors.AmberWarning.copy(alpha = 0.08f))
            } else {
                CardDefaults.elevatedCardColors()
            }
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Pending Signup Approvals", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Surface(
                        color = (if (pendingUsers.isNotEmpty()) MobiColors.AmberWarning else MobiColors.TealAccent).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            if (pendingUsers.isNotEmpty()) "${pendingUsers.size} Pending" else "All Clear",
                            color = if (pendingUsers.isNotEmpty()) MobiColors.AmberWarning else MobiColors.TealAccent,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                if (!isSuperAdmin) {
                    Surface(color = MobiColors.AmberBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(15.dp), tint = MobiColors.AmberWarning)
                            Text("User Management (approvals, roles & accounts) is restricted exclusively to Super Admin.", style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (pendingUsers.isEmpty()) {
                    Text(
                        "No newly signed-up users awaiting approval.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MobiColors.TextMuted
                    )
                } else {
                    pendingUsers.forEach { pending ->
                        val defaultTargetRole = DefaultRoles.resolveRoleForUser(pending, roles)
                        var approveRoleName by remember(pending.id, defaultTargetRole.id) { mutableStateOf(defaultTargetRole.name) }
                        var approveBranch by remember(pending.id, adminBranchOpts) {
                            val defaultBranch = if (defaultTargetRole.allowsAllBranches() && adminBranchOpts.contains("ALL")) {
                                "ALL"
                            } else {
                                adminBranchOpts.firstOrNull { it != "ALL" } ?: adminBranchOpts.firstOrNull() ?: "ALL"
                            }
                            mutableStateOf(defaultBranch)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(pending.name.ifBlank { "New User" }, fontWeight = FontWeight.Bold)
                                    Text(
                                        listOfNotNull(
                                            pending.email.takeIf { it.isNotBlank() },
                                            pending.phone.takeIf { it.isNotBlank() }
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MobiColors.TextMuted
                                    )
                                    Text(
                                        "Requested: ${pending.role} • ${Formatters.dateTime(pending.createdAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MobiColors.TextMuted
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DropdownField(
                                    label = "Assign Role",
                                    selected = approveRoleName,
                                    options = roles.map { it.name },
                                    onSelected = { approveRoleName = it },
                                    modifier = Modifier.weight(1f)
                                )
                                DropdownField(
                                    label = "Assign Branch",
                                    selected = approveBranch,
                                    options = adminBranchOpts,
                                    onSelected = { approveBranch = it },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        val targetRole = roles.firstOrNull { it.name == approveRoleName } ?: defaultTargetRole
                                        vm.approvePendingUser(pending, targetRole, approveBranch)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MobiColors.EmeraldSuccess),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Approve")
                                }
                                OutlinedButton(
                                    onClick = { vm.rejectPendingUser(pending) },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MobiColors.RoseDanger),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Decline")
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }

        // Role Picker Chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(roles, key = { it.id }) { r ->
                FilterChip(
                    selected = r.id == selectedRole.id,
                    onClick = { selectedRoleId = r.id },
                    label = { Text(r.name) }
                )
            }
        }

        // Role Scope & Financial Permissions
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(editableRole.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(editableRole.description.ifBlank { "Custom Role" }, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                    }
                    if (!editableRole.isSystemRole) {
                        IconButton(onClick = { vm.deleteRoleDefinition(editableRole) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Role", tint = MobiColors.RoseDanger)
                        }
                    }
                }

                DropdownField(
                    label = "Branch Access Restriction",
                    selected = editableRole.branchRestriction,
                    options = listOf("ALL_BRANCHES", "ASSIGNED_BRANCH_ONLY"),
                    onSelected = { editableRole = editableRole.copy(branchRestriction = it) }
                )
                DropdownField(
                    label = "Store Access Restriction",
                    selected = editableRole.storeRestriction,
                    options = listOf("ALL_STORES", "ASSIGNED_STORE_ONLY"),
                    onSelected = { editableRole = editableRole.copy(storeRestriction = it) }
                )

                HorizontalDivider()
                Text("Financial Visibility Controls", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                PermSwitch("View Purchase Amounts", editableRole.canViewPurchaseAmounts) {
                    editableRole = editableRole.copy(canViewPurchaseAmounts = it)
                }
                PermSwitch("View Selling Prices", editableRole.canViewSellingPrices) {
                    editableRole = editableRole.copy(canViewSellingPrices = it)
                }
                PermSwitch("View Profit & Margins", editableRole.canViewProfitMargins) {
                    editableRole = editableRole.copy(canViewProfitMargins = it)
                }
                PermSwitch("View Outstanding Dues", editableRole.canViewOutstandingDues) {
                    editableRole = editableRole.copy(canViewOutstandingDues = it)
                }
            }
        }

        // Calendar Action Permissions
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Calendar Action Permissions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                CalendarPermissionAction.entries.forEach { calAction ->
                    PermSwitch(
                        label = calAction.label,
                        checked = editableRole.calendarPermissions.allows(calAction)
                    ) { checked ->
                        editableRole = editableRole.copy(
                            calendarPermissions = editableRole.calendarPermissions.withAction(calAction, checked)
                        )
                    }
                }
            }
        }

        // Module Matrix (View / Create / Edit / Delete / Approve)
        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Module Permission Matrix", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                AppModuleKey.entries.forEach { mod ->
                    val currentSet = editableRole.modulePermissions[mod.key] ?: ModulePermissionSet()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(mod.displayName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(PermissionAction.entries) { action ->
                                val enabled = currentSet.allows(action)
                                FilterChip(
                                    selected = enabled,
                                    onClick = {
                                        val nextSet = currentSet.withAction(action, !enabled)
                                        val nextMap = editableRole.modulePermissions.toMutableMap().apply {
                                            put(mod.key, nextSet)
                                        }
                                        editableRole = editableRole.copy(modulePermissions = nextMap)
                                    },
                                    label = { Text(action.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }

        Button(
            onClick = { vm.saveRoleDefinition(editableRole) },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Default.Save, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Save Role Permissions")
        }

        // Assign Roles to Staff (Approved / Declined)
        val nonPendingUsers = remember(users) { users.filter { !it.isPending() } }
        if (nonPendingUsers.isNotEmpty()) {
            ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Staff Directory, Roles & Approval Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    nonPendingUsers.forEach { u ->
                        val assignedRole = DefaultRoles.resolveRoleForUser(u, roles)
                        var selectedRName by remember(u.id, assignedRole.id) { mutableStateOf(assignedRole.name) }
                        var selectedBranch by remember(u.id, u.branchId) { mutableStateOf(u.branchId.ifBlank { "ALL" }) }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${u.name} (${u.email.ifBlank { u.phone }})",
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    color = (if (u.isApproved()) MobiColors.EmeraldSuccess else MobiColors.RoseDanger).copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        if (u.isApproved()) "APPROVED" else "DECLINED",
                                        color = if (u.isApproved()) MobiColors.EmeraldSuccess else MobiColors.RoseDanger,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            if (isSuperAdmin) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DropdownField(
                                    label = "Role",
                                    selected = selectedRName,
                                    options = roles.map { it.name },
                                    onSelected = { selectedRName = it },
                                    modifier = Modifier.weight(1f)
                                )
                                DropdownField(
                                    label = "Branch",
                                    selected = selectedBranch,
                                    options = adminBranchOpts,
                                    onSelected = { selectedBranch = it },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    val targetRole = roles.firstOrNull { it.name == selectedRName } ?: assignedRole
                                    if (u.isApproved()) {
                                        vm.assignRoleToUser(u, targetRole, selectedBranch)
                                    } else {
                                        vm.approvePendingUser(u, targetRole, selectedBranch)
                                    }
                                }) { Text(if (u.isApproved()) "Apply Role & Branch" else "Re-Approve User") }
                                if (u.activeSessionId.isNotBlank()) {
                                    TextButton(
                                        onClick = { vm.logoutAllDevices(u) },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MobiColors.AmberWarning)
                                    ) { Text("Force Logout") }
                                }
                                if (u.isApproved() && currentUser?.id != u.id) {
                                    TextButton(
                                        onClick = { vm.rejectPendingUser(u) },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MobiColors.RoseDanger)
                                    ) { Text("Revoke") }
                                }
                                if (currentUser?.id != u.id) {
                                    TextButton(
                                        onClick = {
                                            vm.setUserBlockedStatus(u, !u.accountBlocked, if (u.accountBlocked) "" else "Blocked from Roles & Permissions")
                                        },
                                        colors = ButtonDefaults.textButtonColors(contentColor = if (u.accountBlocked) MobiColors.EmeraldSuccess else MobiColors.RoseDanger)
                                    ) { Text(if (u.accountBlocked) "Restore" else "Block") }
                                }
                            }
                            } else {
                                Text("Role: ${u.role} • Branch: ${u.branchId.ifBlank { "ALL" }} (Super Admin Only to modify)", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermSwitch(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}
