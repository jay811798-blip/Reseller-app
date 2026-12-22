package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.BarangayEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.MonthYearKey
import com.example.data.repository.VoucherRepository
import com.example.ui.components.BannerType
import com.example.ui.components.MobileNumberField
import com.example.ui.components.PasswordField
import com.example.ui.components.PromoEditorDialog
import com.example.ui.components.StatusBanner
import com.example.ui.components.TicketPromosCard
import com.example.ui.theme.ApprovedGreenContainer
import com.example.ui.theme.ApprovedGreenContent
import com.example.ui.theme.ErrorContainerDark
import com.example.ui.theme.ErrorRedDark
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AdminBarangayDetailScreen(
    barangay: BarangayEntity?,
    barangayPromos: List<TicketPromoEntity>,
    barangayResellers: List<ResellerEntity>,
    barangayOrders: List<VoucherOrderEntity>,
    barangayActivationCodes: List<ActivationCodeEntity>,
    isBusy: Boolean,
    feedbackMessage: String?,
    feedbackIsError: Boolean,
    testMessage: String?,
    testIsError: Boolean,
    activationCodeError: String?,
    activationCodeSuccess: String?,
    onBackClick: () -> Unit,
    onTestConnection: (
        barangayId: Long,
        remoteHostPort: String,
        apiMode: String,
        username: String,
        password: String
    ) -> Unit,
    onSaveRouterSettings: (
        barangayId: Long,
        name: String,
        remoteHostPort: String,
        apiMode: String,
        username: String,
        password: String,
        hotspotServer: String,
        hotspotHeaderName: String,
        voucherCodeLength: Int,
        voucherCodeCharset: String
    ) -> Unit,
    onSavePromo: (
        promoId: Long?,
        title: String,
        priceInput: String,
        mikrotikProfile: String,
        isActive: Boolean,
        barangayId: Long,
        onDone: () -> Unit
    ) -> Unit,
    onDeletePromo: (Long) -> Unit,
    onGenerateActivationCodes: (
        count: Int,
        commissionInput: String,
        barangayId: Long,
        originBarangay: String,
        createdBy: String
    ) -> Unit,
    onCopyActivationCode: (String) -> Unit,
    onAddResellerForBarangay: (
        fullName: String,
        mobileNumber: String,
        password: String,
        commissionInput: String,
        barangayId: Long,
        onDone: () -> Unit
    ) -> Unit,
    onOpenResellerDetail: (Long) -> Unit,
    onDeleteReseller: (resellerId: Long, onDone: () -> Unit) -> Unit,
    onClearMessages: () -> Unit,
    isSyncing: Boolean = false,
    onRefreshClick: () -> Unit = {},
    remoteBarangayKey: String = "",
    isDeletingBarangay: Boolean = false,
    deleteBarangayError: String? = null,
    onDeleteBarangay: (barangayId: Long, onDone: () -> Unit) -> Unit = { _, _ -> },
    onClearDeleteBarangayError: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var showAddResellerDialog by rememberSaveable { mutableStateOf(false) }
    var resellerToRemove by remember { mutableStateOf<ResellerEntity?>(null) }
    var editingPromo by remember { mutableStateOf<TicketPromoEntity?>(null) }
    var showPromoDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteBarangayDialog by rememberSaveable { mutableStateOf(false) }

    if (barangay == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Barangay") },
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
                Text("Barangay not found.", style = MaterialTheme.typography.bodyLarge)
            }
        }
        return
    }

    var barangayName by rememberSaveable(barangay.id) { mutableStateOf(barangay.name) }
    var remoteHostPort by rememberSaveable(barangay.id) { mutableStateOf(barangay.remoteHostPort) }
    var apiMode by rememberSaveable(barangay.id) { mutableStateOf(barangay.apiMode) }
    var apiUsername by rememberSaveable(barangay.id) { mutableStateOf(barangay.apiUsername) }
    var apiPassword by rememberSaveable(barangay.id) { mutableStateOf(barangay.apiPassword) }
    var passwordVisible by rememberSaveable(barangay.id) { mutableStateOf(false) }
    var hotspotServer by rememberSaveable(barangay.id) { mutableStateOf(barangay.hotspotServer) }
    var headerName by rememberSaveable(barangay.id) { mutableStateOf(barangay.hotspotHeaderName) }
    var codeLength by rememberSaveable(barangay.id) { mutableIntStateOf(barangay.voucherCodeLength) }
    var codeCharset by rememberSaveable(barangay.id) { mutableStateOf(barangay.voucherCodeCharset) }

    var inviteCodeCount by rememberSaveable(barangay.id) { mutableIntStateOf(1) }
    var presetCommissionInput by rememberSaveable(barangay.id) { mutableStateOf("20") }
    var creatorName by rememberSaveable(barangay.id) { mutableStateOf("Admin") }

    LaunchedEffect(barangay) {
        if (barangayName.isBlank()) barangayName = barangay.name
        if (remoteHostPort.isBlank()) remoteHostPort = barangay.remoteHostPort
    }

    val currentMonth = remember { MonthYearKey.current() }
    val dateFormatter = remember { SimpleDateFormat("MMM d, yyyy • hh:mm a", Locale.getDefault()) }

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = barangay.name,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("barangay_back_button")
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
                            .testTag("barangay_detail_refresh_button")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh barangay profiles"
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
                // Header Card with Barangay Name, Origin Badge, and Test Connection
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("barangay_header_card")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.LocationCity,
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
                                    text = barangay.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.testTag("barangay_origin_badge")
                                    ) {
                                        Text(
                                            text = "Origin: ${barangay.originLabel}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }

                                    Surface(
                                        color = statusBg,
                                        contentColor = statusFg,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isOnline) Color(0xFF22C55E) else Color(0xFFEF4444)
                                                    )
                                            )
                                            Text(
                                                text = barangay.connectionStatus,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (barangay.lastConnectionMessage.isNotBlank()) {
                            Text(
                                text = barangay.lastConnectionMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Button(
                            onClick = {
                                onTestConnection(
                                    barangay.id,
                                    remoteHostPort,
                                    apiMode,
                                    apiUsername,
                                    apiPassword
                                )
                            },
                            enabled = !isBusy,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("barangay_header_test_connection_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiFind,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Test Connection")
                        }
                    }
                }

                StatusBanner(
                    message = testMessage,
                    type = if (testIsError) BannerType.ERROR else BannerType.SUCCESS,
                    testTag = "barangay_test_banner"
                )

                StatusBanner(
                    message = feedbackMessage,
                    type = if (feedbackIsError) BannerType.ERROR else BannerType.SUCCESS,
                    testTag = "barangay_feedback_banner"
                )

                // Remote Access & Router Settings Section
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("barangay_router_settings_card")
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
                                    text = "Remote Access & Router Settings",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "Tunnel host:port, WireGuard/VPN IP, and RouterOS API",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedTextField(
                            value = barangayName,
                            onValueChange = {
                                barangayName = it
                                onClearMessages()
                            },
                            label = { Text("Barangay Name") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("barangay_name_input")
                        )

                        OutlinedTextField(
                            value = remoteHostPort,
                            onValueChange = {
                                remoteHostPort = it
                                onClearMessages()
                            },
                            label = { Text("Remote Host / IP & Port") },
                            placeholder = { Text("tunnel2.mozitechsvc.com:53760 or 10.10.10.1") },
                            supportingText = {
                                Text("Supports remote tunnels (host:port) or local/VPN IPs")
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("barangay_host_port_input")
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "API Mode & Port",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = apiMode == BarangayEntity.API_MODE_ROUTEROS_8728,
                                    onClick = {
                                        apiMode = BarangayEntity.API_MODE_ROUTEROS_8728
                                        onClearMessages()
                                    },
                                    label = { Text("RouterOS API (8728)") },
                                    modifier = Modifier.testTag("api_mode_8728_chip")
                                )
                                FilterChip(
                                    selected = apiMode == BarangayEntity.API_MODE_REST,
                                    onClick = {
                                        apiMode = BarangayEntity.API_MODE_REST
                                        onClearMessages()
                                    },
                                    label = { Text("REST API (HTTP/HTTPS)") },
                                    modifier = Modifier.testTag("api_mode_rest_chip")
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = apiUsername,
                                onValueChange = {
                                    apiUsername = it
                                    onClearMessages()
                                },
                                label = { Text("API Username") },
                                placeholder = { Text("voucher_hex") },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("barangay_api_username_input")
                            )
                            OutlinedTextField(
                                value = hotspotServer,
                                onValueChange = {
                                    hotspotServer = it
                                    onClearMessages()
                                },
                                label = { Text("Hotspot Server") },
                                placeholder = { Text("all") },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("barangay_hotspot_server_input")
                            )
                        }

                        PasswordField(
                            value = apiPassword,
                            onValueChange = {
                                apiPassword = it
                                onClearMessages()
                            },
                            label = "API Password",
                            passwordVisible = passwordVisible,
                            onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
                            imeAction = ImeAction.Next,
                            testTag = "barangay_api_password_input",
                            toggleTestTag = "barangay_api_password_toggle"
                        )

                        OutlinedTextField(
                            value = headerName,
                            onValueChange = {
                                headerName = it
                                onClearMessages()
                            },
                            label = { Text("Hotspot / Vendo Header Name") },
                            placeholder = { Text("e.g., R_WIFI") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("barangay_header_name_input")
                        )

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
                                    onClick = { if (codeLength > 4) codeLength-- },
                                    enabled = codeLength > 4 && !isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease length")
                                }
                                Text(
                                    text = "$codeLength",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                FilledTonalIconButton(
                                    onClick = { if (codeLength < 12) codeLength++ },
                                    enabled = codeLength < 12 && !isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase length")
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                AdminSettingsEntity.CHARSET_UPPER_ALPHANUMERIC to "Upper + Digits",
                                AdminSettingsEntity.CHARSET_UPPER_ALPHA to "Letters",
                                AdminSettingsEntity.CHARSET_NUMERIC to "Digits",
                                AdminSettingsEntity.CHARSET_LOWER_ALPHANUMERIC to "Lower + Digits"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = codeCharset == key,
                                    onClick = {
                                        codeCharset = key
                                        onClearMessages()
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                onSaveRouterSettings(
                                    barangay.id,
                                    barangayName,
                                    remoteHostPort,
                                    apiMode,
                                    apiUsername,
                                    apiPassword,
                                    hotspotServer,
                                    headerName,
                                    codeLength,
                                    codeCharset
                                )
                            },
                            enabled = !isBusy,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("save_barangay_router_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Save,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Save Router Settings")
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                        val activeResellersCount = barangayResellers.size
                        val hasActiveResellers = activeResellersCount > 0
                        if (hasActiveResellers) {
                            Surface(
                                color = ErrorContainerDark.copy(alpha = 0.55f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("delete_barangay_active_resellers_warning")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = ErrorRedDark,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Cannot delete barangay while $activeResellersCount active ${if (activeResellersCount == 1) "reseller is" else "resellers are"} assigned. Reassign or deactivate them first.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ErrorRedDark,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                onClearDeleteBarangayError()
                                showDeleteBarangayDialog = true
                            },
                            enabled = !isBusy && !isDeletingBarangay && !hasActiveResellers,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (hasActiveResellers) {
                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
                                }
                            ),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("delete_barangay_button")
                        ) {
                            if (isDeletingBarangay) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.error,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Deleting...")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Delete Barangay")
                            }
                        }
                    }
                }

                // Per-Barangay Ticket Prices & MikroTik Hotspot Profiles
                TicketPromosCard(
                    barangayName = barangay.name,
                    promos = barangayPromos,
                    isBusy = isBusy,
                    onAddClick = {
                        onClearMessages()
                        editingPromo = null
                        showPromoDialog = true
                    },
                    onEditClick = { promo ->
                        onClearMessages()
                        editingPromo = promo
                        showPromoDialog = true
                    },
                    onDeleteClick = { promo ->
                        onClearMessages()
                        onDeletePromo(promo.id)
                    }
                )

                // Activation Code Generator & Origin Display
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("barangay_activation_codes_card")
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
                                        imageVector = Icons.Rounded.ConfirmationNumber,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "Activation Code Generator",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "Origin: ${barangay.originLabel} • Tagged to every code",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        StatusBanner(
                            message = activationCodeError,
                            type = BannerType.ERROR,
                            testTag = "barangay_code_error_banner"
                        )
                        StatusBanner(
                            message = activationCodeSuccess,
                            type = BannerType.SUCCESS,
                            testTag = "barangay_code_success_banner"
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Codes to generate",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { if (inviteCodeCount > 1) inviteCodeCount-- },
                                    enabled = inviteCodeCount > 1 && !isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease")
                                }
                                Text(
                                    text = "$inviteCodeCount",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                                FilledTonalIconButton(
                                    onClick = { if (inviteCodeCount < 10) inviteCodeCount++ },
                                    enabled = inviteCodeCount < 10 && !isBusy,
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase")
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = presetCommissionInput,
                                onValueChange = { input ->
                                    val filtered = input.filter { it.isDigit() || it == '.' }
                                    if (filtered.count { it == '.' } <= 1) presetCommissionInput = filtered
                                },
                                label = { Text("Commission %") },
                                leadingIcon = { Icon(Icons.Rounded.Percent, contentDescription = null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = creatorName,
                                onValueChange = { creatorName = it },
                                label = { Text("Creator / Seller") },
                                leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                singleLine = true,
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.weight(1.2f)
                            )
                        }

                        Button(
                            onClick = {
                                onGenerateActivationCodes(
                                    inviteCodeCount,
                                    presetCommissionInput,
                                    barangay.id,
                                    barangay.originLabel,
                                    creatorName
                                )
                            },
                            enabled = !isBusy,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("barangay_generate_code_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (inviteCodeCount == 1) {
                                    "Generate Code for ${barangay.originLabel}"
                                } else {
                                    "Generate $inviteCodeCount Codes"
                                }
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                        if (barangayActivationCodes.isEmpty()) {
                            Text(
                                text = "No activation codes created in ${barangay.originLabel} yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                barangayActivationCodes.forEach { item ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("barangay_code_log_${item.code}")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = item.code,
                                                        fontFamily = JetBrainsMonoFontFamily,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    Surface(
                                                        color = if (item.isUsed) {
                                                            MaterialTheme.colorScheme.surfaceVariant
                                                        } else {
                                                            ApprovedGreenContainer
                                                        },
                                                        contentColor = if (item.isUsed) {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        } else {
                                                            ApprovedGreenContent
                                                        },
                                                        shape = RoundedCornerShape(50)
                                                    ) {
                                                        Text(
                                                            text = if (item.isUsed) "USED" else "UNUSED",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = "Origin: ${item.originBarangay.ifBlank { barangay.originLabel }} • By ${item.createdBy}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Text(
                                                    text = dateFormatter.format(Date(item.createdAt)) +
                                                        (item.usedByResellerName?.let { " • Used by $it" } ?: ""),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            FilledTonalButton(
                                                onClick = {
                                                    clipboardManager.setText(AnnotatedString(item.code))
                                                    onCopyActivationCode(item.code)
                                                },
                                                modifier = Modifier.minimumInteractiveComponentSize()
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = "Copy ${item.code}",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Barangay Resellers Section + "+ Add Reseller"
                ElevatedCard(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("barangay_resellers_card")
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Group,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Column {
                                    Text(
                                        text = "Resellers (${barangayResellers.size})",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Text(
                                        text = "Tap a reseller for monthly report",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    onClearMessages()
                                    showAddResellerDialog = true
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("barangay_add_reseller_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PersonAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Add Reseller")
                            }
                        }

                        if (barangayResellers.isEmpty()) {
                            Text(
                                text = "No resellers assigned to ${barangay.name} yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                barangayResellers.forEach { reseller ->
                                    val stats = remember(barangayOrders, reseller.id, currentMonth) {
                                        VoucherRepository.computeMonthlySummary(
                                            barangayOrders.filter { it.resellerId == reseller.id },
                                            currentMonth
                                        )
                                    }
                                    OutlinedCard(
                                        onClick = { onOpenResellerDetail(reseller.id) },
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .minimumInteractiveComponentSize()
                                            .testTag("barangay_reseller_row_${reseller.id}")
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
                                                    text = "${reseller.mobileNumber} • ${reseller.commissionRate.roundToInt()}% commission",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = "${stats.ticketsBought} bought (${stats.ticketsRedeemed} used) • ₱${"%,.0f".format(Locale.US, stats.grossSales)}",
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                IconButton(
                                                    onClick = {
                                                        onClearMessages()
                                                        resellerToRemove = reseller
                                                    },
                                                    enabled = !isBusy,
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("remove_barangay_reseller_button_${reseller.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Remove ${reseller.fullName}",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                                    contentDescription = "View ${reseller.fullName}",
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
        }
    }

    if (showAddResellerDialog) {
        AddBarangayResellerDialog(
            barangay = barangay,
            isBusy = isBusy,
            onDismiss = { showAddResellerDialog = false },
            onSave = { name, mobile, password, commission ->
                onAddResellerForBarangay(
                    name,
                    mobile,
                    password,
                    commission,
                    barangay.id
                ) {
                    showAddResellerDialog = false
                }
            }
        )
    }

    val removingReseller = resellerToRemove
    if (removingReseller != null) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) resellerToRemove = null },
            title = { Text("Remove Reseller?") },
            text = {
                Text(
                    text = "Remove ${removingReseller.fullName} (${removingReseller.mobileNumber}) from ${barangay.name}? " +
                        "Their account will be deleted and any pending requests will be removed.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteReseller(removingReseller.id) {
                            resellerToRemove = null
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
                    onClick = { resellerToRemove = null },
                    enabled = !isBusy,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showPromoDialog) {
        PromoEditorDialog(
            initialTitle = editingPromo?.title ?: "",
            initialPrice = editingPromo?.price,
            initialProfile = editingPromo?.mikrotikProfile ?: "",
            initialActive = editingPromo?.isActive ?: true,
            isEditing = editingPromo != null,
            isBusy = isBusy,
            onDismiss = { showPromoDialog = false },
            onSave = { title, priceInput, profile, isActive ->
                onSavePromo(
                    editingPromo?.id,
                    title,
                    priceInput,
                    profile,
                    isActive,
                    barangay.id
                ) {
                    showPromoDialog = false
                }
            }
        )
    }

    if (showDeleteBarangayDialog) {
        val displayKey = remoteBarangayKey.ifBlank { barangay.name }
        val activeResellersCount = barangayResellers.size
        val hasActiveResellers = activeResellersCount > 0
        val isPrimaryNode = barangay.name.trim().equals("masaga", ignoreCase = true) ||
            displayKey.trim().equals("masaga", ignoreCase = true)
        val isActiveOrPrimary = isOnline || isPrimaryNode

        AlertDialog(
            onDismissRequest = {
                if (!isDeletingBarangay) {
                    onClearDeleteBarangayError()
                    showDeleteBarangayDialog = false
                }
            },
            title = {
                Text("Delete \"${barangay.name}\"?")
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "This will permanently delete this barangay from the relay server and remove it from the local list.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = "Name: ${barangay.name}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Server ID / Key: $displayKey",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Router Host / IP: ${barangay.remoteHostPort.ifBlank { "Not configured" }}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    if (isActiveOrPrimary) {
                        Surface(
                            color = ErrorContainerDark.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("delete_barangay_active_warning")
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = ErrorRedDark,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = buildString {
                                        if (isPrimaryNode && isOnline) {
                                            append("Warning: \"${barangay.name}\" is an active ONLINE primary node. ")
                                        } else if (isPrimaryNode) {
                                            append("Warning: \"${barangay.name}\" appears to be a primary node. ")
                                        } else {
                                            append("Warning: This barangay is currently ONLINE and active. ")
                                        }
                                        append("Deleting it will disconnect its router settings and profiles for resellers.")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorRedDark,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (hasActiveResellers) {
                        Surface(
                            color = ErrorContainerDark.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("delete_barangay_dialog_resellers_blocked")
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = ErrorRedDark,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Cannot delete barangay while $activeResellersCount active ${if (activeResellersCount == 1) "reseller is" else "resellers are"} assigned. Reassign or deactivate them first.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ErrorRedDark,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (!deleteBarangayError.isNullOrBlank()) {
                        Surface(
                            color = ErrorContainerDark.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("delete_barangay_error_banner")
                        ) {
                            Text(
                                text = deleteBarangayError,
                                style = MaterialTheme.typography.bodySmall,
                                color = ErrorRedDark,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBarangay(barangay.id) {
                            showDeleteBarangayDialog = false
                        }
                    },
                    enabled = !isDeletingBarangay && !hasActiveResellers,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("confirm_delete_barangay_button")
                ) {
                    if (isDeletingBarangay) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onError,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Deleting...")
                    } else {
                        Text("Delete Barangay")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        onClearDeleteBarangayError()
                        showDeleteBarangayDialog = false
                    },
                    enabled = !isDeletingBarangay,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AddBarangayResellerDialog(
    barangay: BarangayEntity,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (fullName: String, mobileNumber: String, password: String, commission: String) -> Unit
) {
    var fullName by rememberSaveable { mutableStateOf("") }
    var mobileNumber by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var commissionInput by rememberSaveable { mutableStateOf("20") }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text("Add Reseller • ${barangay.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Pre-linked Origin: ${barangay.originLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }

                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name") },
                    placeholder = { Text("e.g., Juan Dela Cruz") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_reseller_name_input")
                )

                MobileNumberField(
                    value = mobileNumber,
                    onValueChange = { mobileNumber = it },
                    imeAction = ImeAction.Next,
                    testTag = "add_reseller_mobile_input"
                )

                PasswordField(
                    value = password,
                    onValueChange = { password = it },
                    label = "Initial Password",
                    passwordVisible = passwordVisible,
                    onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
                    imeAction = ImeAction.Next,
                    testTag = "add_reseller_password_input",
                    toggleTestTag = "add_reseller_password_toggle"
                )

                OutlinedTextField(
                    value = commissionInput,
                    onValueChange = { input ->
                        val filtered = input.filter { it.isDigit() || it == '.' }
                        if (filtered.count { it == '.' } <= 1) commissionInput = filtered
                    },
                    label = { Text("Commission %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_reseller_commission_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(fullName, mobileNumber, password, commissionInput) },
                enabled = !isBusy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_barangay_reseller_button")
            ) {
                Text("Create Reseller")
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
