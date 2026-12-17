package com.mobicart.ui.screens.dashboard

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mobicart.ui.navigation.Routes
import com.mobicart.ui.theme.MobiColors
import com.mobicart.ui.viewmodel.MobiCartViewModel

private data class ActionTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val route: String
)

/**
 * Clean, minimalist, distraction-free Home Dashboard.
 * Financial metrics, stock valuation, profit reports, and repair counts live in the dedicated Reports tab.
 * Seller accounts only see daily operations: Buy Mobile, Sell Mobile, View Stock, Print/Generate Invoice.
 */
@Composable
fun DashboardScreen(
    vm: MobiCartViewModel,
    onNavigate: (String) -> Unit
) {
    val isSeller by vm.isSellerRole.collectAsState()
    val currentUser by vm.currentUser.collectAsState()
    val shopConfig by vm.shopConfig.collectAsState()
    val readyDevices by vm.readyToSellDevices.collectAsState()

    val sellerActions = remember {
        listOf(
            ActionTile("Buy Mobile", "1-Min Buyback & KYC", Icons.Default.AddShoppingCart, MobiColors.IndigoPrimary, Routes.BUY_PHONE),
            ActionTile("Sell Mobile", "Billing & Min-Price Check", Icons.Default.PointOfSale, MobiColors.EmeraldSuccess, Routes.SELL_PHONE),
            ActionTile("View Stock", "Ready to Sell & Search", Icons.Default.Inventory2, MobiColors.TealAccent, Routes.READY_STOCK),
            ActionTile("Print / Invoice", "Share WhatsApp & Print Bill", Icons.Default.ReceiptLong, MobiColors.AmberWarning, Routes.SALES_HISTORY)
        )
    }

    val adminActions = remember {
        listOf(
            ActionTile("Buy Mobile", "1-Min Buyback, KYC & Shapath", Icons.Default.AddShoppingCart, MobiColors.IndigoPrimary, Routes.BUY_PHONE),
            ActionTile("Sell Mobile", "Split Pay, Warranty & Print", Icons.Default.PointOfSale, MobiColors.EmeraldSuccess, Routes.SELL_PHONE),
            ActionTile("Ready Stock", "Categorized & Share Excel/PDF", Icons.Default.Inventory2, MobiColors.TealAccent, Routes.READY_STOCK),
            ActionTile("Reports", "Sales, Profit, Valuation & Cash", Icons.Default.Analytics, MobiColors.AmberWarning, Routes.REPORTS),
            ActionTile("Dealer Buy", "Bulk B2B Lot Intake", Icons.Default.LocalShipping, MobiColors.IndigoPrimary, Routes.DEALER_BUY),
            ActionTile("Phone Check", "13-Point Hardware Diagnostics", Icons.Default.FactCheck, MobiColors.TealAccent, Routes.DIAGNOSTICS),
            ActionTile("Stock Audit", "Rapid IMEI Shelf Verification", Icons.Default.QrCodeScanner, MobiColors.IndigoPrimary, Routes.STOCK_AUDIT),
            ActionTile("Dues & KYC", "Pending Balances & Register", Icons.Default.AccountBalanceWallet, MobiColors.AmberWarning, Routes.DUES)
        )
    }

    val actions = if (isSeller) sellerActions else adminActions

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Minimalist Header Card
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        shopConfig.shopName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${currentUser?.name ?: "Staff"} • ${currentUser?.role ?: ""}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MobiColors.TextMuted
                    )
                }
                Surface(
                    color = MobiColors.TealAccent.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        "${readyDevices.size} Ready",
                        color = MobiColors.TealAccent,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Text(
            if (isSeller) "Daily Operations" else "Quick Workspace",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MobiColors.TextMuted
        )

        // Clean 2-column grid of minimalist action cards
        actions.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { tile ->
                    ElevatedCard(
                        onClick = { onNavigate(tile.route) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = tile.accent.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = tile.icon,
                                    contentDescription = null,
                                    tint = tile.accent,
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .size(22.dp)
                                )
                            }
                            Text(tile.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(tile.subtitle, style = MaterialTheme.typography.labelSmall, color = MobiColors.TextMuted)
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        if (!isSeller) {
            OutlinedButton(
                onClick = { onNavigate(Routes.REPORTS) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open Full Reports & Profit Analytics")
            }
        }
    }
}
