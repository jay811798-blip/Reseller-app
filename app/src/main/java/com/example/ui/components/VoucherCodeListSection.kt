package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.VoucherCodeEntity
import com.example.ui.theme.ApprovedGreenContainer
import com.example.ui.theme.ApprovedGreenContent
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.PendingOrangeContainer
import com.example.ui.theme.PendingOrangeContent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VoucherLifecycleSyncHeader(
    isSoldTab: Boolean,
    count: Int,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSyncingUsage: Boolean,
    onSyncUsageClick: () -> Unit,
    testTagPrefix: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(12.dp)
            ) {
                Icon(
                    imageVector = if (isSoldTab) Icons.Rounded.History else Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isSoldTab) {
                        "Sold / Used codes are kept for 60 days from their used date for verification, then automatically purged to save storage. Monthly totals and commissions remain permanently in Reports."
                    } else {
                        "Newly generated vouchers with MikroTik uptime = 0s stay here. Syncing /ip/hotspot/user automatically moves codes with uptime > 0s or removed/expired codes to Sold / Used. Offline/timeout sync never deletes tickets."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (isSoldTab) "Sold / Used Codes ($count)" else "Unsold / Unused Codes ($count)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            FilledTonalButton(
                onClick = onSyncUsageClick,
                enabled = !isSyncingUsage,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${testTagPrefix}_sync_usage_button")
            ) {
                if (isSyncingUsage) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Syncing...")
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = "Sync MikroTik hotspot users",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync MikroTik")
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Search code, promo, or barangay...") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null
                )
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_code_search_input")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoucherCodeLifecycleCard(
    item: VoucherCodeEntity,
    showResellerMobile: Boolean,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • hh:mm a", Locale.getDefault()) }
    val isSold = item.status == VoucherCodeEntity.STATUS_SOLD_USED
    val daysRemaining = remember(item.usedAt, item.status) { item.daysRemainingBeforePurge() }

    val badgeBg = if (isSold) PendingOrangeContainer else ApprovedGreenContainer
    val badgeFg = if (isSold) PendingOrangeContent else ApprovedGreenContent
    val badgeIcon = if (isSold) Icons.Rounded.History else Icons.Rounded.CheckCircle

    val priceLabel = if (item.unitPrice % 1.0 == 0.0) {
        "₱${item.unitPrice.toInt()}"
    } else {
        "₱${"%.2f".format(Locale.US, item.unitPrice)}"
    }

    OutlinedCard(
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.code,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitleParts = buildList {
                        add(priceLabel)
                        if (item.promoTitle.isNotBlank()) add(item.promoTitle)
                        else if (item.mikrotikProfile.isNotBlank()) add(item.mikrotikProfile)
                    }
                    Text(
                        text = subtitleParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        runCatching {
                            clipboardManager.setText(AnnotatedString(item.code))
                        }
                        onCopyCode(item.code)
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy voucher code ${item.code}",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = badgeBg,
                    contentColor = badgeFg,
                    shape = RoundedCornerShape(50)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = badgeIcon,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isSold) "SOLD / USED" else "UNSOLD • ${item.uptimeRaw.ifBlank { "0s" }}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (isSold) {
                    val reasonLabel = when (item.usageReason) {
                        VoucherCodeEntity.REASON_EXPIRED_REMOVED -> "Expired / Removed"
                        else -> "Uptime: ${item.uptimeRaw.ifBlank { "${item.uptimeSeconds}s" }}"
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Timer,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = reasonLabel,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                if (item.originBarangay.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = item.originBarangay,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            val metaLines = buildList {
                add("Order #${item.orderId}" + if (showResellerMobile && item.resellerMobileNumber.isNotBlank()) " • ${item.resellerMobileNumber}" else "")
                if (item.mikrotikProfile.isNotBlank()) add("Profile: ${item.mikrotikProfile}")
                if (isSold && item.usedAt != null) {
                    val retentionText = when {
                        daysRemaining == null -> ""
                        daysRemaining <= 0 -> " • Due for auto-purge"
                        else -> " • Auto-purges in $daysRemaining ${if (daysRemaining == 1) "day" else "days"}"
                    }
                    add("Used: ${dateFormatter.format(Date(item.usedAt))}$retentionText")
                } else {
                    add("Generated: ${dateFormatter.format(Date(item.createdAt))}")
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                metaLines.forEach { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun VoucherCodeEmptyStateCard(
    isSoldTab: Boolean,
    hasSearchQuery: Boolean
) {
    ElevatedCard(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (isSoldTab) "empty_sold_codes_state" else "empty_unsold_codes_state")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
        ) {
            Icon(
                imageVector = if (isSoldTab) Icons.Rounded.History else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = when {
                    hasSearchQuery -> "No matching voucher codes"
                    isSoldTab -> "No Sold / Used codes yet"
                    else -> "No Unsold (Unused) codes yet"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = when {
                    hasSearchQuery -> "Try a different voucher code, promo, or barangay search."
                    isSoldTab -> "Once MikroTik sync detects uptime > 0s or an expired/removed code, it moves here for 60 days."
                    else -> "Newly generated vouchers with uptime = 0s will appear here."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
