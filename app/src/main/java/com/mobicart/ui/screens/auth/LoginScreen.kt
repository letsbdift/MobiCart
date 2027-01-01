package com.mobicart.ui.screens.auth

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mobicart.BuildConfig
import com.mobicart.R
import com.mobicart.data.model.PendingSessionConflict
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserRole
import com.mobicart.ui.theme.MobiColors
import com.mobicart.util.Formatters

/**
 * Monochrome Password-Only Login Screen synced with finalized MobiCart Web App.
 * Public signup and SMS OTP are disabled; strictly Firebase Spark-tier compatible.
 */
@Composable
fun LoginScreen(
    onLogin: (email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit,
    onRegister: (name: String, email: String, phone: String, pass: String, requestedRole: String, onSuccess: (StaffUser) -> Unit, onError: (String) -> Unit) -> Unit = { _, _, _, _, _, _, _ -> },
    onForgotPassword: (email: String) -> Unit,
    onSendOtp: (phone: String, activity: Activity?, onCodeSent: (String) -> Unit, onAutoVerified: () -> Unit, onError: (String) -> Unit) -> Unit = { _, _, _, _, _ -> },
    onVerifyOtp: (phone: String, otp: String, onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit = { _, _, _, _ -> },
    onDemoRolePick: (StaffUser) -> Unit,
    onAuthenticated: () -> Unit,
    pendingConflict: PendingSessionConflict? = null,
    onConfirmReplaceSession: (onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit = { _, _ -> },
    onCancelConflict: () -> Unit = {},
    sessionEndedNotice: Pair<String, String>? = null,
    onDismissNotice: () -> Unit = {}
) {
    var resetMode by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf(if (BuildConfig.IS_DEMO) "owner@mobicart.in" else "") }
    var password by remember { mutableStateOf(if (BuildConfig.IS_DEMO) "demo1234" else "") }
    var showPassword by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    // Existing Active Device Detection Popup
    if (pendingConflict != null) {
        var conflictBusy by remember { mutableStateOf(false) }
        var conflictErr by remember { mutableStateOf<String?>(null) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MobiColors.SlateSurface)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                border = BorderStroke(1.dp, MobiColors.SlateBorder),
                shadowElevation = 4.dp
            ) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = MobiColors.AmberBg,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Security, contentDescription = null, tint = MobiColors.AmberWarning)
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Account Already Logged In", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                            Text("Single-device session protection active", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                        }
                    }

                    Text(
                        if (pendingConflict.dualDeviceAllowed)
                            "Your account already has an active Android App session. Super Admin & Branch Manager accounts allow 1 Laptop/Web + 1 Android App session simultaneously."
                        else
                            "Your account is currently active on another device. Only one active session is allowed per user at a time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF3B3B3B)
                    )

                    Surface(
                        color = MobiColors.SlateSurface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, Color(0xFFE5E5E5)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Devices, contentDescription = null, modifier = Modifier.size(16.dp), tint = MobiColors.TextMuted)
                                Text("Device: ${pendingConflict.deviceLabel}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MobiColors.TextPrimary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = MobiColors.TextMuted)
                                Text("Last Activity: ${Formatters.dateTime(pendingConflict.lastActivityAt)}", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextPrimary)
                            }
                            if (pendingConflict.approxLocation.isNotBlank()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp), tint = MobiColors.TextMuted)
                                    Text(pendingConflict.approxLocation, style = MaterialTheme.typography.bodySmall, color = MobiColors.TextPrimary)
                                }
                            }
                        }
                    }

                    if (!conflictErr.isNullOrBlank()) {
                        Surface(color = MobiColors.RoseBg, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(conflictErr!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }

                    Button(
                        onClick = {
                            conflictBusy = true
                            conflictErr = null
                            onConfirmReplaceSession(
                                {
                                    conflictBusy = false
                                    onAuthenticated()
                                },
                                { err ->
                                    conflictBusy = false
                                    conflictErr = err
                                }
                            )
                        },
                        enabled = !conflictBusy,
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = MobiColors.IndigoPrimary),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        if (conflictBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        else Text("Logout Other Device & Continue", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onCancelConflict,
                        enabled = !conflictBusy,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(46.dp)
                    ) {
                        Text("Cancel Login", fontWeight = FontWeight.SemiBold, color = MobiColors.TextPrimary)
                    }
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MobiColors.SlateSurface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                color = MobiColors.SurfaceSubtle,
                border = BorderStroke(1.dp, MobiColors.SlateBorder)
            ) {
                Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.mobicart_logo),
                            contentDescription = "MobiCart Logo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                        Column {
                            Text("MobiCart Trade Portal", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            Text("Multi-Branch Operations • Secure Sign In", style = MaterialTheme.typography.bodySmall, color = MobiColors.TextMuted)
                        }
                    }

                    if (BuildConfig.IS_DEMO) {
                        Surface(
                            color = MobiColors.EmeraldBg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                "OFFLINE DEMO MODE (SQLite + Gson)",
                                color = MobiColors.EmeraldSuccess,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (sessionEndedNotice != null) {
                        Surface(
                            color = MobiColors.RoseBg,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, Color(0xFFDFC4C4)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(sessionEndedNotice.first, color = MobiColors.RoseDanger, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                                    Text(sessionEndedNotice.second, color = Color(0xFF6B2121), style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = onDismissNotice, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp), tint = MobiColors.RoseDanger)
                                }
                            }
                        }
                    }

                    if (!errorMsg.isNullOrBlank()) {
                        Surface(color = MobiColors.RoseBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(errorMsg!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
                        }
                    }

                    if (!infoMsg.isNullOrBlank()) {
                        Surface(color = MobiColors.EmeraldBg, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(infoMsg!!, color = MobiColors.EmeraldSuccess, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp))
                        }
                    }

                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it; errorMsg = null; infoMsg = null },
                        label = { Text("Registered Email Address") },
                        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = Color.White,
                            unfocusedContainerColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (!resetMode) {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; errorMsg = null; infoMsg = null },
                            label = { Text("Password") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (showPassword) "Hide password" else "Show password"
                                    )
                                }
                            },
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color.White
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Button(
                        onClick = {
                            onDismissNotice()
                            errorMsg = null
                            infoMsg = null
                            if (resetMode) {
                                onForgotPassword(email)
                                infoMsg = "If an account exists for that email address, a password reset link has been sent."
                                resetMode = false
                            } else {
                                isLoading = true
                                onLogin(
                                    email,
                                    password,
                                    {
                                        isLoading = false
                                        onAuthenticated()
                                    },
                                    { err ->
                                        isLoading = false
                                        if (err.isNotBlank()) errorMsg = err
                                    }
                                )
                            }
                        },
                        enabled = !isLoading && email.isNotBlank() && (resetMode || password.isNotBlank()),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = MobiColors.IndigoPrimary),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                        else Text(if (resetMode) "Send Reset Link" else "Sign In", fontWeight = FontWeight.Bold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(14.dp), tint = MobiColors.EmeraldSuccess)
                        Spacer(Modifier.width(6.dp))
                        Text("Protected by Single-Device Session Security", style = MaterialTheme.typography.labelSmall, color = Color(0xFF525252))
                    }

                    TextButton(
                        onClick = {
                            errorMsg = null
                            infoMsg = null
                            resetMode = !resetMode
                        },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(if (resetMode) "Back to Sign In" else "Forgot Password?", color = MobiColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                    }

                    Text(
                        "Public signup is disabled. Accounts are created by the Super Admin.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MobiColors.TextMuted,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }

            if (BuildConfig.IS_DEMO) {
                Spacer(Modifier.height(16.dp))
                Text("Quick Demo Role Switcher", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
                Spacer(Modifier.height(6.dp))
                val roles = listOf(
                    StaffUser("user-super", "Vikramaditya (Super Admin)", "superadmin@mobicart.in", "+91 98450 00001", UserRole.SUPER_ADMIN, roleId = "role-super-admin", branchId = "ALL"),
                    StaffUser("user-owner", "Aarav (Owner - All Branches)", "owner@mobicart.in", "+91 98450 22334", UserRole.OWNER, roleId = "role-owner", branchId = "ALL"),
                    StaffUser("user-bm", "Neha (Branch Manager)", "neha@mobicart.in", "+91 98450 22335", UserRole.BRANCH_MANAGER, roleId = "role-branch-manager", branchId = "branch-kora"),
                    StaffUser("user-sales", "Rohan (Sales Person)", "rohan@mobicart.in", "+91 98450 55667", UserRole.SALES_PERSON, roleId = "role-sales-person", branchId = "branch-indi")
                )
                roles.forEach { roleUser ->
                    OutlinedButton(
                        onClick = {
                            onDemoRolePick(roleUser)
                            onAuthenticated()
                        },
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    ) {
                        Icon(
                            if (UserRole.isSeller(roleUser.role)) Icons.Default.Person else Icons.Default.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(roleUser.name)
                    }
                }
            }
        }
    }
}
