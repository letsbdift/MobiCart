package com.mobicart.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mobicart.data.model.RoleTimeoutConfig
import com.mobicart.data.model.SecurityPolicyConfig
import com.mobicart.data.model.SessionStatus
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserRole
import com.mobicart.data.model.UserSessionRecord
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel
import com.mobicart.util.Formatters

@Composable
private fun SessionStatusPill(status: String, isCurrent: Boolean = false) {
    val (bg, fg) = when {
        isCurrent || status == SessionStatus.ACTIVE -> MobiColors.EmeraldBg to MobiColors.EmeraldSuccess
        status == SessionStatus.EXPIRED || status == SessionStatus.REPLACED -> MobiColors.AmberBg to MobiColors.AmberWarning
        status == SessionStatus.TERMINATED_BY_ADMIN || status == SessionStatus.BLOCKED -> MobiColors.RoseBg to MobiColors.RoseDanger
        else -> Color(0xFFE5E5E5) to Color(0xFF525252)
    }
    Surface(color = bg, shape = RoundedCornerShape(50)) {
        Text(
            if (isCurrent) "Current" else status,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun UserSecurityDialog(
    vm: MobiCartViewModel,
    onDismiss: () -> Unit
) {
    val currentUser by vm.currentUser.collectAsState()
    val sessions by vm.userSessions.collectAsState()
    val currentSid by vm.currentSessionId.collectAsState()
    val policy by vm.securityPolicy.collectAsState()

    val mySessions = remember(sessions, currentUser) {
        sessions.filter { it.userId == currentUser?.id }.sortedByDescending { it.loginAt }.take(8)
    }

    var confirmLogoutAll by remember { mutableStateOf(false) }
    var curPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var showPass by remember { mutableStateOf(false) }
    var pwErr by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val pwCheck = remember(newPass, policy) { vm.securityManager.validateStrongPassword(newPass, policy) }

    if (confirmLogoutAll) {
        AlertDialog(
            onDismissRequest = { confirmLogoutAll = false },
            title = { Text("Logout from All Devices?", fontWeight = FontWeight.Bold) },
            text = { Text("All active sessions associated with your account will be terminated. You will need to sign in again.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MobiColors.RoseDanger),
                    onClick = {
                        confirmLogoutAll = false
                        vm.logoutAllDevices()
                        onDismiss()
                    }
                ) { Text("Logout Everywhere") }
            },
            dismissButton = { TextButton(onClick = { confirmLogoutAll = false }) { Text("Cancel") } }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Security, contentDescription = null, tint = MobiColors.IndigoPrimary)
                Column {
                    Text("My Account Security", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                    Text("${currentUser?.name.orEmpty()} • ${currentUser?.role.orEmpty()}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { confirmLogoutAll = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MobiColors.RoseDanger),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Logout from All Devices", fontWeight = FontWeight.Bold)
                }

                Text("Active & Recent Sessions", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                if (mySessions.isEmpty()) {
                    Text("No sessions recorded yet.", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                } else {
                    mySessions.forEach { s ->
                        val isCurrent = s.id == currentSid && s.status == SessionStatus.ACTIVE
                        Surface(
                            color = MobiColors.SlateSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MobiColors.SlateBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.deviceLabel.ifBlank { s.browserName }, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MobiColors.TextPrimary)
                                    Text("Login: ${Formatters.dateTime(s.loginAt)}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SessionStatusPill(s.status, isCurrent)
                                    if (s.status == SessionStatus.ACTIVE) {
                                        TextButton(
                                            onClick = { vm.terminateSpecificSession(s) },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                        ) {
                                            Text(if (isCurrent) "Logout" else "Terminate", color = MobiColors.RoseDanger, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Change Password", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("Changing password terminates all active sessions.", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                if (!pwErr.isNullOrBlank()) {
                    Text(pwErr!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(
                    value = curPass,
                    onValueChange = { curPass = it; pwErr = null },
                    label = { Text("Current Password") },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it; pwErr = null },
                    label = { Text("New Password (10+ chars)") },
                    visualTransformation = if (showPass) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showPass = !showPass }) {
                            Icon(if (showPass) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (newPass.isNotBlank()) {
                    Text(
                        "Strength: ${pwCheck.label}" + if (!pwCheck.valid) " — ${pwCheck.errors.joinToString(", ")}" else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (pwCheck.valid) MobiColors.EmeraldSuccess else MobiColors.RoseDanger
                    )
                }
                Button(
                    enabled = !busy && curPass.isNotBlank() && pwCheck.valid,
                    onClick = {
                        busy = true
                        vm.changeOwnPassword(
                            curPass,
                            newPass,
                            { busy = false; onDismiss() },
                            { err -> busy = false; pwErr = err }
                        )
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) "Updating..." else "Update Password", fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun SecuritySettingsScreen(vm: MobiCartViewModel) {
    val currentUser by vm.currentUser.collectAsState()
    val users by vm.staffUsers.collectAsState()
    val branches by vm.branches.collectAsState()
    val policy by vm.securityPolicy.collectAsState()
    val sessions by vm.userSessions.collectAsState()
    val auditLogs by vm.securityAuditLogs.collectAsState()
    val currentSid by vm.currentSessionId.collectAsState()

    val isSuper = UserRole.isSuperAdminOrOwner(currentUser?.role)
    if (!isSuper) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(36.dp), tint = MobiColors.TextMuted)
                    Text("Super Admin Only", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Security & Login Management is restricted exclusively to the Super Admin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MobiColors.TextMuted
                    )
                }
            }
        }
        return
    }
    var tab by remember { mutableStateOf(0) }
    val tabLabels = remember(isSuper) {
        if (isSuper) listOf("Policy", "My Session", "History", "Admin Control", "Audit Log")
        else listOf("Policy", "My Session", "History")
    }

    var saTimeout by remember(policy) { mutableStateOf(policy.roleTimeoutsMinutes.superAdmin.toString()) }
    var bmTimeout by remember(policy) { mutableStateOf(policy.roleTimeoutsMinutes.branchManager.toString()) }
    var spTimeout by remember(policy) { mutableStateOf(policy.roleTimeoutsMinutes.salesPerson.toString()) }
    var maxFails by remember(policy) { mutableStateOf(policy.failedLoginMaxAttempts.toString()) }
    var lockMins by remember(policy) { mutableStateOf(policy.failedLoginLockoutMinutes.toString()) }
    var minPassLen by remember(policy) { mutableStateOf(policy.passwordMinLength.toString()) }
    var requireStrong by remember(policy) { mutableStateOf(policy.requireStrongPassword) }

    var confirmLogoutAll by remember { mutableStateOf(false) }
    var blockTarget by remember { mutableStateOf<StaffUser?>(null) }
    var blockReason by remember { mutableStateOf("") }
    var emergencyOpen by remember { mutableStateOf(false) }
    var emergencyPass by remember { mutableStateOf("") }
    var emergencyErr by remember { mutableStateOf<String?>(null) }
    var historySearch by remember { mutableStateOf("") }
    var auditSearch by remember { mutableStateOf("") }

    if (confirmLogoutAll) {
        AlertDialog(
            onDismissRequest = { confirmLogoutAll = false },
            title = { Text("Logout from All Devices?", fontWeight = FontWeight.Bold) },
            text = { Text("All active sessions associated with your account will be closed.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MobiColors.RoseDanger),
                    onClick = { confirmLogoutAll = false; vm.logoutAllDevices() }
                ) { Text("Logout Everywhere") }
            },
            dismissButton = { TextButton(onClick = { confirmLogoutAll = false }) { Text("Cancel") } }
        )
    }

    blockTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { blockTarget = null },
            title = { Text("Block Account — ${target.name}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Immediately closes active sessions and prevents sign-in.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = blockReason,
                        onValueChange = { blockReason = it },
                        label = { Text("Reason (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MobiColors.RoseDanger),
                    onClick = {
                        vm.setUserBlockedStatus(target, true, blockReason)
                        blockTarget = null
                    }
                ) { Text("Block") }
            },
            dismissButton = { TextButton(onClick = { blockTarget = null }) { Text("Cancel") } }
        )
    }

    if (emergencyOpen) {
        AlertDialog(
            onDismissRequest = { emergencyOpen = false },
            title = { Text("Emergency Logout All Users", color = MobiColors.RoseDanger, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Closes every active session across all branches, including yours. Re-enter your Super Admin password to confirm.", style = MaterialTheme.typography.bodySmall)
                    if (!emergencyErr.isNullOrBlank()) Text(emergencyErr!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = emergencyPass,
                        onValueChange = { emergencyPass = it; emergencyErr = null },
                        label = { Text("Super Admin Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MobiColors.RoseDanger),
                    onClick = {
                        vm.emergencyLogoutAllUsers(
                            emergencyPass,
                            { emergencyOpen = false },
                            { err -> emergencyErr = err }
                        )
                    }
                ) { Text("Force Logout All") }
            },
            dismissButton = { TextButton(onClick = { emergencyOpen = false }) { Text("Cancel") } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Security & Login Management", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabLabels.forEachIndexed { idx, label ->
                FilterChip(
                    selected = tab == idx,
                    onClick = { tab = idx },
                    label = { Text(label, fontWeight = FontWeight.SemiBold) }
                )
            }
        }

        when (tab) {
            0 -> {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, MobiColors.SlateBorder), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Single Device Login", fontWeight = FontWeight.Bold)
                                Surface(color = MobiColors.IndigoPrimary, shape = RoundedCornerShape(50)) {
                                    Text("Enabled (Locked)", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("OTP Verification", fontWeight = FontWeight.Bold)
                                Surface(color = MobiColors.SurfaceSubtle, shape = RoundedCornerShape(50)) {
                                    Text("Skipped (Password Only)", color = MobiColors.TextMuted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                        }
                    }

                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, MobiColors.SlateBorder), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Inactivity Timeout (0 = Till Logout)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            OutlinedTextField(value = saTimeout, onValueChange = { saTimeout = it.filter(Char::isDigit) }, enabled = isSuper, label = { Text("Super Admin (min)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = bmTimeout, onValueChange = { bmTimeout = it.filter(Char::isDigit) }, enabled = isSuper, label = { Text("Branch Manager (min)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = spTimeout, onValueChange = { spTimeout = it.filter(Char::isDigit) }, enabled = isSuper, label = { Text("Sales Person (min)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White, border = BorderStroke(1.dp, MobiColors.SlateBorder), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Lockout & Password Rules", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            OutlinedTextField(value = maxFails, onValueChange = { maxFails = it.filter(Char::isDigit) }, enabled = isSuper, label = { Text("Max Failed Attempts") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = lockMins, onValueChange = { lockMins = it.filter(Char::isDigit) }, enabled = isSuper, label = { Text("Lockout Duration (min)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(value = minPassLen, onValueChange = { minPassLen = it.filter(Char::isDigit) }, enabled = isSuper, label = { Text("Min Password Length (≥10)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = requireStrong, onCheckedChange = { requireStrong = it }, enabled = isSuper)
                                Text("Require uppercase, lowercase, number & symbol", style = MaterialTheme.typography.bodySmall)
                            }
                            if (isSuper) {
                                Button(
                                    onClick = {
                                        vm.saveSecurityPolicy(
                                            policy.copy(
                                                roleTimeoutsMinutes = RoleTimeoutConfig(
                                                    superAdmin = saTimeout.toIntOrNull() ?: 0,
                                                    branchManager = bmTimeout.toIntOrNull() ?: 0,
                                                    salesPerson = spTimeout.toIntOrNull() ?: 0
                                                ),
                                                failedLoginMaxAttempts = (maxFails.toIntOrNull() ?: 5).coerceAtLeast(3),
                                                failedLoginLockoutMinutes = (lockMins.toIntOrNull() ?: 15).coerceAtLeast(1),
                                                passwordMinLength = (minPassLen.toIntOrNull() ?: 10).coerceAtLeast(10),
                                                requireStrongPassword = requireStrong
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Save Security Policy", fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                }
            }

            1 -> {
                val mySessions = sessions.filter { it.userId == currentUser?.id }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Button(
                            onClick = { confirmLogoutAll = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MobiColors.RoseDanger),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Logout from All Devices", fontWeight = FontWeight.Bold)
                        }
                    }
                    items(mySessions, key = { it.id }) { s ->
                        val isCurrent = s.id == currentSid && s.status == SessionStatus.ACTIVE
                        Surface(shape = RoundedCornerShape(14.dp), color = Color.White, border = BorderStroke(1.dp, MobiColors.SlateBorder), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.deviceLabel, fontWeight = FontWeight.Bold)
                                    Text("Login: ${Formatters.dateTime(s.loginAt)}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                                    if (s.logoutReason.isNotBlank()) Text(s.logoutReason, style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SessionStatusPill(s.status, isCurrent)
                                    if (s.status == SessionStatus.ACTIVE) {
                                        TextButton(onClick = { vm.terminateSpecificSession(s) }) {
                                            Text(if (isCurrent) "Logout" else "Terminate", color = MobiColors.RoseDanger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                val filtered = sessions.filter {
                    (isSuper || it.userId == currentUser?.id) &&
                        (historySearch.isBlank() || "${it.userName} ${it.userEmail} ${it.deviceLabel} ${it.status}".contains(historySearch, true))
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = historySearch,
                        onValueChange = { historySearch = it },
                        placeholder = { Text("Search user, device, status...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { s ->
                            Surface(shape = RoundedCornerShape(14.dp), color = Color.White, border = BorderStroke(1.dp, MobiColors.SlateBorder), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(s.userName.ifBlank { s.userEmail }, fontWeight = FontWeight.Bold)
                                        SessionStatusPill(s.status)
                                    }
                                    Text("${s.role} • ${s.deviceLabel}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                                    Text("Login: ${Formatters.dateTime(s.loginAt)}" + (s.logoutAt?.let { " | Out: ${Formatters.dateTime(it)}" } ?: ""), style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                    if (s.logoutReason.isNotBlank()) Text(s.logoutReason, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }

            3 -> if (isSuper) {
                val activeList = sessions.filter { it.status == SessionStatus.ACTIVE }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(shape = RoundedCornerShape(14.dp), color = MobiColors.SurfaceSubtle, modifier = Modifier.weight(1f)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("Users", style = MaterialTheme.typography.labelSmall)
                                    Text("${users.size}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Surface(shape = RoundedCornerShape(14.dp), color = MobiColors.EmeraldBg, modifier = Modifier.weight(1f)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("Active", style = MaterialTheme.typography.labelSmall, color = MobiColors.EmeraldSuccess)
                                    Text("${activeList.size}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MobiColors.EmeraldSuccess)
                                }
                            }
                            Surface(shape = RoundedCornerShape(14.dp), color = MobiColors.RoseBg, modifier = Modifier.weight(1f)) {
                                Column(Modifier.padding(12.dp)) {
                                    Text("Blocked", style = MaterialTheme.typography.labelSmall, color = MobiColors.RoseDanger)
                                    Text("${users.count { it.accountBlocked }}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MobiColors.RoseDanger)
                                }
                            }
                        }
                    }
                    item {
                        Button(
                            onClick = { emergencyPass = ""; emergencyErr = null; emergencyOpen = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MobiColors.RoseDanger),
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Emergency Logout All Users", fontWeight = FontWeight.Bold)
                        }
                    }
                    items(users, key = { it.id }) { u ->
                        val hasWeb = u.activeWebSessionId.isNotBlank()
                        val hasAndroid = u.activeAndroidSessionId.isNotBlank()
                        val hasActive = hasWeb || hasAndroid || u.activeSessionId.isNotBlank()
                        val statusLabel = buildList {
                            if (hasWeb) add("Web: ${u.activeWebSessionDevice.ifBlank { "Active" }}")
                            if (hasAndroid) add("Android: ${u.activeAndroidSessionDevice.ifBlank { "Active" }}")
                        }.joinToString(" • ").ifBlank {
                            if (hasActive) "Online: ${u.activeSessionDevice.ifBlank { "Active" }}" else "Offline"
                        }
                        val brName = if (u.branchId == "ALL") "All Branches" else branches.firstOrNull { it.id == u.branchId }?.name ?: u.branchId
                        Surface(shape = RoundedCornerShape(14.dp), color = Color.White, border = BorderStroke(1.dp, MobiColors.SlateBorder), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(u.name, fontWeight = FontWeight.Bold)
                                        Text("${u.role} • $brName", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                        Text(statusLabel, style = MaterialTheme.typography.labelSmall, color = if (hasActive) MobiColors.EmeraldSuccess else MobiColors.TextMuted)
                                    }
                                    SessionStatusPill(if (u.accountBlocked) SessionStatus.BLOCKED else if (hasActive) SessionStatus.ACTIVE else "Offline")
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (hasActive) {
                                        OutlinedButton(onClick = { vm.logoutAllDevices(u) }, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                                            Text("Force Logout", style = MaterialTheme.typography.labelSmall, color = MobiColors.AmberWarning)
                                        }
                                    }
                                    if (u.id != currentUser?.id) {
                                        if (u.accountBlocked) {
                                            Button(onClick = { vm.setUserBlockedStatus(u, false) }, shape = RoundedCornerShape(50), colors = ButtonDefaults.buttonColors(containerColor = MobiColors.EmeraldSuccess), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                                                Text("Restore", style = MaterialTheme.typography.labelSmall)
                                            }
                                        } else {
                                            OutlinedButton(onClick = { blockTarget = u; blockReason = "" }, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                                                Text("Block", style = MaterialTheme.typography.labelSmall, color = MobiColors.RoseDanger)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            4 -> if (isSuper) {
                val filtered = auditLogs.filter {
                    auditSearch.isBlank() || "${it.eventType} ${it.userName} ${it.actorName} ${it.details}".contains(auditSearch, true)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = auditSearch,
                        onValueChange = { auditSearch = it },
                        placeholder = { Text("Search security event or user...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { ev ->
                            Surface(shape = RoundedCornerShape(14.dp), color = Color.White, border = BorderStroke(1.dp, MobiColors.SlateBorder), modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Surface(color = MobiColors.SurfaceSubtle, shape = RoundedCornerShape(50)) {
                                            Text(ev.eventType, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                        }
                                        Text(Formatters.dateTime(ev.timestamp), style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                    }
                                    Text(ev.details, style = MaterialTheme.typography.bodySmall)
                                    if (ev.actorName.isNotBlank()) Text("By: ${ev.actorName} • ${ev.deviceLabel}", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
