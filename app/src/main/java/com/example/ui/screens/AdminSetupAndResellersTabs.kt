package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.repository.VoucherRepository
import com.example.ui.components.BannerType
import com.example.ui.components.MobileNumberField
import com.example.ui.components.PasswordField
import com.example.ui.components.StatusBanner
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminSetupTab(
    adminSettings: AdminSettingsEntity,
    promos: List<TicketPromoEntity>,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    mikrotikTestMessage: String?,
    mikrotikTestIsError: Boolean,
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
    onTestMikrotikConnection: (
        routerIp: String,
        username: String,
        password: String
    ) -> Unit,
    onSavePromo: (
        promoId: Long?,
        title: String,
        priceInput: String,
        mikrotikProfile: String,
        isActive: Boolean,
        onDone: () -> Unit
    ) -> Unit,
    onDeletePromo: (Long) -> Unit,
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
    var mikrotikIp by rememberSaveable { mutableStateOf(adminSettings.mikrotikIp) }
    var mikrotikUser by rememberSaveable { mutableStateOf(adminSettings.mikrotikUsername) }
    var mikrotikPass by rememberSaveable { mutableStateOf(adminSettings.mikrotikPassword) }
    var mikrotikPassVisible by rememberSaveable { mutableStateOf(false) }
    var hotspotHeader by rememberSaveable { mutableStateOf(adminSettings.hotspotHeaderName) }
    var hotspotServer by rememberSaveable { mutableStateOf(adminSettings.hotspotServer) }
    var codeLength by rememberSaveable { mutableIntStateOf(adminSettings.voucherCodeLength) }
    var codeCharset by rememberSaveable { mutableStateOf(adminSettings.voucherCodeCharset) }

    var editingPromo by remember { mutableStateOf<TicketPromoEntity?>(null) }
    var showPromoDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(adminSettings) {
        if (gcashName.isBlank() && adminSettings.gcashAccountName.isNotBlank()) {
            gcashName = adminSettings.gcashAccountName
        }
        if (gcashNumber.isBlank() && adminSettings.gcashNumber.isNotBlank()) {
            gcashNumber = adminSettings.gcashNumber
        }
        if (mikrotikIp.isBlank() && adminSettings.mikrotikIp.isNotBlank()) {
            mikrotikIp = adminSettings.mikrotikIp
        }
        if (mikrotikUser.isBlank() && adminSettings.mikrotikUsername.isNotBlank()) {
            mikrotikUser = adminSettings.mikrotikUsername
        }
        if (mikrotikPass.isBlank() && adminSettings.mikrotikPassword.isNotBlank()) {
            mikrotikPass = adminSettings.mikrotikPassword
        }
        if (hotspotHeader.isBlank() && adminSettings.hotspotHeaderName.isNotBlank()) {
            hotspotHeader = adminSettings.hotspotHeaderName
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
            testTag = "admin_setup_feedback_banner"
        )

        // MikroTik hEX Router Setup Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mikrotik_router_setup_card")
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
                                imageVector = Icons.Rounded.Router,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "MikroTik Router Setup",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "RouterOS REST API & voucher stub format",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                StatusBanner(
                    message = mikrotikTestMessage,
                    type = if (mikrotikTestIsError) BannerType.ERROR else BannerType.SUCCESS,
                    testTag = "mikrotik_test_result_banner"
                )

                OutlinedTextField(
                    value = mikrotikIp,
                    onValueChange = {
                        mikrotikIp = it
                        onClearFeedback()
                    },
                    label = { Text("Router Local IP Address") },
                    placeholder = { Text("e.g., 192.168.88.1") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mikrotik_ip_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = mikrotikUser,
                        onValueChange = {
                            mikrotikUser = it
                            onClearFeedback()
                        },
                        label = { Text("API Username") },
                        placeholder = { Text("admin") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mikrotik_username_input")
                    )

                    OutlinedTextField(
                        value = hotspotServer,
                        onValueChange = {
                            hotspotServer = it
                            onClearFeedback()
                        },
                        label = { Text("Hotspot Server") },
                        placeholder = { Text("all") },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mikrotik_server_input")
                    )
                }

                PasswordField(
                    value = mikrotikPass,
                    onValueChange = {
                        mikrotikPass = it
                        onClearFeedback()
                    },
                    label = "RouterOS API Password",
                    passwordVisible = mikrotikPassVisible,
                    onTogglePasswordVisibility = { mikrotikPassVisible = !mikrotikPassVisible },
                    imeAction = ImeAction.Next,
                    testTag = "mikrotik_password_input",
                    toggleTestTag = "mikrotik_password_toggle"
                )

                OutlinedTextField(
                    value = hotspotHeader,
                    onValueChange = {
                        hotspotHeader = it
                        onClearFeedback()
                    },
                    label = { Text("Hotspot / Vendo Header Name") },
                    placeholder = { Text("e.g., SanRamon") },
                    supportingText = {
                        Text("Printed at the top of every voucher stub")
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mikrotik_header_name_input")
                )

                // Voucher Code Length & Character Type
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Voucher Code Length",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                if (codeLength > 4) codeLength--
                                onClearFeedback()
                            },
                            enabled = codeLength > 4 && !isBusy,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease code length")
                        }
                        Text(
                            text = "$codeLength",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("voucher_code_length_value")
                        )
                        FilledTonalIconButton(
                            onClick = {
                                if (codeLength < 12) codeLength++
                                onClearFeedback()
                            },
                            enabled = codeLength < 12 && !isBusy,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase code length")
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Code Character Type",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val options = listOf(
                            AdminSettingsEntity.CHARSET_UPPER_ALPHANUMERIC to "Upper + Digits (6CDG5W)",
                            AdminSettingsEntity.CHARSET_UPPER_ALPHA to "Letters (ABCDEF)",
                            AdminSettingsEntity.CHARSET_NUMERIC to "Digits (482910)",
                            AdminSettingsEntity.CHARSET_LOWER_ALPHANUMERIC to "Lower + Digits (6cdg5w)"
                        )
                        options.forEach { (key, label) ->
                            FilterChip(
                                selected = codeCharset == key,
                                onClick = {
                                    codeCharset = key
                                    onClearFeedback()
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("charset_chip_$key")
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            onTestMikrotikConnection(mikrotikIp, mikrotikUser, mikrotikPass)
                        },
                        enabled = !isBusy,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("test_mikrotik_connection_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiFind,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test Connection", maxLines = 1)
                    }

                    Button(
                        onClick = {
                            onSaveMikrotikSettings(
                                mikrotikIp,
                                mikrotikUser,
                                mikrotikPass,
                                hotspotHeader,
                                hotspotServer,
                                codeLength,
                                codeCharset
                            )
                        },
                        enabled = !isBusy,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("save_mikrotik_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Setup", maxLines = 1)
                    }
                }
            }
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

                val qrFile = adminSettings.gcashQrImagePath?.let { File(it) }?.takeIf { it.exists() }
                if (qrFile != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(10.dp)
                    ) {
                        AsyncImage(
                            model = qrFile,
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
                    Text(if (qrFile == null) "Upload GCash QR Code" else "Change GCash QR Code")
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

        // Ticket Prices & MikroTik Hotspot Profiles Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("admin_ticket_promos_card")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalOffer,
                                    contentDescription = null,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Ticket Prices & Profiles",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "Configure promos and MikroTik hotspot profiles",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            onClearFeedback()
                            editingPromo = null
                            showPromoDialog = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_promo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add")
                    }
                }

                if (promos.isEmpty()) {
                    Text(
                        text = "No ticket promos configured yet. Tap Add to create one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        promos.forEach { promo ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("admin_promo_item_${promo.id}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = VoucherRepository.formatPromoLabel(
                                                    promo.price,
                                                    promo.title
                                                ),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            if (!promo.isActive) {
                                                Surface(
                                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                                    shape = RoundedCornerShape(50)
                                                ) {
                                                    Text(
                                                        text = "HIDDEN",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        modifier = Modifier.padding(
                                                            horizontal = 8.dp,
                                                            vertical = 2.dp
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "Profile: ${promo.mikrotikProfile}",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Row {
                                        IconButton(
                                            onClick = {
                                                onClearFeedback()
                                                editingPromo = promo
                                                showPromoDialog = true
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("edit_promo_button_${promo.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit promo"
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeletePromo(promo.id) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("delete_promo_button_${promo.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete promo",
                                                tint = MaterialTheme.colorScheme.error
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

    if (showPromoDialog) {
        PromoEditorDialog(
            initialPromo = editingPromo,
            isBusy = isBusy,
            onDismiss = { showPromoDialog = false },
            onSave = { title, priceInput, profile, isActive ->
                onSavePromo(editingPromo?.id, title, priceInput, profile, isActive) {
                    showPromoDialog = false
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminResellersTab(
    resellers: List<ResellerEntity>,
    activationCodes: List<ActivationCodeEntity>,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    activationCodeActionError: String?,
    activationCodeActionSuccess: String?,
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
    var codeCount by rememberSaveable { mutableIntStateOf(1) }
    var presetCommissionInput by rememberSaveable { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current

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

        // Reseller Percentage Setup Card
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
                            text = "Reseller Percentage Setup",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Set commission discount % for each reseller",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (resellers.isEmpty()) {
                    Text(
                        text = "No registered resellers yet. Generate an Activation Code below so a reseller can register.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        resellers.forEach { reseller ->
                            val percentText = if (reseller.commissionRate % 1.0 == 0.0) {
                                "${reseller.commissionRate.toInt()}%"
                            } else {
                                "${"%.1f".format(Locale.US, reseller.commissionRate)}%"
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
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
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = reseller.fullName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = reseller.mobileNumber,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text(
                                                text = percentText,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(
                                                    horizontal = 12.dp,
                                                    vertical = 5.dp
                                                )
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = {
                                                onClearFeedback()
                                                editingReseller = reseller
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("edit_commission_button_${reseller.id}")
                                        ) {
                                            Text("Edit %")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Activation Codes Generator Card
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("activation_codes_section")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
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
                                imageVector = Icons.Rounded.ConfirmationNumber,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.activation_codes_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Generate invite codes for new resellers",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                StatusBanner(
                    message = activationCodeActionError,
                    type = BannerType.ERROR,
                    testTag = "activation_code_error_banner"
                )

                StatusBanner(
                    message = activationCodeActionSuccess,
                    type = BannerType.SUCCESS,
                    testTag = "activation_code_success_banner"
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Codes to generate (1–10)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    if (codeCount > 1) codeCount--
                                    onClearActivationCodeMessages()
                                },
                                enabled = codeCount > 1 && !isBusy,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("decrease_code_count_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = "Decrease code count"
                                )
                            }
                            Text(
                                text = "$codeCount",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("code_count_value")
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    if (codeCount < 10) codeCount++
                                    onClearActivationCodeMessages()
                                },
                                enabled = codeCount < 10 && !isBusy,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("increase_code_count_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Increase code count"
                                )
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(1, 3, 5, 10).forEach { preset ->
                            FilterChip(
                                selected = codeCount == preset,
                                onClick = {
                                    codeCount = preset
                                    onClearActivationCodeMessages()
                                },
                                label = {
                                    Text(if (preset == 1) "1 code" else "$preset codes")
                                },
                                modifier = Modifier.testTag("preset_count_chip_$preset")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = presetCommissionInput,
                        onValueChange = { input ->
                            val filtered = input.filter { it.isDigit() || it == '.' }
                            if (filtered.count { it == '.' } <= 1) {
                                presetCommissionInput = filtered
                                onClearActivationCodeMessages()
                            }
                        },
                        label = { Text("Preset Commission % (Optional)") },
                        placeholder = { Text("0 (default)") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Percent,
                                contentDescription = null
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Done
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preset_commission_input")
                    )
                }

                Button(
                    onClick = { onGenerateActivationCodes(codeCount, presetCommissionInput) },
                    enabled = !isBusy,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("generate_activation_code_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (codeCount == 1) {
                            stringResource(R.string.generate_activation_code_button)
                        } else {
                            "Generate $codeCount Activation Codes"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                if (activationCodes.isEmpty()) {
                    Text(
                        text = "No activation codes yet. Generate one above to invite a reseller.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("empty_activation_codes_state")
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        activationCodes.forEach { item ->
                            ActivationCodeRow(
                                item = item,
                                onCopyClick = {
                                    clipboardManager.setText(AnnotatedString(item.code))
                                    onCopyActivationCode(item.code)
                                }
                            )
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
private fun ActivationCodeRow(
    item: ActivationCodeEntity,
    onCopyClick: () -> Unit
) {
    val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
    val statusContainerColor = if (item.isUsed) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val statusContentColor = if (item.isUsed) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("activation_code_item_${item.code}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = item.code,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = statusContainerColor,
                        contentColor = statusContentColor,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("activation_code_status_${item.code}")
                    ) {
                        Text(
                            text = if (item.isUsed) "USED" else "UNUSED",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    if (item.presetCommissionRate > 0.0) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text(
                                text = "${item.presetCommissionRate.roundToInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (item.isUsed) {
                    val usedWhen = item.usedAt?.let { dateFormatter.format(Date(it)) } ?: ""
                    val usedBy = listOfNotNull(item.usedByResellerName, item.usedByMobileNumber)
                        .joinToString(" • ")
                    Text(
                        text = "Used by $usedBy ($usedWhen)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Created ${dateFormatter.format(Date(item.createdAt))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            FilledTonalButton(
                onClick = onCopyClick,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("copy_code_button_${item.code}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.copy_code_button),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun PromoEditorDialog(
    initialPromo: TicketPromoEntity?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (title: String, priceInput: String, mikrotikProfile: String, isActive: Boolean) -> Unit
) {
    var title by rememberSaveable { mutableStateOf(initialPromo?.title ?: "") }
    var priceInput by rememberSaveable {
        mutableStateOf(
            initialPromo?.price?.let {
                if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
            } ?: ""
        )
    }
    var mikrotikProfile by rememberSaveable { mutableStateOf(initialPromo?.mikrotikProfile ?: "") }
    var isActive by rememberSaveable { mutableStateOf(initialPromo?.isActive ?: true) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = if (initialPromo == null) "Add Ticket Promo" else "Edit Ticket Promo",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Promo Duration / Name") },
                    placeholder = { Text("e.g., 3 Hours") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("promo_title_input")
                )
                OutlinedTextField(
                    value = priceInput,
                    onValueChange = { input ->
                        val filtered = input.filter { it.isDigit() || it == '.' }
                        if (filtered.count { it == '.' } <= 1) {
                            priceInput = filtered
                        }
                    },
                    label = { Text("Ticket Price (₱)") },
                    placeholder = { Text("e.g., 10") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("promo_price_input")
                )
                OutlinedTextField(
                    value = mikrotikProfile,
                    onValueChange = { mikrotikProfile = it },
                    label = { Text("MikroTik Hotspot Profile") },
                    placeholder = { Text("e.g., 3hrs-10php") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Router,
                            contentDescription = null
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("promo_profile_input")
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Visible to Resellers",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = isActive,
                        onCheckedChange = { isActive = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, priceInput, mikrotikProfile, isActive) },
                enabled = !isBusy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_promo_button")
            ) {
                Text("Save")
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
