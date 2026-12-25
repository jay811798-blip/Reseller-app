package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherCodeEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.CartItemRequest
import com.example.data.repository.MonthYearKey
import com.example.data.repository.MonthlySummaryStats
import com.example.data.repository.RelaySyncRepository
import com.example.data.repository.VoucherRepository
import com.example.ui.components.BannerType
import com.example.ui.components.BluetoothThermalPrinterDialog
import com.example.ui.components.PrintableSheetExportDialog
import com.example.ui.components.ResellerMonthlySummarySection
import com.example.ui.components.StatusBanner
import com.example.ui.components.VoucherCodeEmptyStateCard
import com.example.ui.components.VoucherCodeLifecycleCard
import com.example.ui.components.VoucherLifecycleSyncHeader
import com.example.ui.components.VoucherStubCard
import com.example.ui.theme.ApprovedGreenContainer
import com.example.ui.theme.ApprovedGreenContent
import com.example.ui.theme.ErrorContainerDark
import com.example.ui.theme.ErrorRedDark
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.viewmodel.OrderDraftState
import com.example.ui.theme.PendingOrangeContainer
import com.example.ui.theme.PendingOrangeContent
import com.example.util.BluetoothPrinterDevice
import com.example.util.CommissionHelper
import com.example.util.StorageHelper
import com.example.util.ThermalPaperWidth
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ResellerTab(val label: String) {
    ORDER_TICKETS("Order Tickets"),
    MY_TICKETS("My Tickets"),
    ACCOUNT("Account")
}

private enum class ResellerTicketsSubTab {
    ORDERS,
    UNSOLD,
    SOLD_USED,
    MONTHLY_SUMMARY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResellerDashboardScreen(
    reseller: ResellerEntity?,
    adminSettings: AdminSettingsEntity,
    activePromos: List<TicketPromoEntity>,
    orders: List<VoucherOrderEntity>,
    voucherCodes: List<VoucherCodeEntity> = emptyList(),
    isSyncingTicketUsage: Boolean = false,
    onSyncTicketUsage: () -> Unit = {},
    isLoadingMonthlyReport: Boolean = false,
    monthlyReportSummary: MonthlySummaryStats? = null,
    monthlyReportMonthKey: String? = null,
    monthlyReportPurgedCount: Int = 0,
    monthlyReportError: String? = null,
    onLoadMonthlyReport: (MonthYearKey) -> Unit = {},
    pendingReceiptImagePath: String?,
    selectedPrinterName: String?,
    selectedPrinterAddress: String?,
    thermalPaperWidth: ThermalPaperWidth,
    isPrintingThermal: Boolean,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    accountError: String?,
    accountSuccess: String?,
    onAttachReceiptImage: (android.net.Uri) -> Unit,
    onClearReceiptImage: () -> Unit,
    onSubmitBatchOrder: (
        items: List<CartItemRequest>,
        onSuccess: () -> Unit
    ) -> Unit,
    onExportPrintableSheet: (VoucherOrderEntity, StorageHelper.SheetExportFormat) -> Unit,
    onSelectThermalPrinter: (BluetoothPrinterDevice) -> Unit,
    onSelectPaperWidth: (ThermalPaperWidth) -> Unit,
    onTestPrintThermal: (hotspotHeader: String, onResult: (String, Boolean) -> Unit) -> Unit,
    onPrintOrderBluetooth: (VoucherOrderEntity, onResult: (String, Boolean) -> Unit) -> Unit,
    onUpdateResellerInfo: (
        resellerId: Long,
        fullName: String,
        mobileNumber: String,
        onDone: () -> Unit
    ) -> Unit,
    onUpdateResellerPassword: (
        resellerId: Long,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String,
        onDone: () -> Unit
    ) -> Unit,
    onClearAccountMessages: () -> Unit,
    onNotifyInfo: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onLogoutClick: () -> Unit,
    isSyncing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    isLoadingProfiles: Boolean = false,
    profilesLoadError: String? = null,
    onRetryLoadProfiles: () -> Unit = {},
    onOrderTabReentered: () -> Unit = {},
    orderDraft: OrderDraftState = OrderDraftState(),
    onUpdateDraftQuantity: (promoId: Long, quantity: Int) -> Unit = { _, _ -> },
    onSetDraftShowGcash: (Boolean) -> Unit = {},
    onUpdateDraftScrollPosition: (Int) -> Unit = {},
    onClearOrderDraft: () -> Unit = {},
    onPruneStaleDraftQuantities: (Set<Long>) -> Unit = {},
    onBeforeOpenReceiptPicker: (scrollPosition: Int) -> Unit = {},
    onFilePickerReturned: () -> Unit = {},
    onConsumePendingScrollRestore: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableStateOf(ResellerTab.ORDER_TICKETS) }
    val pendingOrdersCount = remember(orders) {
        orders.count { it.isPendingOrProcessing() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = selectedTab.label,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = onRefreshClick,
                        enabled = !isSyncing && !isLoadingProfiles,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reseller_refresh_button")
                    ) {
                        if (isSyncing || isLoadingProfiles) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Sync from server"
                            )
                        }
                    }
                    IconButton(
                        onClick = onLogoutClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reseller_logout_button")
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
                    selected = selectedTab == ResellerTab.ORDER_TICKETS,
                    onClick = {
                        val wasOtherTab = selectedTab != ResellerTab.ORDER_TICKETS
                        selectedTab = ResellerTab.ORDER_TICKETS
                        onClearFeedback()
                        if (wasOtherTab) {
                            onOrderTabReentered()
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.ConfirmationNumber,
                            contentDescription = null
                        )
                    },
                    label = { Text(ResellerTab.ORDER_TICKETS.label) },
                    modifier = Modifier.testTag("reseller_tab_order_tickets")
                )
                NavigationBarItem(
                    selected = selectedTab == ResellerTab.MY_TICKETS,
                    onClick = {
                        selectedTab = ResellerTab.MY_TICKETS
                        onClearFeedback()
                    },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (orders.isNotEmpty()) {
                                    Badge {
                                        Text(
                                            text = if (pendingOrdersCount > 0) {
                                                "$pendingOrdersCount"
                                            } else {
                                                "${orders.size}"
                                            }
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReceiptLong,
                                contentDescription = null
                            )
                        }
                    },
                    label = { Text(ResellerTab.MY_TICKETS.label) },
                    modifier = Modifier.testTag("reseller_tab_my_tickets")
                )
                NavigationBarItem(
                    selected = selectedTab == ResellerTab.ACCOUNT,
                    onClick = {
                        selectedTab = ResellerTab.ACCOUNT
                        onClearFeedback()
                        onClearAccountMessages()
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null
                        )
                    },
                    label = { Text(ResellerTab.ACCOUNT.label) },
                    modifier = Modifier.testTag("reseller_tab_account")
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
                ResellerTab.ORDER_TICKETS -> {
                    OrderTicketsTab(
                        reseller = reseller,
                        adminSettings = adminSettings,
                        activePromos = activePromos,
                        pendingReceiptImagePath = pendingReceiptImagePath,
                        isBusy = isBusy,
                        feedbackMessage = feedbackMessage,
                        feedbackIsError = feedbackIsError,
                        onAttachReceiptImage = onAttachReceiptImage,
                        onClearReceiptImage = onClearReceiptImage,
                        onSubmitBatchOrder = { items, clearCart ->
                            onSubmitBatchOrder(items) {
                                clearCart()
                                selectedTab = ResellerTab.MY_TICKETS
                            }
                        },
                        onCopyNumber = { number ->
                            onNotifyInfo("Copied GCash number $number.")
                        },
                        onClearFeedback = onClearFeedback,
                        isLoadingProfiles = isLoadingProfiles,
                        profilesLoadError = profilesLoadError,
                        onRetryLoadProfiles = onRetryLoadProfiles,
                        orderDraft = orderDraft,
                        onUpdateDraftQuantity = onUpdateDraftQuantity,
                        onSetDraftShowGcash = onSetDraftShowGcash,
                        onUpdateDraftScrollPosition = onUpdateDraftScrollPosition,
                        onClearOrderDraft = onClearOrderDraft,
                        onPruneStaleDraftQuantities = onPruneStaleDraftQuantities,
                        onBeforeOpenReceiptPicker = onBeforeOpenReceiptPicker,
                        onFilePickerReturned = onFilePickerReturned,
                        onConsumePendingScrollRestore = onConsumePendingScrollRestore
                    )
                }
                ResellerTab.MY_TICKETS -> {
                    MyTicketsTab(
                        orders = orders,
                        voucherCodes = voucherCodes,
                        isSyncingTicketUsage = isSyncingTicketUsage,
                        onSyncTicketUsage = onSyncTicketUsage,
                        isLoadingMonthlyReport = isLoadingMonthlyReport,
                        monthlyReportSummary = monthlyReportSummary,
                        monthlyReportMonthKey = monthlyReportMonthKey,
                        monthlyReportPurgedCount = monthlyReportPurgedCount,
                        monthlyReportError = monthlyReportError,
                        onLoadMonthlyReport = onLoadMonthlyReport,
                        selectedPrinterName = selectedPrinterName,
                        selectedPrinterAddress = selectedPrinterAddress,
                        thermalPaperWidth = thermalPaperWidth,
                        isPrintingThermal = isPrintingThermal,
                        isBusy = isBusy,
                        feedbackMessage = feedbackMessage,
                        feedbackIsError = feedbackIsError,
                        onExportPrintableSheet = onExportPrintableSheet,
                        onSelectThermalPrinter = onSelectThermalPrinter,
                        onSelectPaperWidth = onSelectPaperWidth,
                        onTestPrintThermal = onTestPrintThermal,
                        onPrintOrderBluetooth = onPrintOrderBluetooth,
                        onCopyAllCodes = { orderId ->
                            onNotifyInfo("Copied all voucher codes for Order #$orderId.")
                        },
                        onGoToOrderTickets = {
                            selectedTab = ResellerTab.ORDER_TICKETS
                            onClearFeedback()
                            onOrderTabReentered()
                        }
                    )
                }
                ResellerTab.ACCOUNT -> {
                    ResellerAccountTab(
                        reseller = reseller,
                        isBusy = isBusy,
                        accountError = accountError,
                        accountSuccess = accountSuccess,
                        onUpdateResellerInfo = onUpdateResellerInfo,
                        onUpdateResellerPassword = onUpdateResellerPassword,
                        onClearAccountMessages = onClearAccountMessages,
                        onLogoutClick = onLogoutClick
                    )
                }
            }
        }
    }
}

@Composable
private fun OrderTicketsTab(
    reseller: ResellerEntity?,
    adminSettings: AdminSettingsEntity,
    activePromos: List<TicketPromoEntity>,
    pendingReceiptImagePath: String?,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onAttachReceiptImage: (android.net.Uri) -> Unit,
    onClearReceiptImage: () -> Unit,
    onSubmitBatchOrder: (items: List<CartItemRequest>, onSubmitted: () -> Unit) -> Unit,
    onCopyNumber: (String) -> Unit,
    onClearFeedback: () -> Unit,
    isLoadingProfiles: Boolean = false,
    profilesLoadError: String? = null,
    onRetryLoadProfiles: () -> Unit = {},
    orderDraft: OrderDraftState = OrderDraftState(),
    onUpdateDraftQuantity: (promoId: Long, quantity: Int) -> Unit = { _, _ -> },
    onSetDraftShowGcash: (Boolean) -> Unit = {},
    onUpdateDraftScrollPosition: (Int) -> Unit = {},
    onClearOrderDraft: () -> Unit = {},
    onPruneStaleDraftQuantities: (Set<Long>) -> Unit = {},
    onBeforeOpenReceiptPicker: (scrollPosition: Int) -> Unit = {},
    onFilePickerReturned: () -> Unit = {},
    onConsumePendingScrollRestore: () -> Unit = {}
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scrollState = rememberScrollState(initial = orderDraft.scrollPosition)
    val receiptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachReceiptImage(uri)
        }
        onFilePickerReturned()
    }

    val quantitiesByPromoId = orderDraft.quantitiesByPromoId
    val showGcashSection = orderDraft.showGcashSection
    val canOrder = !isLoadingProfiles && profilesLoadError == null && activePromos.isNotEmpty() && !isBusy

    // Only prune stale promo IDs once real server profiles are loaded. Never wipe draft state during loading or transient empty states.
    LaunchedEffect(activePromos, isLoadingProfiles, profilesLoadError) {
        if (!isLoadingProfiles && profilesLoadError == null && activePromos.isNotEmpty()) {
            val validIds = activePromos.map { it.id }.toSet()
            onPruneStaleDraftQuantities(validIds)
        }
    }

    // Track scroll position so returning from tabs, file picker, or recreation keeps the user where they were.
    LaunchedEffect(scrollState) {
        snapshotFlow { scrollState.value }
            .distinctUntilChanged()
            .drop(1)
            .collect { position ->
                onUpdateDraftScrollPosition(position)
            }
    }

    // Restore scroll position once profiles (and GCash card, if open) have laid out.
    val pendingScrollRestore = orderDraft.pendingScrollRestore
    LaunchedEffect(pendingScrollRestore, activePromos.size, showGcashSection, isLoadingProfiles) {
        val target = pendingScrollRestore ?: return@LaunchedEffect
        if (isLoadingProfiles) return@LaunchedEffect
        if (target <= 0) {
            onConsumePendingScrollRestore()
            return@LaunchedEffect
        }
        // Wait for layout / AnimatedVisibility expansion so maxValue reflects the full form including the GCash section.
        repeat(30) {
            withFrameNanos { }
            if (scrollState.maxValue >= target) {
                scrollState.scrollTo(target)
                onConsumePendingScrollRestore()
                return@LaunchedEffect
            }
        }
        if (scrollState.maxValue > 0) {
            scrollState.scrollTo(target.coerceIn(0, scrollState.maxValue))
        }
        onConsumePendingScrollRestore()
    }

    val selectedLines = if (isLoadingProfiles || profilesLoadError != null) {
        emptyList()
    } else {
        activePromos.mapNotNull { promo ->
            val qty = quantitiesByPromoId[promo.id] ?: 0
            if (qty > 0) promo to qty else null
        }
    }
    val maxTotal = VoucherRepository.MAX_TOTAL_TICKETS
    val totalQuantity = selectedLines.sumOf { it.second }
    val remaining = (maxTotal - totalQuantity).coerceAtLeast(0)
    val commissionPercent = reseller?.commissionRate ?: 0.0
    val pricing = VoucherRepository.calculateBatchPricing(
        items = selectedLines.map { (promo, qty) -> promo.price to qty },
        commissionPercent = commissionPercent
    )

    fun updatePromoQty(promoId: Long, nextQty: Int) {
        if (!canOrder) return
        val currentQty = quantitiesByPromoId[promoId] ?: 0
        val clamped = nextQty.coerceIn(0, currentQty + remaining)
        onUpdateDraftQuantity(promoId, clamped)
        onClearFeedback()
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        // Reseller Header Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reseller_welcome_card")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Storefront,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = reseller?.fullName ?: "Reseller",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.testTag("reseller_dashboard_name")
                        )
                        Text(
                            text = reseller?.mobileNumber ?: "—",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.85f),
                            modifier = Modifier.testTag("reseller_dashboard_mobile")
                        )
                        val origin = reseller?.originBarangay?.takeIf { it.isNotBlank() }
                        if (origin != null) {
                            Text(
                                text = "Origin: $origin",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.9f),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("reseller_commission_badge")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Percent,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${formatPercent(commissionPercent)}% Off",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = JetBrainsMonoFontFamily
                        )
                    }
                }
            }
        }

        StatusBanner(
            message = feedbackMessage,
            type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
            testTag = "reseller_order_feedback_banner"
        )

        // Multi-Item Quantity Stepper Cart
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(18.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "1. Select Ticket Promos & Quantities",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        val assignedBarangay = reseller?.originBarangay?.takeIf { it.isNotBlank() }
                        if (assignedBarangay != null) {
                            Text(
                                text = "Rates & profiles for $assignedBarangay",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (totalQuantity > 0) {
                        FilledTonalButton(
                            onClick = {
                                onClearOrderDraft()
                                onClearFeedback()
                            },
                            enabled = !isBusy,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("clear_cart_button")
                        ) {
                            Text("Clear")
                        }
                    }
                }

                // Compact 200-ticket global cap note & live counter
                Surface(
                    color = if (remaining == 0) {
                        PendingOrangeContainer.copy(alpha = 0.7f)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("order_max_limit_banner")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = if (remaining == 0) {
                                    PendingOrangeContent
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = "Note: Hanggang 200 pcs maximum lang bawat request (lahat ng profiles pinagsama) para mabilis ang pag-generate at printing. Mag-submit ng bagong request para sa sobra.",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (remaining == 0) {
                                    PendingOrangeContent
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                }
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                color = if (remaining == 0) {
                                    PendingOrangeContent
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                contentColor = Color.White,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("order_total_counter_badge")
                            ) {
                                Text(
                                    text = "Total: $totalQuantity / $maxTotal pcs",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            if (remaining == 0) {
                                Text(
                                    text = "Max reached",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PendingOrangeContent,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.testTag("order_max_reached_warning")
                                )
                            } else {
                                Text(
                                    text = "$remaining left",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        if (remaining == 0) {
                            Text(
                                text = "Naabot na ang 200 pcs max. Magbawas muna ng quantity para magdagdag sa ibang profile.",
                                style = MaterialTheme.typography.labelSmall,
                                color = PendingOrangeContent,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (isLoadingProfiles) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profiles_loading_state")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(18.dp)
                        ) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Loading latest ticket prices...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (profilesLoadError != null) {
                    Surface(
                        color = ErrorContainerDark.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profiles_error_state")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = profilesLoadError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ErrorRedDark
                            )
                            OutlinedButton(
                                onClick = onRetryLoadProfiles,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("profiles_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                } else if (activePromos.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profiles_empty_state")
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = "No ticket profiles saved on the server for your barangay yet. Ask Admin to add ticket promos.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onRetryLoadProfiles,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("profiles_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry")
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        activePromos.forEach { promo ->
                            val qty = quantitiesByPromoId[promo.id] ?: 0
                            val hasQty = qty > 0
                            val priceText = if (promo.price % 1.0 == 0.0) {
                                "₱${promo.price.toInt()}"
                            } else {
                                "₱${"%.2f".format(Locale.US, promo.price)}"
                            }
                            val lineTotal = VoucherRepository.roundCurrency(promo.price * qty)

                            OutlinedCard(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (hasQty) 2.dp else 1.dp,
                                    color = if (hasQty) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    }
                                ),
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = if (hasQty) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("promo_option_${promo.id}")
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = "$priceText • ${promo.title}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Profile: ${promo.mikrotikProfile}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (hasQty) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text(
                                                    text = formatPeso(lineTotal),
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }

                                    @OptIn(ExperimentalLayoutApi::class)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        // Stepper controls: - [qty] +
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            FilledTonalIconButton(
                                                onClick = { updatePromoQty(promo.id, qty - 1) },
                                                enabled = qty > 0 && !isBusy,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("promo_qty_dec_${promo.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Remove,
                                                    contentDescription = "Decrease ${promo.title} quantity"
                                                )
                                            }

                                            Text(
                                                text = "$qty",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier
                                                    .widthIn(min = 32.dp)
                                                    .testTag("promo_qty_value_${promo.id}")
                                            )

                                            FilledTonalIconButton(
                                                onClick = { updatePromoQty(promo.id, qty + 1) },
                                                enabled = remaining >= 1 && !isBusy,
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("promo_qty_inc_${promo.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = "Increase ${promo.title} quantity"
                                                )
                                            }
                                        }

                                        // Quick-add buttons: +5, +10 (clamped to remaining allowance, compact padding to prevent overflow)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            val addFive = minOf(5, remaining)
                                            OutlinedButton(
                                                onClick = { updatePromoQty(promo.id, qty + addFive) },
                                                enabled = remaining > 0 && !isBusy,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("promo_qty_add5_${promo.id}")
                                            ) {
                                                Text(
                                                    text = "+5",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }

                                            val addTen = minOf(10, remaining)
                                            OutlinedButton(
                                                onClick = { updatePromoQty(promo.id, qty + addTen) },
                                                enabled = remaining > 0 && !isBusy,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("promo_qty_add10_${promo.id}")
                                            ) {
                                                Text(
                                                    text = "+10",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Combined Order Summary Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("order_computation_card")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(18.dp)
            ) {
                Text(
                    text = "2. Combined Order Summary",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                if (selectedLines.isEmpty()) {
                    Text(
                        text = "Use the + / +5 / +10 buttons above to add one or more ticket promos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        selectedLines.forEach { (promo, qty) ->
                            val priceText = if (promo.price % 1.0 == 0.0) {
                                "₱${promo.price.toInt()}"
                            } else {
                                "₱${"%.2f".format(Locale.US, promo.price)}"
                            }
                            val lineTotal = VoucherRepository.roundCurrency(promo.price * qty)
                            SummaryRow(
                                label = "${qty}x $priceText (${promo.title})",
                                value = formatPeso(lineTotal),
                                testTag = "summary_line_${promo.id}"
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                }

                SummaryRow(
                    label = "Total Tickets",
                    value = "$totalQuantity pcs",
                    testTag = "summary_total_tickets"
                )

                SummaryRow(
                    label = "Gross Total",
                    value = formatPeso(pricing.totalPrice),
                    testTag = "summary_total_price"
                )

                SummaryRow(
                    label = "Less Reseller Discount (${formatPercent(commissionPercent)}%)",
                    value = "-${formatPeso(pricing.discountAmount)}",
                    valueColor = MaterialTheme.colorScheme.secondary,
                    testTag = "summary_discount"
                )

                if (totalQuantity > maxTotal) {
                    Surface(
                        color = ErrorContainerDark.copy(alpha = 0.6f),
                        contentColor = ErrorRedDark,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Maximum $maxTotal tickets per combined order. Reduce quantities to continue.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Combined Net Amount (GCash)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatPeso(pricing.netAmountToPay),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("summary_net_amount")
                    )
                }
            }
        }

        // Confirmation & GCash QR Section
        Button(
            onClick = {
                onSetDraftShowGcash(true)
                onClearFeedback()
            },
            enabled = canOrder && totalQuantity in 1..maxTotal,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("confirm_order_show_gcash_button")
        ) {
            if (isLoadingProfiles) {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Loading latest ticket prices...",
                    style = MaterialTheme.typography.labelLarge
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (totalQuantity > 0) {
                        "Confirm Order ($totalQuantity pcs) & Show GCash QR"
                    } else {
                        "Confirm Order & Show GCash QR"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        AnimatedVisibility(visible = showGcashSection && canOrder && totalQuantity in 1..maxTotal) {
            ElevatedCard(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("gcash_payment_card")
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(20.dp)
                ) {
                    Text(
                        text = "GCash Payment Details",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    // Exact Net Amount Reminder
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = "Exact Net Amount to Pay",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = formatPeso(pricing.netAmountToPay),
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Admin's GCash QR Code Image
                    val qrModel: Any? = remember(adminSettings.gcashQrImagePath) {
                        RelaySyncRepository.toImageModel(adminSettings.gcashQrImagePath)
                    }
                    val qrCacheKey = adminSettings.gcashQrImagePath.orEmpty()
                    if (qrModel != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(12.dp)
                        ) {
                            AsyncImage(
                                model = remember(qrCacheKey) {
                                    ImageRequest.Builder(context)
                                        .data(qrModel)
                                        .size(600)
                                        .crossfade(true)
                                        .build()
                                },
                                contentDescription = "Admin GCash QR Code",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(220.dp)
                                    .testTag("gcash_qr_image")
                            )
                        }
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.QrCode2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "Admin has not uploaded a GCash QR image yet. Send payment to the GCash number below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // Admin GCash Name & Number + Copy Number
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = adminSettings.gcashAccountName.ifBlank { "Admin GCash Not Set" },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = adminSettings.gcashNumber.ifBlank { "Ask Admin for GCash number" },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                            if (adminSettings.gcashNumber.isNotBlank()) {
                                FilledTonalButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(adminSettings.gcashNumber))
                                        onCopyNumber(adminSettings.gcashNumber)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("copy_admin_gcash_number_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Copy Number")
                                }
                            }
                        }
                    }

                    // Required GCash Receipt Screenshot Upload
                    val receiptFile = remember(pendingReceiptImagePath) {
                        StorageHelper.safeExistingFile(pendingReceiptImagePath)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Attach GCash Receipt *",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )

                        OutlinedButton(
                            onClick = {
                                onBeforeOpenReceiptPicker(scrollState.value)
                                receiptPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isBusy,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("upload_receipt_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (receiptFile == null) {
                                    "Attach GCash Receipt *"
                                } else {
                                    "Change Attached Receipt"
                                }
                            )
                        }

                        if (receiptFile == null) {
                            Surface(
                                color = PendingOrangeContainer.copy(alpha = 0.55f),
                                contentColor = PendingOrangeContent,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("receipt_required_hint")
                            ) {
                                Text(
                                    text = "Required: Attach your GCash receipt screenshot before submitting.",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        } else {
                            OutlinedCard(
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = ApprovedGreenContent.copy(alpha = 0.45f)
                                ),
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = ApprovedGreenContainer.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("attached_receipt_preview")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                ) {
                                    AsyncImage(
                                        model = remember(receiptFile.absolutePath) {
                                            ImageRequest.Builder(context)
                                                .data(receiptFile)
                                                .size(300)
                                                .crossfade(true)
                                                .build()
                                        },
                                        contentDescription = "Attached GCash receipt",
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
                                            text = "Receipt Screenshot Attached",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ApprovedGreenContent,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = receiptFile.name,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("attached_receipt_filename")
                                        )
                                    }
                                    IconButton(
                                        onClick = onClearReceiptImage,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("clear_receipt_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Remove receipt"
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Submit Payment Confirmation Button
                    Button(
                        onClick = {
                            val cartItems = selectedLines.map { (promo, qty) ->
                                CartItemRequest(promoId = promo.id, quantity = qty)
                            }
                            onSubmitBatchOrder(cartItems) {
                                onClearOrderDraft()
                            }
                        },
                        enabled = canOrder && totalQuantity in 1..maxTotal && receiptFile != null,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("submit_payment_confirmation_button")
                    ) {
                        if (isBusy || isLoadingProfiles) {
                            CircularProgressIndicator(
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        } else {
                            Text(
                                text = "Submit Payment Confirmation",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MyTicketsTab(
    orders: List<VoucherOrderEntity>,
    voucherCodes: List<VoucherCodeEntity> = emptyList(),
    isSyncingTicketUsage: Boolean = false,
    onSyncTicketUsage: () -> Unit = {},
    isLoadingMonthlyReport: Boolean = false,
    monthlyReportSummary: MonthlySummaryStats? = null,
    monthlyReportMonthKey: String? = null,
    monthlyReportPurgedCount: Int = 0,
    monthlyReportError: String? = null,
    onLoadMonthlyReport: (MonthYearKey) -> Unit = {},
    selectedPrinterName: String?,
    selectedPrinterAddress: String?,
    thermalPaperWidth: ThermalPaperWidth,
    isPrintingThermal: Boolean,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onExportPrintableSheet: (VoucherOrderEntity, StorageHelper.SheetExportFormat) -> Unit,
    onSelectThermalPrinter: (BluetoothPrinterDevice) -> Unit,
    onSelectPaperWidth: (ThermalPaperWidth) -> Unit,
    onTestPrintThermal: (hotspotHeader: String, onResult: (String, Boolean) -> Unit) -> Unit,
    onPrintOrderBluetooth: (VoucherOrderEntity, onResult: (String, Boolean) -> Unit) -> Unit,
    onCopyAllCodes: (Long) -> Unit,
    onGoToOrderTickets: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • hh:mm a", Locale.getDefault()) }
    var sheetExportOrder by remember { mutableStateOf<VoucherOrderEntity?>(null) }
    var thermalPrintOrder by remember { mutableStateOf<VoucherOrderEntity?>(null) }
    var activeSubTab by rememberSaveable { mutableStateOf(ResellerTicketsSubTab.ORDERS) }
    var codeSearchQuery by rememberSaveable { mutableStateOf("") }
    val currentMonth = remember { MonthYearKey.current() }
    var reportYear by rememberSaveable { mutableIntStateOf(currentMonth.year) }
    var reportMonth by rememberSaveable { mutableIntStateOf(currentMonth.monthZeroBased) }
    val activeReportMonth = remember(reportYear, reportMonth) {
        MonthYearKey(reportYear, reportMonth)
    }

    LaunchedEffect(activeSubTab, reportYear, reportMonth) {
        if (activeSubTab == ResellerTicketsSubTab.MONTHLY_SUMMARY) {
            onLoadMonthlyReport(activeReportMonth)
        }
    }

    val unsoldCodes = remember(voucherCodes) {
        voucherCodes.filter { it.status == VoucherCodeEntity.STATUS_UNSOLD }
    }
    val soldUsedCodes = remember(voucherCodes) {
        voucherCodes.filter { it.status == VoucherCodeEntity.STATUS_SOLD_USED }
    }
    val filteredUnsold = remember(unsoldCodes, codeSearchQuery) {
        val q = codeSearchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) unsoldCodes else unsoldCodes.filter {
            it.code.lowercase(Locale.US).contains(q) ||
                it.promoTitle.lowercase(Locale.US).contains(q) ||
                it.originBarangay.lowercase(Locale.US).contains(q)
        }
    }
    val filteredSold = remember(soldUsedCodes, codeSearchQuery) {
        val q = codeSearchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) soldUsedCodes else soldUsedCodes.filter {
            it.code.lowercase(Locale.US).contains(q) ||
                it.promoTitle.lowercase(Locale.US).contains(q) ||
                it.originBarangay.lowercase(Locale.US).contains(q)
        }
    }

    sheetExportOrder?.let { targetOrder ->
        PrintableSheetExportDialog(
            order = targetOrder,
            isBusy = isBusy,
            onExportPdf = {
                sheetExportOrder = null
                onExportPrintableSheet(targetOrder, StorageHelper.SheetExportFormat.PDF)
            },
            onExportPng = {
                sheetExportOrder = null
                onExportPrintableSheet(targetOrder, StorageHelper.SheetExportFormat.PNG)
            },
            onDismiss = { sheetExportOrder = null }
        )
    }

    thermalPrintOrder?.let { targetOrder ->
        BluetoothThermalPrinterDialog(
            order = targetOrder,
            selectedPrinterAddress = selectedPrinterAddress,
            selectedPrinterName = selectedPrinterName,
            paperWidth = thermalPaperWidth,
            isPrinting = isPrintingThermal,
            onSelectPrinter = onSelectThermalPrinter,
            onSelectPaperWidth = onSelectPaperWidth,
            onTestPrint = onTestPrintThermal,
            onPrintOrder = { onResult ->
                onPrintOrderBluetooth(targetOrder, onResult)
            },
            onDismiss = { thermalPrintOrder = null }
        )
    }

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
                testTag = "my_tickets_feedback_banner"
            )
        }

        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = activeSubTab == ResellerTicketsSubTab.ORDERS,
                    onClick = { activeSubTab = ResellerTicketsSubTab.ORDERS },
                    label = { Text("Orders (${orders.size})") },
                    modifier = Modifier.testTag("reseller_subtab_orders")
                )
                FilterChip(
                    selected = activeSubTab == ResellerTicketsSubTab.UNSOLD,
                    onClick = { activeSubTab = ResellerTicketsSubTab.UNSOLD },
                    label = { Text("Unsold (Unused) (${unsoldCodes.size})") },
                    modifier = Modifier.testTag("reseller_subtab_unsold")
                )
                FilterChip(
                    selected = activeSubTab == ResellerTicketsSubTab.SOLD_USED,
                    onClick = { activeSubTab = ResellerTicketsSubTab.SOLD_USED },
                    label = { Text("Sold / Used (${soldUsedCodes.size})") },
                    modifier = Modifier.testTag("reseller_subtab_sold")
                )
                FilterChip(
                    selected = activeSubTab == ResellerTicketsSubTab.MONTHLY_SUMMARY,
                    onClick = { activeSubTab = ResellerTicketsSubTab.MONTHLY_SUMMARY },
                    label = { Text("Monthly Summary") },
                    modifier = Modifier.testTag("reseller_subtab_monthly_summary")
                )
            }
        }

        if (activeSubTab == ResellerTicketsSubTab.MONTHLY_SUMMARY) {
            item {
                ResellerMonthlySummarySection(
                    orders = orders,
                    activeMonthKey = activeReportMonth,
                    serverSummary = monthlyReportSummary,
                    serverSummaryMonthKey = monthlyReportMonthKey,
                    serverPurgedCount = monthlyReportPurgedCount,
                    isLoadingReport = isLoadingMonthlyReport,
                    reportError = monthlyReportError,
                    onPreviousMonth = {
                        val prev = activeReportMonth.previous()
                        reportYear = prev.year
                        reportMonth = prev.monthZeroBased
                    },
                    onNextMonth = {
                        val next = activeReportMonth.next()
                        reportYear = next.year
                        reportMonth = next.monthZeroBased
                    },
                    onRefreshReport = {
                        onLoadMonthlyReport(activeReportMonth)
                    }
                )
            }
            return@LazyColumn
        }

        if (activeSubTab == ResellerTicketsSubTab.UNSOLD) {
            item {
                VoucherLifecycleSyncHeader(
                    isSoldTab = false,
                    count = filteredUnsold.size,
                    searchQuery = codeSearchQuery,
                    onSearchQueryChange = { codeSearchQuery = it },
                    isSyncingUsage = isSyncingTicketUsage,
                    onSyncUsageClick = onSyncTicketUsage,
                    testTagPrefix = "reseller_unsold"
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
                items(items = filteredUnsold, key = { "reseller_unsold_${it.id}" }) { codeItem ->
                    VoucherCodeLifecycleCard(
                        item = codeItem,
                        showResellerMobile = false,
                        onCopyCode = { copied ->
                            clipboardManager.setText(AnnotatedString(copied))
                        },
                        modifier = Modifier.testTag("reseller_unsold_code_${codeItem.code}")
                    )
                }
            }
            return@LazyColumn
        }

        if (activeSubTab == ResellerTicketsSubTab.SOLD_USED) {
            item {
                VoucherLifecycleSyncHeader(
                    isSoldTab = true,
                    count = filteredSold.size,
                    searchQuery = codeSearchQuery,
                    onSearchQueryChange = { codeSearchQuery = it },
                    isSyncingUsage = isSyncingTicketUsage,
                    onSyncUsageClick = onSyncTicketUsage,
                    testTagPrefix = "reseller_sold"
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
                items(items = filteredSold, key = { "reseller_sold_${it.id}" }) { codeItem ->
                    VoucherCodeLifecycleCard(
                        item = codeItem,
                        showResellerMobile = false,
                        onCopyCode = { copied ->
                            clipboardManager.setText(AnnotatedString(copied))
                        },
                        modifier = Modifier.testTag("reseller_sold_code_${codeItem.code}")
                    )
                }
            }
            return@LazyColumn
        }

        if (orders.isEmpty()) {
            item {
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("empty_my_tickets_state")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "No ticket orders yet",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Place your first voucher order in the Order Tickets tab.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        FilledTonalButton(
                            onClick = onGoToOrderTickets,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Order Tickets")
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = orders,
                key = { index, order -> if (order.id > 0L) order.id else -(index + 1L) }
            ) { _, order ->
                val isApproved = order.status == VoucherOrderEntity.STATUS_APPROVED
                val isRejected = order.status == VoucherOrderEntity.STATUS_REJECTED
                val isProcessing = order.status == VoucherOrderEntity.STATUS_PROCESSING
                val codes = remember(order.id, order.generatedCodes) {
                    runCatching { order.codesList() }.getOrDefault(emptyList())
                }
                val badgeBg = when {
                    isApproved -> ApprovedGreenContainer
                    isRejected -> ErrorContainerDark
                    else -> PendingOrangeContainer
                }
                val badgeFg = when {
                    isApproved -> ApprovedGreenContent
                    isRejected -> ErrorRedDark
                    else -> PendingOrangeContent
                }
                val badgeIcon = when {
                    isApproved -> Icons.Rounded.CheckCircle
                    isRejected -> Icons.Rounded.Cancel
                    else -> Icons.Rounded.HourglassEmpty
                }

                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reseller_order_card_${order.id}")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        val lineItems = remember(order.id, order.batchItemsJson, order.promoTitle, order.quantity) {
                            runCatching { order.lineItems() }.getOrDefault(emptyList())
                        }
                        val isBatch = lineItems.size > 1
                        val formattedDate = remember(order.createdAt) {
                            runCatching { dateFormatter.format(Date(order.createdAt)) }.getOrDefault("Recent")
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val headerTitle = if (isBatch) {
                                "Order #${order.id} • Combined Batch (${lineItems.size} promos)"
                            } else {
                                "Order #${order.id} • ${order.promoTitle.ifBlank { "Ticket Promo" }}"
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                Text(
                                    text = headerTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = formattedDate +
                                        (order.originBarangay.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Surface(
                                color = badgeBg,
                                contentColor = badgeFg,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("order_status_badge_${order.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    if (isProcessing) {
                                        CircularProgressIndicator(
                                            color = badgeFg,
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
                                        text = order.status,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Decoupled summary: never load or decode receipt images inside My Tickets
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                if (isBatch) {
                                    lineItems.forEach { item ->
                                        val priceText = if (item.unitPrice % 1.0 == 0.0) {
                                            "₱${item.unitPrice.toInt()}"
                                        } else {
                                            "₱${"%.2f".format(Locale.US, item.unitPrice)}"
                                        }
                                        val duration = item.promoDuration.ifBlank {
                                            VoucherOrderEntity.extractDurationLabel(item.promoTitle)
                                        }
                                        SummaryRow(
                                            label = "${item.quantity}x $priceText ($duration)",
                                            value = formatPeso(item.lineTotal)
                                        )
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                } else {
                                    SummaryRow(
                                        label = "Unit Price",
                                        value = formatPeso(order.unitPrice)
                                    )
                                }
                                SummaryRow(
                                    label = "Total Tickets",
                                    value = "${order.quantity} pcs"
                                )
                                SummaryRow(
                                    label = "Net Amount Paid",
                                    value = formatPeso(order.netAmountToPay)
                                )
                                if (order.gcashRefNumber.isNotBlank()) {
                                    SummaryRow(
                                        label = "GCash Ref #",
                                        value = order.gcashRefNumber
                                    )
                                } else {
                                    SummaryRow(
                                        label = "Payment Proof",
                                        value = if (!order.receiptImagePath.isNullOrBlank()) {
                                            "Receipt Attached"
                                        } else {
                                            "Submitted"
                                        }
                                    )
                                }
                            }
                        }

                        val proofContext = LocalContext.current
                        val proofModel: Any? = remember(order.receiptImagePath) {
                            val path = order.receiptImagePath
                            if (RelaySyncRepository.isRemoteUrl(path)) path
                            else StorageHelper.safeExistingFile(path)
                        }
                        val proofKey = order.receiptImagePath.orEmpty()
                        var showOrderProofDialog by rememberSaveable(order.id) { mutableStateOf(false) }
                        if (proofModel != null) {
                            OutlinedCard(
                                onClick = { showOrderProofDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("reseller_order_receipt_preview_${order.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    AsyncImage(
                                        model = remember(proofKey) {
                                            ImageRequest.Builder(proofContext)
                                                .data(proofModel)
                                                .size(240)
                                                .crossfade(true)
                                                .build()
                                        },
                                        contentDescription = "Uploaded payment proof screenshot",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = "Payment Proof Screenshot",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Tap to view full receipt",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                        if (showOrderProofDialog && proofModel != null) {
                            AlertDialog(
                                onDismissRequest = { showOrderProofDialog = false },
                                title = {
                                    Text(
                                        text = "Payment Proof • Order #${order.id}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                },
                                text = {
                                    AsyncImage(
                                        model = remember(proofKey) {
                                            ImageRequest.Builder(proofContext)
                                                .data(proofModel)
                                                .size(600)
                                                .crossfade(true)
                                                .build()
                                        },
                                        contentDescription = "Full payment proof screenshot",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(340.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                },
                                confirmButton = {
                                    TextButton(onClick = { showOrderProofDialog = false }) {
                                        Text("Close")
                                    }
                                }
                            )
                        }

                        if (isRejected) {
                            Surface(
                                color = ErrorContainerDark.copy(alpha = 0.75f),
                                contentColor = ErrorRedDark,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = order.rejectionReason?.takeIf { it.isNotBlank() } ?: "Rejected by Admin",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        } else if (!isApproved) {
                            Surface(
                                color = PendingOrangeContainer.copy(alpha = 0.65f),
                                contentColor = PendingOrangeContent,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Waiting for Admin approval...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        } else {
                            val headerName = order.hotspotHeaderName.ifBlank {
                                AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER
                            }
                            val stubEntries = remember(
                                order.id,
                                order.batchItemsJson,
                                order.generatedCodes,
                                order.unitPrice,
                                order.promoTitle,
                                order.mikrotikProfile
                            ) {
                                runCatching { order.stubEntries() }.getOrDefault(emptyList())
                            }
                            val commentLabel = order.mikrotikComment.ifBlank { "vc-${order.id}" }
                            var showAllStubs by rememberSaveable(order.id) { mutableStateOf(false) }
                            val previewLimit = 4
                            val visibleEntries = if (showAllStubs || stubEntries.size <= previewLimit) {
                                stubEntries
                            } else {
                                stubEntries.take(previewLimit)
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Voucher Stubs (${stubEntries.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )

                                if (visibleEntries.isEmpty()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "No voucher codes are available in this batch yet.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                } else {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.testTag("voucher_stubs_preview_${order.id}")
                                    ) {
                                        visibleEntries.forEachIndexed { idx, entry ->
                                            val safePrice = when {
                                                entry.unitPrice.isFinite() && entry.unitPrice > 0.0 -> entry.unitPrice
                                                order.unitPrice.isFinite() && order.unitPrice >= 0.0 -> order.unitPrice
                                                else -> 0.0
                                            }
                                            val stubPriceLabel = "PHP ${"%.2f".format(Locale.US, safePrice)}"
                                            val stubPromoLabel = entry.promoTitle
                                                .ifBlank { order.promoTitle }
                                                .ifBlank { "Ticket Promo" }
                                            val stubDuration = VoucherOrderEntity
                                                .extractDurationLabel(stubPromoLabel)
                                                .ifBlank { stubPromoLabel }
                                            val stubProfileFooter = entry.mikrotikProfile
                                                .takeUnless { it.isBlank() || (it == "default" && order.mikrotikProfile.isBlank()) }
                                                ?: order.mikrotikProfile
                                            VoucherStubCard(
                                                hotspotHeaderName = headerName,
                                                priceLabel = stubPriceLabel,
                                                voucherCode = entry.code,
                                                mikrotikComment = stubProfileFooter.ifBlank { "" },
                                                indexNumber = idx + 1,
                                                promoDuration = stubDuration,
                                                originBarangay = order.originBarangay,
                                                modifier = Modifier.testTag("voucher_stub_${order.id}_${idx + 1}")
                                            )
                                        }
                                    }
                                }

                                if (stubEntries.size > previewLimit) {
                                    FilledTonalButton(
                                        onClick = { showAllStubs = !showAllStubs },
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Text(
                                            if (showAllStubs) {
                                                "Show Fewer Stubs"
                                            } else {
                                                "Show All ${stubEntries.size} Voucher Stubs"
                                            }
                                        )
                                    }
                                }

                                Button(
                                    onClick = { sheetExportOrder = order },
                                    enabled = !isBusy && stubEntries.isNotEmpty(),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("download_ticket_file_button_${order.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Download / Save Printable Sheet",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }

                                OutlinedButton(
                                    onClick = { thermalPrintOrder = order },
                                    enabled = !isBusy && !isPrintingThermal && stubEntries.isNotEmpty(),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("bluetooth_print_button_${order.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bluetooth,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (!selectedPrinterName.isNullOrBlank()) {
                                            "Print via Bluetooth ($selectedPrinterName • ${thermalPaperWidth.shortLabel})"
                                        } else {
                                            "Print via Bluetooth Mini Printer"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        runCatching {
                                            clipboardManager.setText(AnnotatedString(codes.joinToString("\n")))
                                        }
                                        onCopyAllCodes(order.id)
                                    },
                                    enabled = codes.isNotEmpty(),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("copy_all_codes_button_${order.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Copy All Codes")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String? = null
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

private fun formatPeso(amount: Double): String =
    "₱${"%,.2f".format(Locale.US, amount)}"

private fun formatPercent(percent: Double): String =
    CommissionHelper.formatPercent(percent)
