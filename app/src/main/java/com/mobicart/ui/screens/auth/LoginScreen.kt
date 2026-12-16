package com.mobicart.ui.screens.auth

import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mobicart.BuildConfig
import com.mobicart.data.model.StaffUser
import com.mobicart.data.model.UserRole
import com.mobicart.ui.theme.MobiColors

@Composable
fun LoginScreen(
    onLogin: (email: String, pass: String, onSuccess: () -> Unit, onError: (String) -> Unit) -> Unit,
    onDemoRolePick: (StaffUser) -> Unit,
    onAuthenticated: () -> Unit
) {
    var email by remember { mutableStateOf(if (BuildConfig.IS_DEMO) "owner@mobicart.in" else "") }
    var password by remember { mutableStateOf(if (BuildConfig.IS_DEMO) "demo1234" else "") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.PhoneAndroid,
            contentDescription = null,
            tint = MobiColors.IndigoPrimary,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text("MobiCart", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(
            "Second-Hand Mobile Purchase & Multi-Branch Store Suite",
            style = MaterialTheme.typography.bodySmall,
            color = MobiColors.TextMuted
        )

        if (BuildConfig.IS_DEMO) {
            Spacer(Modifier.height(12.dp))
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

        Spacer(Modifier.height(24.dp))

        ElevatedCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Staff / Owner Sign In", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; errorMsg = null },
                    label = { Text("Email") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; errorMsg = null },
                    label = { Text("Password") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (errorMsg != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(errorMsg!!, color = MobiColors.RoseDanger, style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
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
                                errorMsg = err
                            }
                        )
                    },
                    enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text("Sign In")
                }
            }
        }

        if (BuildConfig.IS_DEMO) {
            Spacer(Modifier.height(16.dp))
            Text("Quick Demo Role Switcher", style = MaterialTheme.typography.labelMedium, color = MobiColors.TextMuted)
            Spacer(Modifier.height(8.dp))
            val roles = listOf(
                StaffUser("user-owner", "Aarav (Owner - All Branches)", "owner@mobicart.in", UserRole.OWNER, "ALL"),
                StaffUser("user-admin-kora", "Neha (Admin - Koramangala)", "neha@mobicart.in", UserRole.ADMIN, "branch-kora"),
                StaffUser("user-staff-indi", "Rohan (Staff - Indiranagar Locked)", "rohan@mobicart.in", UserRole.STAFF, "branch-indi")
            )
            roles.forEach { roleUser ->
                OutlinedButton(
                    onClick = {
                        onDemoRolePick(roleUser)
                        onAuthenticated()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                ) {
                    Icon(
                        if (roleUser.role == UserRole.STAFF) Icons.Default.Lock else Icons.Default.VerifiedUser,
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
