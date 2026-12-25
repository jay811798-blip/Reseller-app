package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.BarangayEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.VoucherCodeEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.MonthYearKey
import com.example.data.repository.PromoDraft
import com.example.data.repository.RelaySyncRepository
import com.example.data.repository.VoucherRepository
import com.example.ui.components.AdminMonthlyReportsContent
import com.example.ui.components.BannerType
import com.example.ui.components.MobileNumberField
import com.example.ui.components.PasswordField
import com.example.ui.components.PromoEditorDialog
import com.example.ui.components.StatusBanner
import com.example.ui.components.VoucherCodeEmptyStateCard
import com.example.ui.components.VoucherCodeLifecycleCard
import com.example.ui.components.VoucherLifecycleSyncHeader
import com.example.ui.theme.ApprovedGreenContainer
import com.example.ui.theme.ApprovedGreenContent
import com.example.ui.theme.ErrorContainerDark
import com.example.ui.theme.ErrorRedDark
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PendingOrangeContainer
import com.example.ui.theme.PendingOrangeContent
import com.example.util.StorageHelper
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AdminTab(val label: String) {
    OVERVIEW("Dashboard"),
    ORDERS("Orders"),
    SETUP("Setup"),
    RESELLERS("Resellers"),
    ACCOUNT("Account")
}

private enum class AdminOrdersSubTab {
    PENDING,
    UNSOLD,
    SOLD_USED,
    REPORTS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    adminMobileNumber: String,
    isDefaultPasswordActive: Boolean,
    registeredResellerCount: Int,
    activationCodes: List<ActivationCodeEntity>,
    adminSettings: AdminSettingsEntity,
    allBarangays: List<BarangayEntity>,
    allResellers: List<ResellerEntity>,
    allOrders: List<VoucherOrderEntity>,
    allVoucherCodes: List<VoucherCodeEntity> = emptyList(),
    isSyncingTicketUsage: Boolean = false,
    onSyncTicketUsage: () -> Unit = {},
    isLoading: Boolean,
    credentialUpdateError: String?,
    credentialUpdateSuccess: String?,
    activationCodeActionError: String?,
    activationCodeActionSuccess: String?,
    adminFeedbackMessage: String?,
    adminFeedbackIsError: Boolean,
    adminErrorAlert: String?,
    pendingFallbackOrderId: Long?,
    onOpenBarangayPage: (Long) -> Unit,
    onOpenResellerDetail: (Long) -> Unit,
    onAddBarangay: (
        name: String,
        remoteHostPort: String,
        apiMode: String,
        apiUsername: String,
        apiPassword: String,
        hotspotServer: String,
        hotspotHeaderName: String,
        voucherCodeLength: Int,
        initialPromos: List<PromoDraft>,
        onDone: () -> Unit
    ) -> Unit,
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
    onUpdateResellerCommission: (
        resellerId: Long,
        commissionInput: String,
        onDone: () -> Unit
    ) -> Unit,
    onApproveOrder: (Long) -> Unit,
    onApproveOrderOfflinePreview: (Long) -> Unit,
    onRejectOrder: (Long, String?) -> Unit,
    onDismissErrorAlert: () -> Unit,
    onClearAdminFeedback: () -> Unit,
    onLogoutClick: () -> Unit,
    isSyncing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    onSetupTabOpened: () -> Unit = {},
    approvingOrderIds: Set<Long> = emptySet(),
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableStateOf(AdminTab.OVERVIEW) }
    var selectedOrdersSubTab by rememberSaveable { mutableStateOf(AdminOrdersSubTab.PENDING) }
    var showChangeCredentialsDialog by rememberSaveable { mutableStateOf(false) }
    var showAddBarangayDialog by rememberSaveable { mutableStateOf(false) }
    var orderToReject by remember { mutableStateOf<VoucherOrderEntity?>(null) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == AdminTab.SETUP) {
            onSetupTabOpened()
        }
    }

    val pendingOrdersCount = remember(allOrders) {
        allOrders.count { it.isPendingOrProcessing() }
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
                        onClick = onRefreshClick,
                        enabled = !isSyncing,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("admin_topbar_refresh_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Sync from server"
                        )
                    }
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
                    selected = selectedTab == AdminTab.OVERVIEW,
                    onClick = {
                        selectedTab = AdminTab.OVERVIEW
                        onClearAdminFeedback()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Dashboard,
                            contentDescription = null
                        )
                    },
                    label = { Text(AdminTab.OVERVIEW.label, maxLines = 1) },
                    modifier = Modifier.testTag("admin_tab_overview")
                )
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
                    label = { Text(AdminTab.ORDERS.label, maxLines = 1) },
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
                    label = { Text(AdminTab.SETUP.label, maxLines = 1) },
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
                    label = { Text(AdminTab.RESELLERS.label, maxLines = 1) },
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
                    label = { Text(AdminTab.ACCOUNT.label, maxLines = 1) },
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
                AdminTab.OVERVIEW -> {
                    AdminMainOverviewTab(
                        barangays = allBarangays,
                        resellers = allResellers,
                        orders = allOrders,
                        feedbackMessage = adminFeedbackMessage,
                        feedbackIsError = adminFeedbackIsError,
                        onOpenOrdersTab = {
                            selectedOrdersSubTab = AdminOrdersSubTab.PENDING
                            selectedTab = AdminTab.ORDERS
                            onClearAdminFeedback()
                        },
                        onOpenReportsTab = {
                            selectedOrdersSubTab = AdminOrdersSubTab.REPORTS
                            selectedTab = AdminTab.ORDERS
                            onClearAdminFeedback()
                        },
                        onOpenBarangayPage = onOpenBarangayPage,
                        onAddBarangayClick = {
                            onClearAdminFeedback()
                            showAddBarangayDialog = true
                        }
                    )
                }
                AdminTab.ORDERS -> {
                    AdminOrdersTab(
                        orders = allOrders,
                        voucherCodes = allVoucherCodes,
                        activeSubTab = selectedOrdersSubTab,
                        onSelectSubTab = { selectedOrdersSubTab = it },
                        isSyncingTicketUsage = isSyncingTicketUsage,
                        onSyncTicketUsage = onSyncTicketUsage,
                        isBusy = isLoading,
                        approvingOrderIds = approvingOrderIds,
                        feedbackMessage = adminFeedbackMessage,
                        feedbackIsError = adminFeedbackIsError,
                        onApproveOrder = onApproveOrder,
                        onRejectOrder = { order -> orderToReject = order }
                    )
                }
                AdminTab.SETUP -> {
                    AdminSetupTab(
                        adminSettings = adminSettings,
                        isBusy = isLoading,
                        feedbackMessage = adminFeedbackMessage,
                        feedbackIsError = adminFeedbackIsError,
                        onUploadGcashQr = onUploadGcashQr,
                        onSaveGcashDetails = onSaveGcashDetails,
                        onClearFeedback = onClearAdminFeedback
                    )
                }
                AdminTab.RESELLERS -> {
                    AdminResellersTab(
                        resellers = allResellers,
                        orders = allOrders,
                        activationCodes = activationCodes,
                        isBusy = isLoading,
                        feedbackMessage = adminFeedbackMessage,
                        feedbackIsError = adminFeedbackIsError,
                        activationCodeActionError = activationCodeActionError,
                        activationCodeActionSuccess = activationCodeActionSuccess,
                        onOpenResellerDetail = onOpenResellerDetail,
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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = adminErrorAlert,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (pendingFallbackOrderId != null) {
                        Text(
                            text = "No physical MikroTik router reachable in preview? You can keep it PENDING or simulate offline approval for UI testing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = onDismissErrorAlert,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Keep Pending")
                }
            },
            dismissButton = {
                if (pendingFallbackOrderId != null) {
                    TextButton(
                        onClick = { onApproveOrderOfflinePreview(pendingFallbackOrderId) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("approve_offline_preview_button")
                    ) {
                        Text("Approve Offline (Preview)")
                    }
                }
            }
        )
    }

    val rejecting = orderToReject
    if (rejecting != null) {
        RejectOrderDialog(
            order = rejecting,
            isBusy = isLoading,
            onDismiss = { orderToReject = null },
            onConfirmReject = { reason ->
                onRejectOrder(rejecting.id, reason)
                orderToReject = null
            }
        )
    }

    if (showAddBarangayDialog) {
        AddBarangayDialog(
            isBusy = isLoading,
            onDismiss = { showAddBarangayDialog = false },
            onSave = { name, hostPort, apiMode, user, pass, server, header, codeLen, initialPromos ->
                onAddBarangay(
                    name,
                    hostPort,
                    apiMode,
                    user,
                    pass,
                    server,
                    header,
                    codeLen,
                    initialPromos
                ) {
                    showAddBarangayDialog = false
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
private fun AdminMainOverviewTab(
    barangays: List<BarangayEntity>,
    resellers: List<ResellerEntity>,
    orders: List<VoucherOrderEntity>,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onOpenOrdersTab: () -> Unit,
    onOpenReportsTab: () -> Unit = {},
    onOpenBarangayPage: (Long) -> Unit,
    onAddBarangayClick: () -> Unit
) {
    val currentMonth = remember { MonthYearKey.current() }
    val onlineCount = remember(barangays) {
        barangays.count { it.connectionStatus == BarangayEntity.STATUS_ONLINE }
    }
    val pendingOrders = remember(orders) {
        orders.filter { it.isPendingOrProcessing() }
    }
    val monthlyStats = remember(orders, currentMonth) {
        VoucherRepository.computeMonthlySummary(orders, currentMonth)
    }
    val resellerCountByBarangay = remember(resellers) {
        resellers.groupBy { it.barangayId }.mapValues { it.value.size }
    }
    val pendingByBarangay = remember(pendingOrders) {
        pendingOrders.groupBy { it.barangayId }.mapValues { it.value.size }
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 620.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        if (!feedbackMessage.isNullOrBlank()) {
            item {
                StatusBanner(
                    message = feedbackMessage,
                    type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
                    testTag = "admin_overview_feedback_banner"
                )
            }
        }

        // Top Summary Cards (2x2 Grid)
        item {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.testTag("admin_summary_cards")
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SummaryMetricCard(
                        title = "Active Barangays",
                        value = "$onlineCount / ${barangays.size}",
                        subtitle = "Online routers",
                        icon = Icons.Rounded.Wifi,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("summary_active_barangays")
                    )
                    SummaryMetricCard(
                        title = "Pending Requests",
                        value = "${pendingOrders.size}",
                        subtitle = if (pendingOrders.isNotEmpty()) "View in Orders tab" else "All processed",
                        icon = Icons.Rounded.HourglassEmpty,
                        accentColor = if (pendingOrders.isNotEmpty()) {
                            Color(0xFFF59E0B)
                        } else {
                            MaterialTheme.colorScheme.secondary
                        },
                        onClick = onOpenOrdersTab,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("summary_pending_requests")
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SummaryMetricCard(
                        title = "Monthly Tickets Sold",
                        value = "${monthlyStats.ticketsBought}",
                        subtitle = currentMonth.label(),
                        icon = Icons.Rounded.ConfirmationNumber,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenReportsTab,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("summary_monthly_tickets")
                    )
                    SummaryMetricCard(
                        title = "Monthly Sales / Comm.",
                        value = "₱${"%,.0f".format(Locale.US, monthlyStats.grossSales)}",
                        subtitle = "Comm: ₱${"%,.0f".format(Locale.US, monthlyStats.resellerCommission)}",
                        icon = Icons.Rounded.Payments,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenReportsTab,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("summary_monthly_sales")
                    )
                }
            }
        }

        // Barangays List + "+ Add Barangay"
        item {
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Barangays (${barangays.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Tap any barangay to configure MikroTik & resellers",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onAddBarangayClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("add_barangay_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Barangay")
                }
            }
        }

        items(barangays, key = { "brgy_${it.id}" }) { barangay ->
            BarangayListCard(
                barangay = barangay,
                resellerCount = resellerCountByBarangay[barangay.id] ?: 0,
                pendingCount = pendingByBarangay[barangay.id] ?: 0,
                onClick = { onOpenBarangayPage(barangay.id) }
            )
        }
    }
}

@Composable
private fun SummaryMetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val cardContent: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = accentColor.copy(alpha = 0.16f),
                    contentColor = accentColor,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (onClick != null) {
        ElevatedCard(
            onClick = onClick,
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = modifier.minimumInteractiveComponentSize()
        ) {
            cardContent()
        }
    } else {
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = modifier
        ) {
            cardContent()
        }
    }
}

@Composable
private fun BarangayListCard(
    barangay: BarangayEntity,
    resellerCount: Int,
    pendingCount: Int,
    onClick: () -> Unit
) {
    val isOnline = barangay.connectionStatus == BarangayEntity.STATUS_ONLINE
    val isOffline = barangay.connectionStatus == BarangayEntity.STATUS_OFFLINE
    val statusBg = when {
        isOnline -> ApprovedGreenContainer
        isOffline -> ErrorContainerDark
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val statusFg = when {
        isOnline -> ApprovedGreenContent
        isOffline -> ErrorRedDark
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dotColor = when {
        isOnline -> Color(0xFF22C55E)
        isOffline -> Color(0xFFEF4444)
        else -> Color(0xFF94A3B8)
    }

    OutlinedCard(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag("barangay_card_${barangay.id}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(46.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.LocationCity,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = barangay.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        color = statusBg,
                        contentColor = statusFg,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Text(
                                text = barangay.connectionStatus,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Text(
                    text = barangay.remoteHostPort,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "$resellerCount ${if (resellerCount == 1) "Reseller" else "Resellers"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "• ${if (barangay.apiMode == BarangayEntity.API_MODE_ROUTEROS_8728) "RouterOS 8728" else "REST API"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (pendingCount > 0) {
                        Text(
                            text = "• $pendingCount pending",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFF59E0B),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${barangay.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AdminOrdersTab(
    orders: List<VoucherOrderEntity>,
    voucherCodes: List<VoucherCodeEntity> = emptyList(),
    activeSubTab: AdminOrdersSubTab = AdminOrdersSubTab.PENDING,
    onSelectSubTab: (AdminOrdersSubTab) -> Unit = {},
    isSyncingTicketUsage: Boolean = false,
    onSyncTicketUsage: () -> Unit = {},
    isBusy: Boolean,
    approvingOrderIds: Set<Long> = emptySet(),
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onApproveOrder: (Long) -> Unit,
    onRejectOrder: (VoucherOrderEntity) -> Unit
) {
    val pendingOrders = remember(orders) {
        orders.filter { it.isPendingOrProcessing() }
    }
    val unsoldCodes = remember(voucherCodes) {
        voucherCodes.filter { it.status == VoucherCodeEntity.STATUS_UNSOLD }
    }
    val soldUsedCodes = remember(voucherCodes) {
        voucherCodes.filter { it.status == VoucherCodeEntity.STATUS_SOLD_USED }
    }
    var codeSearchQuery by rememberSaveable { mutableStateOf("") }
    val currentMonth = remember { MonthYearKey.current() }
    var reportYear by rememberSaveable { mutableIntStateOf(currentMonth.year) }
    var reportMonth by rememberSaveable { mutableIntStateOf(currentMonth.monthZeroBased) }
    val activeReportMonth = remember(reportYear, reportMonth) {
        MonthYearKey(reportYear, reportMonth)
    }

    val filteredUnsold = remember(unsoldCodes, codeSearchQuery) {
        val q = codeSearchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) unsoldCodes else unsoldCodes.filter {
            it.code.lowercase(Locale.US).contains(q) ||
                it.promoTitle.lowercase(Locale.US).contains(q) ||
                it.originBarangay.lowercase(Locale.US).contains(q) ||
                it.resellerMobileNumber.lowercase(Locale.US).contains(q)
        }
    }
    val filteredSold = remember(soldUsedCodes, codeSearchQuery) {
        val q = codeSearchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) soldUsedCodes else soldUsedCodes.filter {
            it.code.lowercase(Locale.US).contains(q) ||
                it.promoTitle.lowercase(Locale.US).contains(q) ||
                it.originBarangay.lowercase(Locale.US).contains(q) ||
                it.resellerMobileNumber.lowercase(Locale.US).contains(q)
        }
    }
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • hh:mm a", Locale.getDefault()) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        if (!feedbackMessage.isNullOrBlank()) {
            item {
                StatusBanner(
                    message = feedbackMessage,
                    type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
                    testTag = "admin_orders_feedback_banner"
                )
            }
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = activeSubTab == AdminOrdersSubTab.PENDING,
                    onClick = { onSelectSubTab(AdminOrdersSubTab.PENDING) },
                    label = { Text("Pending (${pendingOrders.size})") },
                    modifier = Modifier.testTag("admin_subtab_pending")
                )
                FilterChip(
                    selected = activeSubTab == AdminOrdersSubTab.UNSOLD,
                    onClick = { onSelectSubTab(AdminOrdersSubTab.UNSOLD) },
                    label = { Text("Unsold (Unused) (${unsoldCodes.size})") },
                    modifier = Modifier.testTag("admin_subtab_unsold")
                )
                FilterChip(
                    selected = activeSubTab == AdminOrdersSubTab.SOLD_USED,
                    onClick = { onSelectSubTab(AdminOrdersSubTab.SOLD_USED) },
                    label = { Text("Sold / Used (${soldUsedCodes.size})") },
                    modifier = Modifier.testTag("admin_subtab_sold")
                )
                FilterChip(
                    selected = activeSubTab == AdminOrdersSubTab.REPORTS,
                    onClick = { onSelectSubTab(AdminOrdersSubTab.REPORTS) },
                    label = { Text("Reports") },
                    modifier = Modifier.testTag("admin_subtab_reports")
                )
            }
        }

        when (activeSubTab) {
            AdminOrdersSubTab.UNSOLD -> {
                item {
                    VoucherLifecycleSyncHeader(
                        isSoldTab = false,
                        count = filteredUnsold.size,
                        searchQuery = codeSearchQuery,
                        onSearchQueryChange = { codeSearchQuery = it },
                        isSyncingUsage = isSyncingTicketUsage,
                        onSyncUsageClick = onSyncTicketUsage,
                        testTagPrefix = "admin_unsold"
                    )
                }
                if (filteredUnsold.isEmpty()) {
                    item {
                        VoucherCodeEmptyStateCard(
                            isSoldTab = false,
                            hasSearchQuery = codeSearchQuery.isNotBlank()
                        )
                    }
                } else {
                    items(filteredUnsold, key = { "admin_unsold_${it.id}" }) { codeItem ->
                        VoucherCodeLifecycleCard(
                            item = codeItem,
                            showResellerMobile = true,
                            onCopyCode = {},
                            modifier = Modifier.testTag("admin_unsold_code_${codeItem.code}")
                        )
                    }
                }
                return@LazyColumn
            }
            AdminOrdersSubTab.SOLD_USED -> {
                item {
                    VoucherLifecycleSyncHeader(
                        isSoldTab = true,
                        count = filteredSold.size,
                        searchQuery = codeSearchQuery,
                        onSearchQueryChange = { codeSearchQuery = it },
                        isSyncingUsage = isSyncingTicketUsage,
                        onSyncUsageClick = onSyncTicketUsage,
                        testTagPrefix = "admin_sold"
                    )
                }
                if (filteredSold.isEmpty()) {
                    item {
                        VoucherCodeEmptyStateCard(
                            isSoldTab = true,
                            hasSearchQuery = codeSearchQuery.isNotBlank()
                        )
                    }
                } else {
                    items(filteredSold, key = { "admin_sold_${it.id}" }) { codeItem ->
                        VoucherCodeLifecycleCard(
                            item = codeItem,
                            showResellerMobile = true,
                            onCopyCode = {},
                            modifier = Modifier.testTag("admin_sold_code_${codeItem.code}")
                        )
                    }
                }
                return@LazyColumn
            }
            AdminOrdersSubTab.REPORTS -> {
                item {
                    AdminMonthlyReportsContent(
                        orders = orders,
                        activeMonthKey = activeReportMonth,
                        onPreviousMonth = {
                            val prev = activeReportMonth.previous()
                            reportYear = prev.year
                            reportMonth = prev.monthZeroBased
                        },
                        onNextMonth = {
                            val next = activeReportMonth.next()
                            reportYear = next.year
                            reportMonth = next.monthZeroBased
                        }
                    )
                }
                return@LazyColumn
            }
            AdminOrdersSubTab.PENDING -> Unit
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Pending Requests (${pendingOrders.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Approved requests move automatically to Unsold (Unused) & monthly Reports.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
                            text = "No pending requests",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Reseller voucher/load requests will appear here for approval.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(pendingOrders, key = { it.id }) { order ->
                val isProcessing = order.status == VoucherOrderEntity.STATUS_PROCESSING || order.id in approvingOrderIds
                AdminOrderCard(
                    order = order,
                    dateLabel = dateFormatter.format(Date(order.createdAt)),
                    isBusy = isBusy,
                    isProcessing = isProcessing,
                    onApproveClick = { onApproveOrder(order.id) },
                    onRejectClick = { onRejectOrder(order) }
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
    isProcessing: Boolean = order.status == VoucherOrderEntity.STATUS_PROCESSING,
    onApproveClick: () -> Unit,
    onRejectClick: () -> Unit
) {
    val isPending = order.status == VoucherOrderEntity.STATUS_PENDING
    val isRejected = order.status == VoucherOrderEntity.STATUS_REJECTED
    val isPendingOrProcessing = isPending || isProcessing
    val generatedCount = remember(order.id, order.batchItemsJson, order.generatedCodes) {
        order.generatedCount()
    }
    val remainingCount = (order.quantity - generatedCount).coerceAtLeast(0)

    val badgeContainer = when {
        isPendingOrProcessing -> PendingOrangeContainer
        isRejected -> ErrorContainerDark
        else -> ApprovedGreenContainer
    }
    val badgeContent = when {
        isPendingOrProcessing -> PendingOrangeContent
        isRejected -> ErrorRedDark
        else -> ApprovedGreenContent
    }
    val badgeIcon = when {
        isPendingOrProcessing -> Icons.Rounded.HourglassEmpty
        isRejected -> Icons.Rounded.Cancel
        else -> Icons.Rounded.CheckCircle
    }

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
                    color = badgeContainer,
                    contentColor = badgeContent,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(
                                color = badgeContent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(13.dp)
                            )
                        } else {
                            Icon(
                                imageVector = badgeIcon,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        Text(
                            text = if (isProcessing) VoucherOrderEntity.STATUS_PROCESSING else order.status,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            val orderLineItems = remember(order.batchItemsJson, order.promoTitle, order.quantity) {
                order.lineItems()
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
                    if (order.originBarangay.isNotBlank()) {
                        AdminDetailLine("Origin Barangay", order.originBarangay)
                    }
                    if (order.isMultiItemBatch()) {
                        Text(
                            text = order.itemizedSummaryText(),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(vertical = 2.dp)
                                .testTag("admin_order_batch_summary_${order.id}")
                        )
                        orderLineItems.forEach { item ->
                            AdminDetailLine(
                                "${item.quantity}x ${item.promoTitle} (${item.mikrotikProfile})",
                                "₱${"%,.2f".format(Locale.US, item.lineTotal)}"
                            )
                        }
                    } else {
                        AdminDetailLine("Promo", "${order.promoTitle} (${order.mikrotikProfile})")
                    }
                    AdminDetailLine("Total Quantity", "${order.quantity} pcs")
                    AdminDetailLine(
                        "Net Amount (GCash)",
                        "₱${"%,.2f".format(Locale.US, order.netAmountToPay)}"
                    )
                    if (order.gcashRefNumber.isNotBlank()) {
                        AdminDetailLine("GCash Ref #", order.gcashRefNumber)
                    } else {
                        AdminDetailLine(
                            "Payment Proof",
                            if (order.receiptImagePath != null) "GCash Receipt Screenshot" else "Pending Proof"
                        )
                    }
                }
            }

            val context = LocalContext.current
            val receiptModel: Any? = remember(order.receiptImagePath) {
                val path = order.receiptImagePath
                if (RelaySyncRepository.isRemoteUrl(path)) path
                else StorageHelper.safeExistingFile(path)
            }
            val receiptLabel = remember(order.receiptImagePath) {
                val raw = order.receiptImagePath.orEmpty()
                if (RelaySyncRepository.isRemoteUrl(raw)) {
                    raw.substringAfterLast('/').ifBlank { "Uploaded proof" }
                } else {
                    StorageHelper.safeExistingFile(raw)?.name ?: "Uploaded proof"
                }
            }
            val receiptCacheKey = order.receiptImagePath.orEmpty()
            var showReceiptDialog by rememberSaveable(order.id) { mutableStateOf(false) }
            if (receiptModel != null) {
                OutlinedCard(
                    onClick = { showReceiptDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("admin_order_receipt_preview_${order.id}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        AsyncImage(
                            model = remember(receiptCacheKey) {
                                ImageRequest.Builder(context)
                                    .data(receiptModel)
                                    .size(300)
                                    .crossfade(true)
                                    .build()
                            },
                            contentDescription = "Uploaded GCash receipt",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "GCash receipt screenshot attached",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = receiptLabel,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Tap to inspect full receipt",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (showReceiptDialog && receiptModel != null) {
                AlertDialog(
                    onDismissRequest = { showReceiptDialog = false },
                    title = {
                        Text(
                            text = "GCash Receipt • Order #${order.id}",
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AsyncImage(
                                model = remember(receiptCacheKey) {
                                    ImageRequest.Builder(context)
                                        .data(receiptModel)
                                        .size(600)
                                        .crossfade(true)
                                        .build()
                                },
                                contentDescription = "Full GCash receipt screenshot",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(340.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                            Text(
                                text = receiptLabel,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = { showReceiptDialog = false },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Close")
                        }
                    }
                )
            }

            if (isPendingOrProcessing) {
                if (isProcessing && order.quantity > 0) {
                    Text(
                        text = if (generatedCount > 0) {
                            "Generating in chunks… ($generatedCount/${order.quantity} saved)"
                        } else {
                            "Generating vouchers in chunks… Please wait."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PendingOrangeContent,
                        fontWeight = FontWeight.Medium
                    )
                } else if (isPending && generatedCount > 0 && remainingCount > 0) {
                    Text(
                        text = "Generated $generatedCount/${order.quantity} — Retry will generate only the remaining $remainingCount.",
                        style = MaterialTheme.typography.bodySmall,
                        color = PendingOrangeContent,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = onRejectClick,
                        enabled = !isBusy && !isProcessing,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("reject_order_button_${order.id}")
                    ) {
                        Text("Reject")
                    }
                    Button(
                        onClick = onApproveClick,
                        enabled = !isBusy && !isProcessing,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1.7f)
                            .height(50.dp)
                            .testTag("approve_order_button_${order.id}")
                    ) {
                        if (isProcessing) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Processing...",
                                style = MaterialTheme.typography.labelLarge
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.ConfirmationNumber,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (generatedCount > 0 && remainingCount > 0) {
                                    "Retry Remaining ($remainingCount)"
                                } else {
                                    "Approve & Push"
                                },
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            } else if (isRejected) {
                Text(
                    text = order.rejectionReason?.takeIf { it.isNotBlank() } ?: "Rejected by Admin",
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorRedDark,
                    fontWeight = FontWeight.Medium
                )
            } else {
                val commentInfo = order.mikrotikComment.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""
                Text(
                    text = "Created ${order.codesList().size} MikroTik vouchers$commentInfo (${order.safeRedeemedCount} used)",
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddBarangayDialog(
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        remoteHostPort: String,
        apiMode: String,
        apiUsername: String,
        apiPassword: String,
        hotspotServer: String,
        hotspotHeaderName: String,
        voucherCodeLength: Int,
        initialPromos: List<PromoDraft>
    ) -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var hostPort by rememberSaveable { mutableStateOf("") }
    var apiMode by rememberSaveable { mutableStateOf(BarangayEntity.API_MODE_ROUTEROS_8728) }
    var apiUsername by rememberSaveable { mutableStateOf(BarangayEntity.DEFAULT_USERNAME) }
    var apiPassword by rememberSaveable { mutableStateOf("") }
    var passVisible by rememberSaveable { mutableStateOf(false) }
    var hotspotServer by rememberSaveable { mutableStateOf(BarangayEntity.DEFAULT_HOTSPOT_SERVER) }
    var headerName by rememberSaveable { mutableStateOf(BarangayEntity.DEFAULT_HEADER_NAME) }
    var codeLength by rememberSaveable { mutableIntStateOf(BarangayEntity.DEFAULT_CODE_LENGTH) }

    val draftPromos = remember {
        mutableStateListOf<PromoDraft>().apply {
            addAll(VoucherRepository.defaultPromoDrafts())
        }
    }
    var editingDraftIndex by remember { mutableStateOf<Int?>(null) }
    var showDraftEditor by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = "Add Barangay Router",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Barangay Name") },
                    placeholder = { Text("e.g., Brgy. Mapesay") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_barangay_name_input")
                )

                OutlinedTextField(
                    value = hostPort,
                    onValueChange = { hostPort = it },
                    label = { Text("Remote Host / IP & Port") },
                    placeholder = { Text("e.g., tunnel2.mozitechsvc.com:53760") },
                    leadingIcon = { Icon(Icons.Rounded.Router, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_barangay_host_input")
                )

                Text(
                    text = "API Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = apiMode == BarangayEntity.API_MODE_ROUTEROS_8728,
                        onClick = { apiMode = BarangayEntity.API_MODE_ROUTEROS_8728 },
                        label = { Text("RouterOS API (8728)") }
                    )
                    FilterChip(
                        selected = apiMode == BarangayEntity.API_MODE_REST,
                        onClick = { apiMode = BarangayEntity.API_MODE_REST },
                        label = { Text("REST API (HTTP)") }
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = apiUsername,
                        onValueChange = { apiUsername = it },
                        label = { Text("API Username") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = hotspotServer,
                        onValueChange = { hotspotServer = it },
                        label = { Text("Server") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f)
                    )
                }

                PasswordField(
                    value = apiPassword,
                    onValueChange = { apiPassword = it },
                    label = "API Password",
                    passwordVisible = passVisible,
                    onTogglePasswordVisibility = { passVisible = !passVisible },
                    imeAction = ImeAction.Next,
                    testTag = "add_barangay_password_input",
                    toggleTestTag = "add_barangay_password_toggle"
                )

                OutlinedTextField(
                    value = headerName,
                    onValueChange = { headerName = it },
                    label = { Text("Hotspot / Vendo Header Name") },
                    placeholder = { Text("e.g., R_WIFI") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Voucher Code Length",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = { if (codeLength > 4) codeLength-- },
                            enabled = codeLength > 4,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease length")
                        }
                        Text(
                            text = "$codeLength",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                        FilledTonalIconButton(
                            onClick = { if (codeLength < 12) codeLength++ },
                            enabled = codeLength < 12,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase length")
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalOffer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Ticket Prices & Profiles",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            editingDraftIndex = null
                            showDraftEditor = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_barangay_add_promo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }

                if (draftPromos.isEmpty()) {
                    Text(
                        text = "No promos configured yet. Tap Add or leave empty to add promos later on the Barangay page.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        draftPromos.forEachIndexed { index, draft ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("add_barangay_promo_item_$index")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = VoucherRepository.formatPromoLabel(draft.price, draft.title),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = draft.mikrotikProfile,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingDraftIndex = index
                                                showDraftEditor = true
                                            },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit ${draft.title}",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { draftPromos.removeAt(index) },
                                            modifier = Modifier.minimumInteractiveComponentSize()
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Remove ${draft.title}",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name,
                        hostPort,
                        apiMode,
                        apiUsername,
                        apiPassword,
                        hotspotServer,
                        headerName,
                        codeLength,
                        draftPromos.toList()
                    )
                },
                enabled = !isBusy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_new_barangay_button")
            ) {
                Text("Add Barangay")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    )

    if (showDraftEditor) {
        val editing = editingDraftIndex?.let { draftPromos.getOrNull(it) }
        PromoEditorDialog(
            initialTitle = editing?.title ?: "",
            initialPrice = editing?.price,
            initialProfile = editing?.mikrotikProfile ?: "",
            initialActive = editing?.isActive ?: true,
            isEditing = editing != null,
            isBusy = isBusy,
            onDismiss = { showDraftEditor = false },
            onSave = { title, priceInput, profile, isActive ->
                val price = priceInput.trim().toDoubleOrNull() ?: 0.0
                val updatedDraft = PromoDraft(
                    title = title,
                    price = price,
                    mikrotikProfile = profile,
                    isActive = isActive
                )
                val targetIndex = editingDraftIndex
                if (targetIndex != null && targetIndex in draftPromos.indices) {
                    draftPromos[targetIndex] = updatedDraft
                } else {
                    draftPromos.add(updatedDraft)
                }
                showDraftEditor = false
            }
        )
    }
}

@Composable
private fun RejectOrderDialog(
    order: VoucherOrderEntity,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirmReject: (String?) -> Unit
) {
    var reason by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text("Reject Request #${order.id}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Reject ${order.resellerName}'s request for ${order.quantity} × ${order.promoTitle}?",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Reason (Optional)") },
                    placeholder = { Text("e.g., GCash reference not received") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reject_reason_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmReject(reason) },
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_reject_order_button")
            ) {
                Text("Reject Request")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isBusy,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    )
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
