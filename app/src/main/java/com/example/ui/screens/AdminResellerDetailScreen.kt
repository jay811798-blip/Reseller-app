package com.example.ui.screens

import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.BuildConfig
import com.example.R
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.MonthYearKey
import com.example.data.repository.PromoMonthlyBreakdown
import com.example.data.repository.RelaySyncRepository
import com.example.data.repository.VoucherRepository
import com.example.ui.components.BannerType
import com.example.ui.components.StatusBanner
import com.example.ui.theme.ApprovedGreenContainer
import com.example.ui.theme.ApprovedGreenContent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.StorageHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminResellerDetailScreen(
    reseller: ResellerEntity?,
    orders: List<VoucherOrderEntity>,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onBackClick: () -> Unit,
    onSaveCommission: (resellerId: Long, commissionInput: String) -> Unit,
    onDeleteReseller: (resellerId: Long, onDone: () -> Unit) -> Unit,
    isSyncing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (reseller == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Reseller Detail") },
                    navigationIcon = {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    }
                )
            },
            contentWindowInsets = WindowInsets.safeDrawing
        ) { innerPadding ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                Text("Reseller not found.")
            }
        }
        return
    }

    val currentMonth = remember { MonthYearKey.current() }
    var selectedYear by rememberSaveable(reseller.id) { mutableIntStateOf(currentMonth.year) }
    var selectedMonth by rememberSaveable(reseller.id) { mutableIntStateOf(currentMonth.monthZeroBased) }
    val activeMonthKey = remember(selectedYear, selectedMonth) {
        MonthYearKey(selectedYear, selectedMonth)
    }

    var commissionInput by rememberSaveable(reseller.id) {
        mutableStateOf(
            if (reseller.commissionRate % 1.0 == 0.0) {
                reseller.commissionRate.toInt().toString()
            } else {
                reseller.commissionRate.toString()
            }
        )
    }

    LaunchedEffect(reseller.commissionRate) {
        commissionInput = if (reseller.commissionRate % 1.0 == 0.0) {
            reseller.commissionRate.toInt().toString()
        } else {
            reseller.commissionRate.toString()
        }
    }

    var showAllApprovedHistory by rememberSaveable(reseller.id) { mutableStateOf(true) }
    var showDeleteDialog by rememberSaveable(reseller.id) { mutableStateOf(false) }

    val allApprovedOrders = remember(orders) {
        orders
            .filter { it.status == VoucherOrderEntity.STATUS_APPROVED }
            .sortedByDescending { it.approvedAt ?: it.createdAt }
    }
    val monthlyApprovedOrders = remember(allApprovedOrders, activeMonthKey) {
        allApprovedOrders.filter { order ->
            activeMonthKey.matches(order.approvedAt ?: order.createdAt)
        }
    }
    val displayedHistoryOrders = if (showAllApprovedHistory) {
        allApprovedOrders
    } else {
        monthlyApprovedOrders
    }
    val monthlySummary = remember(orders, activeMonthKey) {
        VoucherRepository.computeMonthlySummary(orders, activeMonthKey)
    }
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • hh:mm a", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = reseller.fullName,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reseller_detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onRefreshClick,
                        enabled = !isSyncing,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reseller_detail_refresh_button")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh reseller data"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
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
            Column(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                // Profile Header Card
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = reseller.fullName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = reseller.mobileNumber,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (reseller.originBarangay.isNotBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(
                                            text = "Origin: ${reseller.originBarangay}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { showDeleteDialog = true },
                            enabled = !isBusy,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("reseller_detail_delete_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Remove / Delete Reseller")
                        }
                    }
                }

                StatusBanner(
                    message = feedbackMessage,
                    type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
                    testTag = "reseller_detail_feedback_banner"
                )

                // Editable Reseller Commission / Percentage (%) with Save button
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reseller_commission_editor_card")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Text(
                            text = "Reseller Commission / Percentage (%)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = commissionInput,
                                onValueChange = { input ->
                                    val filtered = input.filter { it.isDigit() || it == '.' }
                                    if (filtered.count { it == '.' } <= 1) {
                                        commissionInput = filtered
                                    }
                                },
                                label = { Text("Commission %") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Percent, contentDescription = null)
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reseller_detail_commission_input")
                            )
                            Button(
                                onClick = { onSaveCommission(reseller.id, commissionInput) },
                                enabled = !isBusy,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .height(54.dp)
                                    .testTag("reseller_detail_save_commission_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Save,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Save")
                            }
                        }
                    }
                }

                // Monthly Ticket Report (Month Selector + Totals + Promo Breakdown + Gross vs Commission %)
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reseller_monthly_summary_card")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CalendarMonth,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .widthIn(min = 0.dp)
                                ) {
                                    Text(
                                        text = "Monthly Ticket Report",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${monthlySummary.approvedOrderCount} approved ${if (monthlySummary.approvedOrderCount == 1) "batch" else "batches"} • totals kept permanently",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                FilledTonalIconButton(
                                    onClick = {
                                        val prev = activeMonthKey.previous()
                                        selectedYear = prev.year
                                        selectedMonth = prev.monthZeroBased
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("previous_month_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                        contentDescription = "Previous month"
                                    )
                                }
                                Text(
                                    text = activeMonthKey.label(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                FilledTonalIconButton(
                                    onClick = {
                                        val next = activeMonthKey.next()
                                        selectedYear = next.year
                                        selectedMonth = next.monthZeroBased
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("next_month_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = "Next month"
                                    )
                                }
                            }
                        }

                        // Tickets Bought/Approved vs Used vs Remaining
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    MetricPill(
                                        label = "Tickets Approved",
                                        value = "${monthlySummary.ticketsBought}",
                                        valueColor = MaterialTheme.colorScheme.onSurface
                                    )
                                    MetricPill(
                                        label = "Used / Redeemed",
                                        value = "${monthlySummary.ticketsRedeemed}",
                                        valueColor = MaterialTheme.colorScheme.secondary
                                    )
                                    MetricPill(
                                        label = "Remaining",
                                        value = "${monthlySummary.ticketsRemaining}",
                                        valueColor = MaterialTheme.colorScheme.primary
                                    )
                                }

                                val progress = if (monthlySummary.ticketsBought > 0) {
                                    monthlySummary.ticketsRedeemed.toFloat() / monthlySummary.ticketsBought.toFloat()
                                } else {
                                    0f
                                }
                                LinearProgressIndicator(
                                    progress = { progress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }

                        // Breakdown by Promo / Package
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("reseller_monthly_promo_breakdown")
                        ) {
                            Text(
                                text = "Breakdown by Promo / Package",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (monthlySummary.promoBreakdown.isEmpty()) {
                                Text(
                                    text = "No approved tickets for ${activeMonthKey.label()}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                monthlySummary.promoBreakdown.forEach { item ->
                                    PromoBreakdownRow(item = item)
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                        val effectiveCommissionPct = if (monthlySummary.grossSales > 0.0) {
                            (monthlySummary.resellerCommission / monthlySummary.grossSales) * 100.0
                        } else {
                            reseller.commissionRate
                        }
                        val pctText = if (effectiveCommissionPct % 1.0 == 0.0) {
                            "${effectiveCommissionPct.toInt()}%"
                        } else {
                            "${"%.1f".format(Locale.US, effectiveCommissionPct)}%"
                        }

                        ComputationLine(
                            label = "Gross Sales",
                            value = formatPesoAmount(monthlySummary.grossSales)
                        )
                        ComputationLine(
                            label = "Reseller Commission ($pctText)",
                            value = formatPesoAmount(monthlySummary.resellerCommission),
                            valueColor = MaterialTheme.colorScheme.secondary
                        )
                        ComputationLine(
                            label = "Net Admin / Barangay Share",
                            value = formatPesoAmount(monthlySummary.netAdminShare),
                            valueColor = MaterialTheme.colorScheme.primary,
                            bold = true
                        )
                    }
                }

                // Approved Orders / Batches History Log
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reseller_monthly_history_card")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Approved History (${displayedHistoryOrders.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = showAllApprovedHistory,
                                onClick = { showAllApprovedHistory = true },
                                label = { Text("All Approved (${allApprovedOrders.size})") },
                                modifier = Modifier.testTag("history_filter_all_approved")
                            )
                            FilterChip(
                                selected = !showAllApprovedHistory,
                                onClick = { showAllApprovedHistory = false },
                                label = { Text("${activeMonthKey.label()} (${monthlyApprovedOrders.size})") },
                                modifier = Modifier.testTag("history_filter_selected_month")
                            )
                        }

                        if (displayedHistoryOrders.isEmpty()) {
                            Text(
                                text = if (showAllApprovedHistory) {
                                    "No approved voucher batches recorded yet."
                                } else {
                                    "No approved batches recorded for ${activeMonthKey.label()}."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                displayedHistoryOrders.forEach { order ->
                                    ApprovedHistoryRow(
                                        order = order,
                                        dateText = dateFormatter.format(
                                            Date(order.approvedAt ?: order.createdAt)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteDialog) {
        val barangayLabel = reseller.originBarangay.ifBlank { "this barangay" }
        AlertDialog(
            onDismissRequest = { if (!isBusy) showDeleteDialog = false },
            title = { Text("Remove Reseller?") },
            text = {
                Text(
                    text = "Remove ${reseller.fullName} (${reseller.mobileNumber}) from $barangayLabel? " +
                        "Their login account will be deleted and any pending requests will be removed.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteReseller(reseller.id) {
                            showDeleteDialog = false
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_delete_reseller_button")
                ) {
                    Text("Remove Reseller")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteDialog = false },
                    enabled = !isBusy,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun ComputationLine(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    bold: Boolean = false
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = JetBrainsMonoFontFamily,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@Composable
private fun PromoBreakdownRow(item: PromoMonthlyBreakdown) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("promo_breakdown_row_${item.promoTitle}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = item.promoTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${item.ticketsCount} pcs • ${item.batchCount} ${if (item.batchCount == 1) "batch" else "batches"}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Gross: ${formatPesoAmount(item.grossSales)}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Comm: ${formatPesoAmount(item.resellerCommission)}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ApprovedHistoryRow(
    order: VoucherOrderEntity,
    dateText: String
) {
    val commPctText = if (order.commissionPercent % 1.0 == 0.0) {
        "${order.commissionPercent.toInt()}%"
    } else {
        "${"%.1f".format(Locale.US, order.commissionPercent)}%"
    }

    val batchLines = remember(order.batchItemsJson, order.promoTitle, order.quantity) {
        order.lineItems()
    }
    val isBatch = order.isMultiItemBatch()

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("history_order_row_${order.id}")
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isBatch) {
                        "Combined Batch (${batchLines.size} promos)"
                    } else {
                        order.promoTitle
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = ApprovedGreenContainer,
                    contentColor = ApprovedGreenContent,
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = VoucherOrderEntity.STATUS_APPROVED,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (isBatch) {
                Text(
                    text = order.itemizedSummaryText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                batchLines.forEach { line ->
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "• ${line.quantity}x ${line.promoTitle} (${line.mikrotikProfile})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatPesoAmount(line.lineTotal),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Text(
                text = dateText + (order.mikrotikComment.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Qty: ${order.quantity} tickets (${order.safeRedeemedCount} used)",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall
                )
                if (order.originBarangay.isNotBlank()) {
                    Text(
                        text = order.originBarangay,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Amount: ${formatPesoAmount(order.totalPrice)} (Net ${formatPesoAmount(order.netAmountToPay)})",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Comm: ${formatPesoAmount(order.discountAmount)} ($commPctText)",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.SemiBold
                )
            }

            val proofContext = LocalContext.current
            val rawProof = order.receiptImagePath?.trim().orEmpty()
            val resolvedProofUrl = remember(rawProof) {
                if (rawProof.isBlank()) null
                else RelaySyncRepository.resolveImageUrl(rawProof, BuildConfig.MIKROTIK_RELAY_BASE_URL)
            }
            val proofModel: Any? = remember(resolvedProofUrl) {
                val path = resolvedProofUrl?.takeIf { it.isNotBlank() } ?: return@remember null
                when {
                    RelaySyncRepository.isRemoteUrl(path) -> path
                    path.startsWith("content://", ignoreCase = true) ||
                        path.startsWith("file://", ignoreCase = true) -> Uri.parse(path)
                    else -> StorageHelper.safeExistingFile(path)
                }
            }
            val proofLabel = remember(resolvedProofUrl) {
                val path = resolvedProofUrl.orEmpty()
                when {
                    RelaySyncRepository.isRemoteUrl(path) ->
                        path.substringAfterLast('/').ifBlank { "Uploaded proof" }
                    path.startsWith("content://", ignoreCase = true) ||
                        path.startsWith("file://", ignoreCase = true) ->
                        path.substringAfterLast('/').ifBlank { "Local receipt screenshot" }
                    else -> StorageHelper.safeExistingFile(path)?.name ?: "Uploaded proof"
                }
            }
            var showProofViewer by rememberSaveable(order.id) { mutableStateOf(false) }

            if (proofModel != null) {
                Surface(
                    onClick = { showProofViewer = true },
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("history_order_proof_preview_${order.id}")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            AsyncImage(
                                model = remember(resolvedProofUrl) {
                                    ImageRequest.Builder(proofContext)
                                        .data(proofModel)
                                        .size(200)
                                        .crossfade(true)
                                        .build()
                                },
                                contentDescription = "Payment proof thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "GCash Proof Screenshot",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = proofLabel,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { showProofViewer = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("view_proof_button_${order.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Image,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "View Proof Screenshot",
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            if (showProofViewer && proofModel != null) {
                Dialog(
                    onDismissRequest = { showProofViewer = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 20.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Proof Screenshot • Order #${order.id}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = proofLabel,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.75f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { showProofViewer = false },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("close_proof_viewer_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close proof screenshot",
                                        tint = Color.White
                                    )
                                }
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(vertical = 12.dp)
                            ) {
                                AsyncImage(
                                    model = remember(resolvedProofUrl) {
                                        ImageRequest.Builder(proofContext)
                                            .data(proofModel)
                                            .crossfade(true)
                                            .build()
                                    },
                                    contentDescription = "Full-screen payment proof screenshot",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Button(
                                onClick = { showProofViewer = false },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                            ) {
                                Text("Close")
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatPesoAmount(amount: Double): String =
    "₱${"%,.2f".format(Locale.US, amount)}"
