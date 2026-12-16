package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.ui.components.BannerType
import com.example.ui.components.MobileNumberField
import com.example.ui.components.PasswordField
import com.example.ui.components.StatusBanner
import com.example.ui.theme.ApprovedGreenContainer
import com.example.ui.theme.ApprovedGreenContent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PendingOrangeContainer
import com.example.ui.theme.PendingOrangeContent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AdminTab(val label: String) {
    ORDERS("Orders"),
    SETUP("Setup"),
    RESELLERS("Resellers"),
    ACCOUNT("Account")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    adminMobileNumber: String,
    isDefaultPasswordActive: Boolean,
    registeredResellerCount: Int,
    activationCodes: List<ActivationCodeEntity>,
    adminSettings: AdminSettingsEntity,
    allPromos: List<TicketPromoEntity>,
    allResellers: List<ResellerEntity>,
    allOrders: List<VoucherOrderEntity>,
    isLoading: Boolean,
    credentialUpdateError: String?,
    credentialUpdateSuccess: String?,
    activationCodeActionError: String?,
    activationCodeActionSuccess: String?,
    adminFeedbackMessage: String?,
    adminFeedbackIsError: Boolean,
    mikrotikTestMessage: String?,
    mikrotikTestIsError: Boolean,
    adminErrorAlert: String?,
    onUpdateAdminCredentials: (
        newMobileNumber: String,
        newPassword: String,
        confirmPassword: String,
        onDone: () -> Unit
    ) -> Unit,
    onClearCredentialMessages: () -> Unit,
    onGenerateActivationCodes: (count: Int, commissionPercentInput: String) -> Unit,
    onCopyActivationCode: (String) -> Unit,
    onClearActivationCodeMessages: () -> Unit,
    onUploadGcashQr: (android.net.Uri) -> Unit,
    onSaveGcashDetails: (accountName: String, accountNumber: String) -> Unit,
    onSaveMikrotikSettings: (
        routerIp: String,
        username: String,
        password: String,
        hotspotHeaderName: String,
        hotspotServer: String,
        voucherCodeLength: Int,
        voucherCodeCharset: String
    ) -> Unit,
    onTestMikrotikConnection: (routerIp: String, username: String, password: String) -> Unit,
    onSavePromo: (
        promoId: Long?,
        title: String,
        priceInput: String,
        mikrotikProfile: String,
        isActive: Boolean,
        onDone: () -> Unit
    ) -> Unit,
    onDeletePromo: (Long) -> Unit,
    onUpdateResellerCommission: (
        resellerId: Long,
        commissionInput: String,
        onDone: () -> Unit
    ) -> Unit,
    onApproveOrder: (Long) -> Unit,
    onDismissErrorAlert: () -> Unit,
    onClearAdminFeedback: () -> Unit,
    onLogoutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableStateOf(AdminTab.ORDERS) }
    var showChangeCredentialsDialog by rememberSaveable { mutableStateOf(false) }

    val pendingOrdersCount = remember(allOrders) {
        allOrders.count { it.status == VoucherOrderEntity.STATUS_PENDING }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Admin • ${selectedTab.label}",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = onLogoutClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("admin_topbar_logout_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = stringResource(R.string.logout_button),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == AdminTab.ORDERS,
                    onClick = {
                        selectedTab = AdminTab.ORDERS
                        onClearAdminFeedback()
                    },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (pendingOrdersCount > 0) {
                                    Badge { Text("$pendingOrdersCount") }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReceiptLong,
                                contentDescription = null
                            )
                        }
                    },
                    label = { Text(AdminTab.ORDERS.label) },
                    modifier = Modifier.testTag("admin_tab_orders")
                )
                NavigationBarItem(
                    selected = selectedTab == AdminTab.SETUP,
                    onClick = {
                        selectedTab = AdminTab.SETUP
                        onClearAdminFeedback()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null
                        )
                    },
                    label = { Text(AdminTab.SETUP.label) },
                    modifier = Modifier.testTag("admin_tab_setup")
                )
                NavigationBarItem(
                    selected = selectedTab == AdminTab.RESELLERS,
                    onClick = {
                        selectedTab = AdminTab.RESELLERS
                        onClearAdminFeedback()
                        onClearActivationCodeMessages()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Group,
                            contentDescription = null
                        )
                    },
                    label = { Text(AdminTab.RESELLERS.label) },
                    modifier = Modifier.testTag("admin_tab_resellers")
                )
                NavigationBarItem(
                    selected = selectedTab == AdminTab.ACCOUNT,
                    onClick = {
                        selectedTab = AdminTab.ACCOUNT
                        onClearCredentialMessages()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null
                        )
                    },
                    label = { Text(AdminTab.ACCOUNT.label) },
                    modifier = Modifier.testTag("admin_tab_account")
                )
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing,
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                AdminTab.ORDERS -> {
                    AdminOrdersTab(
                        orders = allOrders,
                        isBusy = isLoading,
                        feedbackMessage = adminFeedbackMessage,
                        feedbackIsError = adminFeedbackIsError,
                        onApproveOrder = onApproveOrder
                    )
                }
                AdminTab.SETUP -> {
                    AdminSetupTab(
                        adminSettings = adminSettings,
                        promos = allPromos,
                        isBusy = isLoading,
                        feedbackMessage = adminFeedbackMessage,
                        feedbackIsError = adminFeedbackIsError,
                        mikrotikTestMessage = mikrotikTestMessage,
                        mikrotikTestIsError = mikrotikTestIsError,
                        onUploadGcashQr = onUploadGcashQr,
                        onSaveGcashDetails = onSaveGcashDetails,
                        onSaveMikrotikSettings = onSaveMikrotikSettings,
                        onTestMikrotikConnection = onTestMikrotikConnection,
                        onSavePromo = onSavePromo,
                        onDeletePromo = onDeletePromo,
                        onClearFeedback = onClearAdminFeedback
                    )
                }
                AdminTab.RESELLERS -> {
                    AdminResellersTab(
                        resellers = allResellers,
                        activationCodes = activationCodes,
                        isBusy = isLoading,
                        feedbackMessage = adminFeedbackMessage,
                        feedbackIsError = adminFeedbackIsError,
                        activationCodeActionError = activationCodeActionError,
                        activationCodeActionSuccess = activationCodeActionSuccess,
                        onUpdateResellerCommission = onUpdateResellerCommission,
                        onGenerateActivationCodes = onGenerateActivationCodes,
                        onCopyActivationCode = onCopyActivationCode,
                        onClearActivationCodeMessages = onClearActivationCodeMessages,
                        onClearFeedback = onClearAdminFeedback
                    )
                }
                AdminTab.ACCOUNT -> {
                    AdminAccountTab(
                        adminMobileNumber = adminMobileNumber,
                        isDefaultPasswordActive = isDefaultPasswordActive,
                        registeredResellerCount = registeredResellerCount,
                        unusedCodesCount = activationCodes.count { !it.isUsed },
                        credentialUpdateSuccess = credentialUpdateSuccess,
                        onOpenChangeCredentials = {
                            onClearCredentialMessages()
                            showChangeCredentialsDialog = true
                        },
                        onLogoutClick = onLogoutClick
                    )
                }
            }
        }
    }

    if (adminErrorAlert != null) {
        AlertDialog(
            onDismissRequest = onDismissErrorAlert,
            title = { Text("MikroTik Router Error") },
            text = {
                Text(
                    text = adminErrorAlert,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = onDismissErrorAlert,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("OK")
                }
            }
        )
    }

    if (showChangeCredentialsDialog) {
        ChangeAdminCredentialsDialog(
            currentMobileNumber = adminMobileNumber,
            isLoading = isLoading,
            errorMessage = credentialUpdateError,
            onDismiss = {
                onClearCredentialMessages()
                showChangeCredentialsDialog = false
            },
            onSave = { newMobile, newPass, confirmPass ->
                onUpdateAdminCredentials(newMobile, newPass, confirmPass) {
                    showChangeCredentialsDialog = false
                }
            },
            onInputChanged = onClearCredentialMessages
        )
    }
}

@Composable
private fun AdminOrdersTab(
    orders: List<VoucherOrderEntity>,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onApproveOrder: (Long) -> Unit
) {
    val pendingOrders = remember(orders) {
        orders.filter { it.status == VoucherOrderEntity.STATUS_PENDING }
    }
    val approvedOrders = remember(orders) {
        orders.filter { it.status == VoucherOrderEntity.STATUS_APPROVED }
    }
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • hh:mm a", Locale.getDefault()) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        item {
            StatusBanner(
                message = feedbackMessage,
                type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
                testTag = "admin_orders_feedback_banner"
            )
        }

        item {
            Text(
                text = "Pending Orders (${pendingOrders.size})",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        if (pendingOrders.isEmpty()) {
            item {
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("empty_pending_orders_state")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(38.dp)
                        )
                        Text(
                            text = "No pending orders",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Reseller GCash payment submissions will appear here for approval.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(pendingOrders, key = { it.id }) { order ->
                AdminOrderCard(
                    order = order,
                    dateLabel = dateFormatter.format(Date(order.createdAt)),
                    isBusy = isBusy,
                    onApproveClick = { onApproveOrder(order.id) }
                )
            }
        }

        if (approvedOrders.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Approved Orders (${approvedOrders.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(approvedOrders, key = { it.id }) { order ->
                AdminOrderCard(
                    order = order,
                    dateLabel = dateFormatter.format(Date(order.approvedAt ?: order.createdAt)),
                    isBusy = isBusy,
                    onApproveClick = {}
                )
            }
        }
    }
}

@Composable
private fun AdminOrderCard(
    order: VoucherOrderEntity,
    dateLabel: String,
    isBusy: Boolean,
    onApproveClick: () -> Unit
) {
    val isPending = order.status == VoucherOrderEntity.STATUS_PENDING

    ElevatedCard(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_order_card_${order.id}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(18.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Order #${order.id} • ${order.resellerName}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${order.resellerMobileNumber} • $dateLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    color = if (isPending) PendingOrangeContainer else ApprovedGreenContainer,
                    contentColor = if (isPending) PendingOrangeContent else ApprovedGreenContent,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(
                            imageVector = if (isPending) {
                                Icons.Rounded.HourglassEmpty
                            } else {
                                Icons.Rounded.CheckCircle
                            },
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = order.status,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    AdminDetailLine("Promo", "${order.promoTitle} (${order.mikrotikProfile})")
                    AdminDetailLine("Quantity", "${order.quantity} tickets")
                    AdminDetailLine(
                        "Net Amount (GCash)",
                        "₱${"%,.2f".format(Locale.US, order.netAmountToPay)}"
                    )
                    AdminDetailLine("GCash Ref #", order.gcashRefNumber)
                }
            }

            val receiptFile = order.receiptImagePath?.let { File(it) }?.takeIf { it.exists() }
            if (receiptFile != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AsyncImage(
                        model = receiptFile,
                        contentDescription = "Uploaded GCash receipt",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Text(
                        text = "GCash receipt screenshot attached",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isPending) {
                Button(
                    onClick = onApproveClick,
                    enabled = !isBusy,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("approve_order_button_${order.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ConfirmationNumber,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Approve & Generate Tickets",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            } else {
                val commentInfo = order.mikrotikComment.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                Text(
                    text = "Created ${order.codesList().size} MikroTik vouchers$commentInfo",
                    style = MaterialTheme.typography.bodySmall,
                    color = ApprovedGreenContent,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun AdminDetailLine(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun AdminAccountTab(
    adminMobileNumber: String,
    isDefaultPasswordActive: Boolean,
    registeredResellerCount: Int,
    unusedCodesCount: Int,
    credentialUpdateSuccess: String?,
    onOpenChangeCredentials: () -> Unit,
    onLogoutClick: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_welcome_header")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(22.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = null,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Welcome, Administrator",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = adminMobileNumber,
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                            modifier = Modifier.testTag("admin_dashboard_mobile_number")
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = if (isDefaultPasswordActive) {
                            "Using Default Credentials — Update Recommended"
                        } else {
                            "Custom Admin Credentials Active"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        StatusBanner(
            message = credentialUpdateSuccess,
            type = BannerType.SUCCESS,
            testTag = "admin_credentials_success_banner"
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            ElevatedCard(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Badge,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "$registeredResellerCount",
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                    Text(
                        text = "Registered Resellers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            ElevatedCard(
                shape = MaterialTheme.shapes.medium,
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                modifier = Modifier.weight(1f)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ConfirmationNumber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "$unusedCodesCount",
                        style = MaterialTheme.typography.headlineMedium,
                        fontFamily = JetBrainsMonoFontFamily
                    )
                    Text(
                        text = "Unused Invite Codes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        ElevatedCard(
            onClick = onOpenChangeCredentials,
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("change_admin_credentials_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.change_admin_credentials),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Update your admin mobile number and replace the default password.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onLogoutClick,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("admin_logout_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = null
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.logout_button),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun ChangeAdminCredentialsDialog(
    currentMobileNumber: String,
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (newMobileNumber: String, newPassword: String, confirmPassword: String) -> Unit,
    onInputChanged: () -> Unit
) {
    var newMobileNumber by rememberSaveable { mutableStateOf(currentMobileNumber) }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var newPasswordVisible by rememberSaveable { mutableStateOf(false) }
    var confirmPasswordVisible by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        title = {
            Text(
                text = "Update Admin Credentials",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Set a new Admin mobile number and password. Once saved, the default login hint will be hidden.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                StatusBanner(
                    message = errorMessage,
                    type = BannerType.ERROR,
                    testTag = "change_admin_error_banner"
                )

                MobileNumberField(
                    value = newMobileNumber,
                    onValueChange = {
                        newMobileNumber = it
                        onInputChanged()
                    },
                    label = "New Admin Mobile Number",
                    imeAction = ImeAction.Next,
                    isError = errorMessage != null,
                    testTag = "new_admin_mobile_input"
                )

                PasswordField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        onInputChanged()
                    },
                    label = "New Password",
                    passwordVisible = newPasswordVisible,
                    onTogglePasswordVisibility = { newPasswordVisible = !newPasswordVisible },
                    imeAction = ImeAction.Next,
                    isError = errorMessage != null,
                    testTag = "new_admin_password_input",
                    toggleTestTag = "new_admin_password_toggle"
                )

                PasswordField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        onInputChanged()
                    },
                    label = "Confirm New Password",
                    passwordVisible = confirmPasswordVisible,
                    onTogglePasswordVisibility = {
                        confirmPasswordVisible = !confirmPasswordVisible
                    },
                    imeAction = ImeAction.Done,
                    onImeAction = {
                        if (!isLoading) onSave(newMobileNumber, newPassword, confirmPassword)
                    },
                    isError = errorMessage != null,
                    testTag = "confirm_new_admin_password_input",
                    toggleTestTag = "confirm_new_admin_password_toggle"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(newMobileNumber, newPassword, confirmPassword) },
                enabled = !isLoading,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_admin_credentials_button")
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isLoading,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    )
}
