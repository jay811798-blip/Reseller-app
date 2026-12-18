package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.BluetoothPrinterDevice
import com.example.util.EscPosThermalPrinter
import com.example.util.ThermalPaperWidth

@Composable
fun PrintableSheetExportDialog(
    order: VoucherOrderEntity,
    isBusy: Boolean,
    onExportPdf: () -> Unit,
    onExportPng: () -> Unit,
    onDismiss: () -> Unit
) {
    val stubCount = remember(order.id, order.batchItemsJson, order.generatedCodes) {
        runCatching { order.stubEntries().size }.getOrDefault(0)
    }
    val pages = ((stubCount - 1).coerceAtLeast(0) / 40) + 1
    val headerName = order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
    val barangay = order.originBarangay.ifBlank { "Hotspot" }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.GridView,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Printable Voucher Sheet",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Text(
                            text = "4-Column Cut-Ready Grid ($stubCount tickets • $pages ${if (pages == 1) "page" else "pages"})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Header: $headerName • $barangay",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Each dashed card includes Header, Voucher Code, Promo/Duration, Price, and WiFi Login Portal instructions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Button(
                    onClick = onExportPdf,
                    enabled = !isBusy && stubCount > 0,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("export_sheet_pdf_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save & Share PDF Sheet (A4)")
                }

                OutlinedButton(
                    onClick = onExportPng,
                    enabled = !isBusy && stubCount > 0,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("export_sheet_png_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save & Share PNG Grid Image")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Close")
            }
        }
    )
}

@Composable
fun BluetoothThermalPrinterDialog(
    order: VoucherOrderEntity,
    selectedPrinterAddress: String?,
    selectedPrinterName: String?,
    paperWidth: ThermalPaperWidth,
    isPrinting: Boolean,
    onSelectPrinter: (BluetoothPrinterDevice) -> Unit,
    onSelectPaperWidth: (ThermalPaperWidth) -> Unit,
    onTestPrint: (hotspotHeader: String, onResult: (String, Boolean) -> Unit) -> Unit,
    onPrintOrder: (onResult: (String, Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val stubCount = remember(order.id, order.batchItemsJson, order.generatedCodes) {
        runCatching { order.stubEntries().size }.getOrDefault(0)
    }
    val headerName = order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
    val isBtSupported = remember { EscPosThermalPrinter.isBluetoothSupported(context) }

    var hasBtPermission by remember {
        mutableStateOf(EscPosThermalPrinter.hasBluetoothPermissions(context))
    }
    var isScanning by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    val printers = remember { mutableStateListOf<BluetoothPrinterDevice>() }
    var stopDiscoveryCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun refreshPairedPrinters() {
        runCatching {
            val paired = EscPosThermalPrinter.getPairedPrinters(context)
            printers.clear()
            printers.addAll(paired)
            if (selectedPrinterAddress == null && paired.isNotEmpty()) {
                onSelectPrinter(paired.first())
            }
        }.onFailure { err ->
            statusMessage = err.message ?: "Unable to read paired Bluetooth printers."
            statusIsError = true
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.all { it }
        hasBtPermission = granted || EscPosThermalPrinter.hasBluetoothPermissions(context)
        if (hasBtPermission) {
            refreshPairedPrinters()
            statusMessage = null
            statusIsError = false
        } else {
            statusMessage = "Bluetooth permission is required to scan and connect mini printers."
            statusIsError = true
        }
    }

    LaunchedEffect(hasBtPermission, isBtSupported) {
        if (!isBtSupported) {
            statusMessage = "Bluetooth is not supported on this device."
            statusIsError = true
        } else if (hasBtPermission) {
            refreshPairedPrinters()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { stopDiscoveryCallback?.invoke() }
            stopDiscoveryCallback = null
        }
    }

    val previewLines = remember(
        order.id,
        order.batchItemsJson,
        order.generatedCodes,
        order.unitPrice,
        paperWidth
    ) {
        runCatching {
            EscPosThermalPrinter.formatThermalPreviewLines(order, paperWidth)
        }.getOrDefault(emptyList())
    }

    AlertDialog(
        onDismissRequest = {
            stopDiscoveryCallback?.invoke()
            stopDiscoveryCallback = null
            onDismiss()
        },
        icon = {
            Icon(
                imageVector = Icons.Rounded.Bluetooth,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "Bluetooth Thermal Printer",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                StatusBanner(
                    message = statusMessage,
                    type = if (statusIsError) BannerType.ERROR else BannerType.SUCCESS,
                    testTag = "thermal_modal_status_banner"
                )

                // Paper width selector: 58mm vs 80mm
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Paper Width",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ThermalPaperWidth.entries.forEach { width ->
                            val selected = paperWidth == width
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectPaperWidth(width) },
                                label = {
                                    Text(
                                        text = width.detailLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("paper_width_${width.mm}mm_chip")
                            )
                        }
                    }
                }

                // Bluetooth permissions & paired/scanned printer list
                if (!isBtSupported) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Bluetooth hardware is unavailable on this device. Use Download / Save Printable Sheet instead.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else if (!hasBtPermission) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(
                                text = "Allow Nearby Devices / Bluetooth access to select your 58mm or 80mm mini thermal printer.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = {
                                    val perms = EscPosThermalPrinter.requiredBluetoothPermissions()
                                    if (perms.isEmpty()) {
                                        hasBtPermission = true
                                        refreshPairedPrinters()
                                    } else {
                                        runCatching {
                                            btPermissionLauncher.launch(perms)
                                        }.onFailure { err ->
                                            statusMessage = err.message ?: "Unable to request Bluetooth permissions."
                                            statusIsError = true
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("grant_bluetooth_permission_button")
                            ) {
                                Text("Allow Bluetooth Access")
                            }
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Select Printer (${printers.size})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(
                                onClick = {
                                    refreshPairedPrinters()
                                    if (!EscPosThermalPrinter.isBluetoothAvailableAndEnabled(context)) {
                                        statusMessage = "Turn on Bluetooth to discover mini printers."
                                        statusIsError = true
                                        return@OutlinedButton
                                    }
                                    runCatching { stopDiscoveryCallback?.invoke() }
                                    isScanning = true
                                    statusMessage = "Scanning for nearby Bluetooth printers..."
                                    statusIsError = false
                                    stopDiscoveryCallback = runCatching {
                                        EscPosThermalPrinter.startDiscovery(
                                            context = context,
                                            onDeviceFound = { found ->
                                                if (printers.none { it.address == found.address }) {
                                                    printers.add(found)
                                                }
                                            },
                                            onDiscoveryFinished = {
                                                isScanning = false
                                                if (printers.isEmpty()) {
                                                    statusMessage = "No printers found. Pair your 58mm/80mm printer in Android Bluetooth Settings first."
                                                    statusIsError = true
                                                } else {
                                                    statusMessage = null
                                                }
                                            }
                                        )
                                    }.getOrElse { err ->
                                        isScanning = false
                                        statusMessage = err.message ?: "Bluetooth scan failed."
                                        statusIsError = true
                                        null
                                    }
                                },
                                enabled = !isPrinting,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("scan_bluetooth_printers_button")
                            ) {
                                Icon(
                                    imageVector = if (isScanning) {
                                        Icons.Rounded.BluetoothSearching
                                    } else {
                                        Icons.Rounded.Refresh
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isScanning) "Scanning..." else "Scan")
                            }
                        }
                    }

                    if (printers.isEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No paired Bluetooth printers found. Pair your 58mm/80mm printer (e.g., RPP02N, MPT-II, Xprinter) in Bluetooth Settings or tap Scan.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            printers.forEach { device ->
                                val isSelected = device.address == selectedPrinterAddress
                                OutlinedCard(
                                    onClick = {
                                        onSelectPrinter(device)
                                        statusMessage = null
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                        }
                                    ),
                                    colors = CardDefaults.outlinedCardColors(
                                        containerColor = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                        } else {
                                            MaterialTheme.colorScheme.surface
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("bt_printer_item_${device.address}")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = device.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${device.address} • ${if (device.isPaired) "Paired" else "Nearby"}",
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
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
                }

                // Receipt layout preview
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${paperWidth.shortLabel} Continuous Receipt Preview (${stubCount}x):",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        color = Color.White,
                        contentColor = Color.Black,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFCBD5E1)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("thermal_receipt_preview")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White)
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            previewLines.forEachIndexed { idx, line ->
                                val isCodeLine = idx == 4 || (idx == 3 && order.originBarangay.isBlank())
                                Text(
                                    text = line,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = if (isCodeLine) 15.sp else 10.sp,
                                    fontWeight = if (isCodeLine || idx == 0) FontWeight.Bold else FontWeight.Normal,
                                    color = Color.Black,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))

                // Test Print + Print All Vouchers
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = {
                            onTestPrint(headerName) { msg, err ->
                                statusMessage = msg
                                statusIsError = err
                            }
                        },
                        enabled = isBtSupported && hasBtPermission && !selectedPrinterAddress.isNullOrBlank() && !isPrinting,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("thermal_test_print_button")
                    ) {
                        Text("Test Print")
                    }

                    Button(
                        onClick = {
                            onPrintOrder { msg, err ->
                                statusMessage = msg
                                statusIsError = err
                                if (!err) {
                                    onDismiss()
                                }
                            }
                        },
                        enabled = isBtSupported && hasBtPermission && !selectedPrinterAddress.isNullOrBlank() && !isPrinting && stubCount > 0,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("print_all_vouchers_button")
                    ) {
                        if (isPrinting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Print,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Print ($stubCount)")
                        }
                    }
                }

                if (!selectedPrinterName.isNullOrBlank()) {
                    Text(
                        text = "Active printer: $selectedPrinterName (${paperWidth.shortLabel})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = {
                    stopDiscoveryCallback?.invoke()
                    stopDiscoveryCallback = null
                    onDismiss()
                },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Close")
            }
        }
    )
}
