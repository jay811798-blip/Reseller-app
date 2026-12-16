package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.VoucherRepository
import com.example.ui.components.BannerType
import com.example.ui.components.StatusBanner
import com.example.ui.components.VoucherStubCard
import com.example.ui.theme.ApprovedGreenContainer
import com.example.ui.theme.ApprovedGreenContent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PendingOrangeContainer
import com.example.ui.theme.PendingOrangeContent
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ResellerTab(val label: String) {
    ORDER_TICKETS("Order Tickets"),
    MY_TICKETS("My Tickets")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResellerDashboardScreen(
    reseller: ResellerEntity?,
    adminSettings: AdminSettingsEntity,
    activePromos: List<TicketPromoEntity>,
    orders: List<VoucherOrderEntity>,
    pendingReceiptImagePath: String?,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onAttachReceiptImage: (android.net.Uri) -> Unit,
    onClearReceiptImage: () -> Unit,
    onSubmitPaymentOrder: (
        promoId: Long,
        quantity: Int,
        gcashRefNumber: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onDownloadTicketFiles: (VoucherOrderEntity) -> Unit,
    onNotifyInfo: (String) -> Unit,
    onClearFeedback: () -> Unit,
    onLogoutClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableStateOf(ResellerTab.ORDER_TICKETS) }
    val pendingOrdersCount = remember(orders) {
        orders.count { it.status == VoucherOrderEntity.STATUS_PENDING }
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
                        selectedTab = ResellerTab.ORDER_TICKETS
                        onClearFeedback()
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
                        onSubmitPaymentOrder = { promoId, quantity, ref ->
                            onSubmitPaymentOrder(promoId, quantity, ref) {
                                selectedTab = ResellerTab.MY_TICKETS
                            }
                        },
                        onCopyNumber = { number ->
                            onNotifyInfo("Copied GCash number $number.")
                        },
                        onClearFeedback = onClearFeedback
                    )
                }
                ResellerTab.MY_TICKETS -> {
                    MyTicketsTab(
                        orders = orders,
                        isBusy = isBusy,
                        feedbackMessage = feedbackMessage,
                        feedbackIsError = feedbackIsError,
                        onDownloadTicketFiles = onDownloadTicketFiles,
                        onCopyAllCodes = { orderId ->
                            onNotifyInfo("Copied all voucher codes for Order #$orderId.")
                        },
                        onGoToOrderTickets = {
                            selectedTab = ResellerTab.ORDER_TICKETS
                            onClearFeedback()
                        }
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
    onSubmitPaymentOrder: (promoId: Long, quantity: Int, gcashRefNumber: String) -> Unit,
    onCopyNumber: (String) -> Unit,
    onClearFeedback: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
    val receiptPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onAttachReceiptImage(uri)
        }
    }

    var selectedPromoId by rememberSaveable { mutableLongStateOf(0L) }
    var quantityText by rememberSaveable { mutableStateOf("10") }
    var showGcashSection by rememberSaveable { mutableStateOf(false) }
    var gcashRefNumber by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(activePromos) {
        if (activePromos.isNotEmpty() && activePromos.none { it.id == selectedPromoId }) {
            selectedPromoId = activePromos.first().id
        }
    }

    val selectedPromo = remember(activePromos, selectedPromoId) {
        activePromos.firstOrNull { it.id == selectedPromoId } ?: activePromos.firstOrNull()
    }
    val quantity = (quantityText.toIntOrNull() ?: 0).coerceIn(0, 500)
    val commissionPercent = reseller?.commissionRate ?: 0.0
    val pricing = remember(selectedPromo, quantity, commissionPercent) {
        VoucherRepository.calculatePricing(
            unitPrice = selectedPromo?.price ?: 0.0,
            quantity = quantity,
            commissionPercent = commissionPercent
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .verticalScroll(rememberScrollState())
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

        // Ticket Selection & Quantity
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
                Text(
                    text = "1. Select Ticket Price / Promo",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                if (activePromos.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No ticket promos available yet. Ask Admin to add ticket promos.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        activePromos.forEach { promo ->
                            val isSelected = selectedPromo?.id == promo.id
                            OutlinedCard(
                                onClick = {
                                    selectedPromoId = promo.id
                                    onClearFeedback()
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    }
                                ),
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("promo_option_${promo.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = VoucherRepository.formatPromoLabel(promo.price, promo.title),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "MikroTik Profile: ${promo.mikrotikProfile}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                Text(
                    text = "2. Enter Quantity",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            val next = (quantity - 1).coerceAtLeast(1)
                            quantityText = next.toString()
                            onClearFeedback()
                        },
                        enabled = quantity > 1 && !isBusy,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("order_qty_decrease_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Decrease quantity"
                        )
                    }

                    OutlinedTextField(
                        value = quantityText,
                        onValueChange = { input ->
                            val digits = input.filter { it.isDigit() }
                            if (digits.length <= 3) {
                                quantityText = digits
                                onClearFeedback()
                            }
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("order_qty_input")
                    )

                    FilledTonalIconButton(
                        onClick = {
                            val next = (quantity + 1).coerceAtMost(500)
                            quantityText = next.toString()
                            onClearFeedback()
                        },
                        enabled = quantity < 500 && !isBusy,
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("order_qty_increase_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Increase quantity"
                        )
                    }
                }
            }
        }

        // Live Auto-Computation Card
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
                    text = "Order Summary",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                SummaryRow(
                    label = "Total Price (${formatPeso(selectedPromo?.price ?: 0.0)} × $quantity)",
                    value = formatPeso(pricing.totalPrice),
                    testTag = "summary_total_price"
                )

                SummaryRow(
                    label = "Less Reseller Discount (${formatPercent(commissionPercent)}%)",
                    value = "-${formatPeso(pricing.discountAmount)}",
                    valueColor = MaterialTheme.colorScheme.secondary,
                    testTag = "summary_discount"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Net Amount to Pay (GCash)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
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
                showGcashSection = true
                onClearFeedback()
            },
            enabled = selectedPromo != null && quantity in 1..500 && !isBusy,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("confirm_order_show_gcash_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.QrCode2,
                contentDescription = null
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Confirm Order & Show GCash QR",
                style = MaterialTheme.typography.labelLarge
            )
        }

        AnimatedVisibility(visible = showGcashSection) {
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
                    val qrFile = adminSettings.gcashQrImagePath?.let { File(it) }?.takeIf { it.exists() }
                    if (qrFile != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(12.dp)
                        ) {
                            AsyncImage(
                                model = qrFile,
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

                    // GCash Reference Number Input (Required)
                    OutlinedTextField(
                        value = gcashRefNumber,
                        onValueChange = {
                            gcashRefNumber = it
                            onClearFeedback()
                        },
                        label = { Text("GCash Reference Number *") },
                        placeholder = { Text("e.g., 102938475612") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Receipt,
                                contentDescription = null
                            )
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gcash_reference_input")
                    )

                    // Optional Receipt Image Upload
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                receiptPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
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
                                if (pendingReceiptImagePath == null) {
                                    "Attach GCash Receipt (Optional)"
                                } else {
                                    "Change Attached Receipt"
                                }
                            )
                        }

                        val receiptFile = pendingReceiptImagePath?.let { File(it) }?.takeIf { it.exists() }
                        if (receiptFile != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AsyncImage(
                                    model = receiptFile,
                                    contentDescription = "Attached GCash receipt",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Text(
                                    text = "Receipt attached",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = onClearReceiptImage,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove receipt"
                                    )
                                }
                            }
                        }
                    }

                    // Submit Payment Confirmation Button
                    Button(
                        onClick = {
                            val promo = selectedPromo ?: return@Button
                            onSubmitPaymentOrder(promo.id, quantity, gcashRefNumber)
                        },
                        enabled = selectedPromo != null && quantity in 1..500 && !isBusy,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("submit_payment_confirmation_button")
                    ) {
                        if (isBusy) {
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
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onDownloadTicketFiles: (VoucherOrderEntity) -> Unit,
    onCopyAllCodes: (Long) -> Unit,
    onGoToOrderTickets: () -> Unit
) {
    val clipboardManager = LocalClipboardManager.current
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
                testTag = "my_tickets_feedback_banner"
            )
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
            items(orders, key = { it.id }) { order ->
                val isApproved = order.status == VoucherOrderEntity.STATUS_APPROVED
                val codes = order.codesList()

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
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Order #${order.id} • ${order.promoTitle}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = dateFormatter.format(Date(order.createdAt)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Surface(
                                color = if (isApproved) ApprovedGreenContainer else PendingOrangeContainer,
                                contentColor = if (isApproved) ApprovedGreenContent else PendingOrangeContent,
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("order_status_badge_${order.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isApproved) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.HourglassEmpty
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
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                SummaryRow(
                                    label = "Quantity",
                                    value = "${order.quantity} tickets"
                                )
                                SummaryRow(
                                    label = "Net Amount Paid",
                                    value = formatPeso(order.netAmountToPay)
                                )
                                SummaryRow(
                                    label = "GCash Ref #",
                                    value = order.gcashRefNumber
                                )
                            }
                        }

                        if (!isApproved) {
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
                            val priceLabel = "PHP ${"%.2f".format(Locale.US, order.unitPrice)}"
                            val commentLabel = order.mikrotikComment.ifBlank { "vc-${order.id}" }
                            var showAllStubs by rememberSaveable(order.id) { mutableStateOf(false) }
                            val previewLimit = 4
                            val visibleCodes = if (showAllStubs || codes.size <= previewLimit) {
                                codes
                            } else {
                                codes.take(previewLimit)
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Voucher Stubs (${codes.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.testTag("voucher_stubs_preview_${order.id}")
                                ) {
                                    visibleCodes.forEachIndexed { idx, code ->
                                        VoucherStubCard(
                                            hotspotHeaderName = headerName,
                                            priceLabel = priceLabel,
                                            voucherCode = code,
                                            mikrotikComment = commentLabel,
                                            indexNumber = idx + 1,
                                            modifier = Modifier.testTag("voucher_stub_${order.id}_${idx + 1}")
                                        )
                                    }
                                }

                                if (codes.size > previewLimit) {
                                    FilledTonalButton(
                                        onClick = { showAllStubs = !showAllStubs },
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            if (showAllStubs) {
                                                "Show Fewer Stubs"
                                            } else {
                                                "Show All ${codes.size} Voucher Stubs"
                                            }
                                        )
                                    }
                                }

                                Button(
                                    onClick = { onDownloadTicketFiles(order) },
                                    enabled = !isBusy,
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
                                        text = "Download Ticket File",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }

                                FilledTonalButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(codes.joinToString("\n")))
                                        onCopyAllCodes(order.id)
                                    },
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
    if (percent % 1.0 == 0.0) percent.toInt().toString() else "%.1f".format(Locale.US, percent)
