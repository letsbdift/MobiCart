package com.mobicart.ui.screens.auth

import android.app.Activity
import androidx.compose.foundation.Image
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mobicart.BuildConfig
import com.mobicart.R
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserRole
import com.mobicart.ui.theme.MobiColors

@Composable
fun LoginScreen(
    onLogin: (email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit,
    onRegister: (name: String, email: String, phone: String, pass: String, requestedRole: String, onSuccess: (StaffUser) -> Unit, onError: (String) -> Unit) -> Unit,
    onForgotPassword: (email: String) -> Unit,
    onSendOtp: (phone: String, activity: Activity?, onCodeSent: (String) -> Unit, onAutoVerified: () -> Unit, onError: (String) -> Unit) -> Unit,
    onVerifyOtp: (phone: String, otp: String, onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit,
    onDemoRolePick: (StaffUser) -> Unit,
    onAuthenticated: () -> Unit
) {
    val activity = LocalContext.current as? Activity
    var authTab by remember { mutableStateOf(0) } // 0 = Email, 1 = Mobile OTP, 2 = Register
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf(if (BuildConfig.IS_DEMO) "owner@mobicart.in" else "") }
    var phone by remember { mutableStateOf(if (BuildConfig.IS_DEMO) "9845022334" else "") }
    var password by remember { mutableStateOf(if (BuildConfig.IS_DEMO) "demo1234" else "") }
    var requestedRole by remember { mutableStateOf(UserRole.STAFF) }
    var otpCode by remember { mutableStateOf("") }
    var otpSent by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.mobicart_logo),
            contentDescription = "MobiCart Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(20.dp))
        )
        Spacer(Modifier.height(8.dp))
        Text("MobiCart", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Mobile Buy, Sell & Multi-Branch Suite",
            style = MaterialTheme.typography.bodySmall,
            color = MobiColors.TextMuted
        )

        if (BuildConfig.IS_DEMO) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = MobiColors.TealAccent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    "OFFLINE DEMO MODE (SQLite + Gson)",
                    color = MobiColors.TealAccent,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        TabRow(selectedTabIndex = authTab) {
            Tab(selected = authTab == 0, onClick = { authTab = 0; errorMsg = null }, text = { Text("Email") })
            Tab(selected = authTab == 1, onClick = { authTab = 1; errorMsg = null }, text = { Text("Mobile OTP") })
            Tab(selected = authTab == 2, onClick = { authTab = 2; errorMsg = null }, text = { Text("Register") })
        }

        Spacer(Modifier.height(12.dp))

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (authTab) {
                    0 -> {
                        if (infoMsg != null) {
                            Surface(
                                color = MobiColors.TealAccent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Default.HourglassTop, contentDescription = null, tint = MobiColors.TealAccent, modifier = Modifier.size(18.dp))
                                    Text(infoMsg!!, color = MobiColors.TealAccent, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it; errorMsg = null; infoMsg = null },
                            label = { Text("Email") },
                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; errorMsg = null; infoMsg = null },
                            label = { Text("Password") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                isLoading = true
                                infoMsg = null
                                onLogin(
                                    email,
                                    password,
                                    { isLoading = false; onAuthenticated() },
                                    { err -> isLoading = false; errorMsg = err }
                                )
                            },
                            enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text("Sign In")
                        }
                        TextButton(
                            enabled = email.isNotBlank(),
                            onClick = { onForgotPassword(email) },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Forgot Password?")
                        }
                    }

                    1 -> {
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it.filter { c -> c.isDigit() || c == '+' }.take(13); errorMsg = null },
                            label = { Text("Mobile Number (+91)") },
                            leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (otpSent) {
                            OutlinedTextField(
                                value = otpCode,
                                onValueChange = { otpCode = it.filter { c -> c.isDigit() }.take(6); errorMsg = null },
                                label = { Text(if (BuildConfig.IS_DEMO) "Enter OTP (Demo: 123456)" else "Enter 6-Digit OTP") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!otpSent) {
                            Button(
                                enabled = phone.filter { it.isDigit() }.length >= 10 && !isLoading,
                                onClick = {
                                    isLoading = true
                                    onSendOtp(
                                        phone,
                                        activity,
                                        {
                                            isLoading = false
                                            otpSent = true
                                        },
                                        {
                                            isLoading = false
                                            onAuthenticated()
                                        },
                                        { err ->
                                            isLoading = false
                                            errorMsg = err
                                        }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Send OTP")
                            }
                        } else {
                            Button(
                                enabled = otpCode.length == 6 && !isLoading,
                                onClick = {
                                    isLoading = true
                                    onVerifyOtp(
                                        phone,
                                        otpCode,
                                        { isLoading = false; onAuthenticated() },
                                        { err -> isLoading = false; errorMsg = err }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Verify & Sign In")
                            }
                        }
                    }

                    else -> {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; errorMsg = null },
                            label = { Text("Full Name / Staff Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it; errorMsg = null },
                            label = { Text("Mobile Number") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it; errorMsg = null },
                            label = { Text("Email") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; errorMsg = null },
                            label = { Text("Password (min 6 chars)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text("Requested Role", style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = requestedRole == UserRole.STAFF,
                                onClick = { requestedRole = UserRole.STAFF },
                                label = { Text("Seller") },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = requestedRole == UserRole.FLOOR_STAFF,
                                onClick = { requestedRole = UserRole.FLOOR_STAFF },
                                label = { Text("Staff") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = requestedRole == UserRole.CASHIER,
                                onClick = { requestedRole = UserRole.CASHIER },
                                label = { Text("Cashier") },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = requestedRole == UserRole.ADMIN,
                                onClick = { requestedRole = UserRole.ADMIN },
                                label = { Text("Branch Admin") },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            "New signups require Admin approval before sign-in.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MobiColors.TextMuted
                        )
                        if (errorMsg != null) {
                            Text(errorMsg!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            enabled = !isLoading && name.isNotBlank() && email.isNotBlank() && password.length >= 6,
                            onClick = {
                                isLoading = true
                                errorMsg = null
                                infoMsg = null
                                onRegister(
                                    name,
                                    email,
                                    phone,
                                    password,
                                    requestedRole,
                                    { createdUser ->
                                        isLoading = false
                                        if (createdUser.isPending()) {
                                            password = ""
                                            authTab = 0
                                            infoMsg = "Account created for ${createdUser.email}. Pending Admin approval before sign-in."
                                        } else {
                                            onAuthenticated()
                                        }
                                    },
                                    { err -> isLoading = false; errorMsg = err }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text("Create Account")
                        }
                    }
                }
            }
        }

        if (BuildConfig.IS_DEMO) {
            Spacer(Modifier.height(16.dp))
            Text("Quick Demo Role Switcher", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
            Spacer(Modifier.height(6.dp))
            val roles = listOf(
                StaffUser("user-super", "Vikramaditya (Super Admin)", "superadmin@mobicart.in", "+91 98450 00001", UserRole.SUPER_ADMIN, "ALL"),
                StaffUser("user-owner", "Aarav (Owner - All Branches)", "owner@mobicart.in", "+91 98450 22334", UserRole.OWNER, "ALL"),
                StaffUser("user-admin-kora", "Neha (Admin - Koramangala)", "neha@mobicart.in", "+91 98450 22335", UserRole.ADMIN, "branch-kora"),
                StaffUser("user-floor-staff", "Ananya (Staff - Koramangala)", "staff@mobicart.in", "+91 98450 77881", UserRole.FLOOR_STAFF, "branch-kora"),
                StaffUser("user-cashier", "Karthik (Cashier - Koramangala)", "cashier@mobicart.in", "+91 98450 77882", UserRole.CASHIER, "branch-kora"),
                StaffUser("user-staff-indi", "Rohan (Seller - Daily Ops Only)", "rohan@mobicart.in", "+91 98450 55667", UserRole.STAFF, "branch-indi")
            )
            roles.forEach { roleUser ->
                OutlinedButton(
                    onClick = {
                        onDemoRolePick(roleUser)
                        onAuthenticated()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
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
