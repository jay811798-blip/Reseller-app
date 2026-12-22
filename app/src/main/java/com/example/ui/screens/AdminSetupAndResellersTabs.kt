package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.MonthYearKey
import com.example.data.repository.RelaySyncRepository
import com.example.data.repository.VoucherRepository
import com.example.ui.components.BannerType
import com.example.ui.components.MobileNumberField
import com.example.ui.components.StatusBanner
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AdminSetupTab(
    adminSettings: AdminSettingsEntity,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    onUploadGcashQr: (android.net.Uri) -> Unit,
    onSaveGcashDetails: (accountName: String, accountNumber: String) -> Unit,
    onClearFeedback: () -> Unit
) {
    val qrPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUploadGcashQr(uri)
        }
    }

    var gcashName by rememberSaveable { mutableStateOf(adminSettings.gcashAccountName) }
    var gcashNumber by rememberSaveable { mutableStateOf(adminSettings.gcashNumber) }
    var lastSyncedName by rememberSaveable { mutableStateOf(adminSettings.gcashAccountName) }
    var lastSyncedNumber by rememberSaveable { mutableStateOf(adminSettings.gcashNumber) }

    LaunchedEffect(adminSettings.gcashAccountName, adminSettings.gcashNumber) {
        if (adminSettings.gcashAccountName != lastSyncedName) {
            gcashName = adminSettings.gcashAccountName
            lastSyncedName = adminSettings.gcashAccountName
        }
        if (adminSettings.gcashNumber != lastSyncedNumber) {
            gcashNumber = adminSettings.gcashNumber
            lastSyncedNumber = adminSettings.gcashNumber
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        if (!feedbackMessage.isNullOrBlank()) {
            StatusBanner(
                message = feedbackMessage,
                type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
                testTag = "admin_setup_feedback_banner"
            )
        }

        // GCash QR & Account Setup Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_gcash_setup_card")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.QrCode2,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "GCash Payment Setup",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Upload your GCash QR code and receiving details",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val qrModel: Any? = remember(adminSettings.gcashQrImagePath) {
                    RelaySyncRepository.toImageModel(adminSettings.gcashQrImagePath)
                }
                if (qrModel != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(10.dp)
                    ) {
                        AsyncImage(
                            model = qrModel,
                            contentDescription = "Uploaded GCash QR code",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(180.dp)
                                .testTag("admin_gcash_qr_preview")
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        onClearFeedback()
                        qrPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isBusy,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("upload_gcash_qr_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Upload,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (qrModel == null) "Upload GCash QR Code" else "Change GCash QR Code")
                }

                OutlinedTextField(
                    value = gcashName,
                    onValueChange = {
                        gcashName = it
                        onClearFeedback()
                    },
                    label = { Text("GCash Account Name") },
                    placeholder = { Text("e.g., Juan Dela Cruz") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_gcash_name_input")
                )

                MobileNumberField(
                    value = gcashNumber,
                    onValueChange = {
                        gcashNumber = it
                        onClearFeedback()
                    },
                    label = "GCash Account Number",
                    placeholder = "e.g., 09171234567",
                    imeAction = ImeAction.Done,
                    testTag = "admin_gcash_number_input"
                )

                Button(
                    onClick = { onSaveGcashDetails(gcashName, gcashNumber) },
                    enabled = !isBusy,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_gcash_details_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save GCash Details")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminResellersTab(
    resellers: List<ResellerEntity>,
    orders: List<VoucherOrderEntity>,
    activationCodes: List<ActivationCodeEntity>,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    activationCodeActionError: String?,
    activationCodeActionSuccess: String?,
    onOpenResellerDetail: (Long) -> Unit,
    onUpdateResellerCommission: (
        resellerId: Long,
        commissionInput: String,
        onDone: () -> Unit
    ) -> Unit,
    onGenerateActivationCodes: (count: Int, commissionPercentInput: String) -> Unit,
    onCopyActivationCode: (String) -> Unit,
    onClearActivationCodeMessages: () -> Unit,
    onClearFeedback: () -> Unit
) {
    var editingReseller by remember { mutableStateOf<ResellerEntity?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val currentMonth = remember { MonthYearKey.current() }
    val filteredResellers = remember(resellers, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) resellers else resellers.filter {
            it.fullName.contains(q, ignoreCase = true) ||
                it.originBarangay.contains(q, ignoreCase = true) ||
                it.mobileNumber.contains(q)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        StatusBanner(
            message = feedbackMessage,
            type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
            testTag = "admin_resellers_feedback_banner"
        )

        // Reseller Directory & Percentage Setup Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reseller_commission_setup_card")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Percent,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Resellers & Commission (${resellers.size})",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Tap any reseller for monthly computation & history",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (resellers.size > 4) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Filter by reseller or barangay") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reseller_search_input")
                    )
                }

                if (filteredResellers.isEmpty()) {
                    Text(
                        text = if (resellers.isEmpty()) {
                            "No registered resellers yet."
                        } else {
                            "No matching resellers found."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        filteredResellers.forEach { reseller ->
                            val percentText = if (reseller.commissionRate % 1.0 == 0.0) {
                                "${reseller.commissionRate.toInt()}%"
                            } else {
                                "${"%.1f".format(Locale.US, reseller.commissionRate)}%"
                            }
                            val resellerMonthStats = remember(orders, reseller.id, currentMonth) {
                                VoucherRepository.computeMonthlySummary(
                                    orders.filter { it.resellerId == reseller.id },
                                    currentMonth
                                )
                            }
                            OutlinedCard(
                                onClick = { onOpenResellerDetail(reseller.id) },
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                colors = CardDefaults.outlinedCardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("reseller_commission_row_${reseller.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = reseller.fullName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${reseller.mobileNumber}${reseller.originBarangay.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${resellerMonthStats.ticketsBought} tickets • ₱${"%,.0f".format(Locale.US, resellerMonthStats.grossSales)} this month",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                onClearFeedback()
                                                editingReseller = reseller
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("edit_commission_button_${reseller.id}")
                                        ) {
                                            Text(percentText, fontFamily = JetBrainsMonoFontFamily)
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "Open ${reseller.fullName} details",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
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

    val resellerToEdit = editingReseller
    if (resellerToEdit != null) {
        CommissionEditorDialog(
            reseller = resellerToEdit,
            isBusy = isBusy,
            onDismiss = { editingReseller = null },
            onSave = { newCommission ->
                onUpdateResellerCommission(resellerToEdit.id, newCommission) {
                    editingReseller = null
                }
            }
        )
    }
}

@Composable
private fun CommissionEditorDialog(
    reseller: ResellerEntity,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var commissionText by rememberSaveable {
        mutableStateOf(
            if (reseller.commissionRate % 1.0 == 0.0) {
                reseller.commissionRate.toInt().toString()
            } else {
                reseller.commissionRate.toString()
            }
        )
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = "Set Commission %",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Update discount commission rate for ${reseller.fullName} (${reseller.mobileNumber}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = commissionText,
                    onValueChange = { input ->
                        val filtered = input.filter { it.isDigit() || it == '.' }
                        if (filtered.count { it == '.' } <= 1) {
                            commissionText = filtered
                        }
                    },
                    label = { Text("Commission Percentage (%)") },
                    placeholder = { Text("e.g., 20") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Percent,
                            contentDescription = null
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_commission_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(commissionText) },
                enabled = !isBusy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_commission_button")
            ) {
                Text("Update %")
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
