package com.example.util

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.VoucherOrderEntity
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

enum class ThermalPaperWidth(
    val mm: Int,
    val charsPerLine: Int,
    val shortLabel: String,
    val detailLabel: String
) {
    MM_58(
        mm = 58,
        charsPerLine = 32,
        shortLabel = "58mm",
        detailLabel = "58mm Mini (32 cols)"
    ),
    MM_80(
        mm = 80,
        charsPerLine = 48,
        shortLabel = "80mm",
        detailLabel = "80mm Wide (48 cols)"
    )
}

data class BluetoothPrinterDevice(
    val name: String,
    val address: String,
    val isPaired: Boolean = true
)

object EscPosThermalPrinter {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private const val PREFS_NAME = "thermal_printer_prefs"
    private const val KEY_PRINTER_NAME = "selected_printer_name"
    private const val KEY_PRINTER_ADDRESS = "selected_printer_address"
    private const val KEY_PAPER_WIDTH_MM = "paper_width_mm"

    // Standard ESC/POS command sequences
    private val CMD_INIT = byteArrayOf(0x1B, 0x40)
    private val CMD_ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
    private val CMD_ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
    private val CMD_BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
    private val CMD_BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)
    private val CMD_TEXT_NORMAL = byteArrayOf(0x1D, 0x21, 0x00)
    private val CMD_TEXT_DOUBLE_WH = byteArrayOf(0x1D, 0x21, 0x11)
    private val CMD_FEED_2 = byteArrayOf(0x1B, 0x64, 0x02)
    private val CMD_FEED_4 = byteArrayOf(0x1B, 0x64, 0x04)

    fun saveSelectedPrinter(context: Context, device: BluetoothPrinterDevice) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PRINTER_NAME, device.name)
            .putString(KEY_PRINTER_ADDRESS, device.address)
            .apply()
    }

    fun getSavedPrinter(context: Context): BluetoothPrinterDevice? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val address = prefs.getString(KEY_PRINTER_ADDRESS, null)?.takeIf { it.isNotBlank() } ?: return null
        val name = prefs.getString(KEY_PRINTER_NAME, null).orEmpty().ifBlank { "Thermal Printer" }
        return BluetoothPrinterDevice(name = name, address = address, isPaired = true)
    }

    fun savePaperWidth(context: Context, width: ThermalPaperWidth) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PAPER_WIDTH_MM, width.mm)
            .apply()
    }

    fun getSavedPaperWidth(context: Context): ThermalPaperWidth {
        val mm = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PAPER_WIDTH_MM, ThermalPaperWidth.MM_58.mm)
        return if (mm == ThermalPaperWidth.MM_80.mm) ThermalPaperWidth.MM_80 else ThermalPaperWidth.MM_58
    }

    fun requiredBluetoothPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN
            )
        } else {
            emptyArray()
        }
    }

    fun hasBluetoothPermissions(context: Context): Boolean {
        return runCatching {
            requiredBluetoothPermissions().all { perm ->
                ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
            }
        }.getOrDefault(false)
    }

    fun getBluetoothAdapter(context: Context): BluetoothAdapter? {
        return runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            manager?.adapter
        }.getOrNull()
    }

    fun isBluetoothSupported(context: Context): Boolean {
        return getBluetoothAdapter(context) != null
    }

    fun isBluetoothAvailableAndEnabled(context: Context): Boolean {
        val adapter = getBluetoothAdapter(context) ?: return false
        return runCatching { adapter.isEnabled }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun getPairedPrinters(context: Context): List<BluetoothPrinterDevice> {
        if (!hasBluetoothPermissions(context)) return emptyList()
        val adapter = getBluetoothAdapter(context) ?: return emptyList()
        return runCatching {
            adapter.bondedDevices
                .orEmpty()
                .mapNotNull { device ->
                    val addr = runCatching { device.address }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: return@mapNotNull null
                    val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "BT Device ($addr)"
                    BluetoothPrinterDevice(
                        name = name,
                        address = addr,
                        isPaired = true
                    )
                }
                .sortedBy { it.name.lowercase(Locale.US) }
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(
        context: Context,
        onDeviceFound: (BluetoothPrinterDevice) -> Unit,
        onDiscoveryFinished: () -> Unit
    ): () -> Unit {
        val adapter = getBluetoothAdapter(context)
        val enabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
        if (adapter == null || !enabled || !hasBluetoothPermissions(context)) {
            onDiscoveryFinished()
            return {}
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                runCatching {
                    when (intent?.action) {
                        BluetoothDevice.ACTION_FOUND -> {
                            val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                            } else {
                                @Suppress("DEPRECATION")
                                intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                            }
                            val address = runCatching { device?.address }.getOrNull()
                            if (device != null && !address.isNullOrBlank()) {
                                val name = runCatching { device.name }.getOrNull()
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "BT Device ($address)"
                                onDeviceFound(
                                    BluetoothPrinterDevice(
                                        name = name,
                                        address = address,
                                        isPaired = runCatching {
                                            device.bondState == BluetoothDevice.BOND_BONDED
                                        }.getOrDefault(false)
                                    )
                                )
                            }
                        }
                        BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                            onDiscoveryFinished()
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }

        var receiverRegistered = false
        val started = runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            receiverRegistered = true
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            adapter.startDiscovery()
        }.getOrDefault(false)

        if (!started) {
            if (receiverRegistered) {
                runCatching { context.unregisterReceiver(receiver) }
                receiverRegistered = false
            }
            onDiscoveryFinished()
            return {}
        }

        return {
            runCatching {
                if (hasBluetoothPermissions(context) && adapter.isDiscovering) {
                    adapter.cancelDiscovery()
                }
            }
            if (receiverRegistered) {
                runCatching {
                    context.unregisterReceiver(receiver)
                    receiverRegistered = false
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun sendBytesToPrinter(
        context: Context,
        deviceAddress: String,
        bytes: ByteArray
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasBluetoothPermissions(context)) {
            return@withContext Result.failure(SecurityException("Bluetooth permission is required."))
        }
        val adapter = getBluetoothAdapter(context)
            ?: return@withContext Result.failure(IllegalStateException("Bluetooth is not supported on this device."))
        val isEnabled = runCatching { adapter.isEnabled }.getOrDefault(false)
        if (!isEnabled) {
            return@withContext Result.failure(IllegalStateException("Please turn on Bluetooth first."))
        }
        if (bytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No printable voucher data found."))
        }

        val device = runCatching { adapter.getRemoteDevice(deviceAddress) }.getOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid printer Bluetooth address."))

        runCatching {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
        }

        var socket: BluetoothSocket? = null
        return@withContext try {
            socket = try {
                device.createRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
            } catch (_: Throwable) {
                // Fallback for affordable 58mm/80mm thermal printers requiring insecure SPP RFCOMM
                device.createInsecureRfcommSocketToServiceRecord(SPP_UUID).also { it.connect() }
            }

            val out = socket.outputStream
            val chunkSize = 512
            var offset = 0
            while (offset < bytes.size) {
                val len = minOf(chunkSize, bytes.size - offset)
                out.write(bytes, offset, len)
                out.flush()
                offset += len
                if (offset < bytes.size) {
                    delay(20L)
                }
            }
            delay(150L)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(
                IOException(
                    "Could not print to Bluetooth printer: ${t.message ?: "Make sure the mini printer is powered on and within range."}",
                    t
                )
            )
        } finally {
            runCatching { socket?.close() }
        }
    }

    fun formatThermalPreviewLines(
        order: VoucherOrderEntity,
        paperWidth: ThermalPaperWidth
    ): List<String> {
        val entries = runCatching { order.stubEntries() }.getOrDefault(emptyList())
        if (entries.isEmpty()) return emptyList()

        val dashLine = "-".repeat(paperWidth.charsPerLine)
        val headerName = order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
        val barangayLine = order.originBarangay.takeIf { it.isNotBlank() }
        val commentLabel = order.mikrotikComment.ifBlank { "vc-${order.id}" }

        val first = entries.first()
        val duration = VoucherOrderEntity.extractDurationLabel(first.promoTitle)
            .ifBlank { first.promoTitle.ifBlank { "Hotspot" } }
        val safePrice = if (first.unitPrice.isFinite() && first.unitPrice >= 0.0) first.unitPrice else 0.0
        val priceText = formatThermalPrice(safePrice)

        return buildList {
            add(headerName)
            if (barangayLine != null) add(barangayLine)
            add(dashLine)
            add("VOUCHER CODE")
            add(first.code)
            add("Promo: $duration")
            add("Price: $priceText")
            add("WiFi: Connect & open browser")
            add("Enter code above to login")
            add("#1/${entries.size} | $commentLabel")
            add(dashLine)
        }
    }

    fun buildOrderThermalBytes(
        order: VoucherOrderEntity,
        paperWidth: ThermalPaperWidth
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val entries = runCatching { order.stubEntries() }.getOrDefault(emptyList())
        val dashLine = "-".repeat(paperWidth.charsPerLine)
        val headerName = sanitizeAscii(
            order.hotspotHeaderName.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER }
        )
        val barangayLine = order.originBarangay
            .takeIf { it.isNotBlank() }
            ?.let { sanitizeAscii(it) }
        val commentLabel = sanitizeAscii(order.mikrotikComment.ifBlank { "vc-${order.id}" })

        out.write(CMD_INIT)

        entries.forEachIndexed { idx, entry ->
            val duration = sanitizeAscii(
                VoucherOrderEntity.extractDurationLabel(entry.promoTitle).ifBlank { entry.promoTitle }
            )
            val priceText = sanitizeAscii(formatThermalPrice(entry.unitPrice))

            // Compact centered header
            out.write(CMD_ALIGN_CENTER)
            out.write(CMD_BOLD_ON)
            out.write(CMD_TEXT_NORMAL)
            out.writeLine(headerName)
            out.write(CMD_BOLD_OFF)
            if (barangayLine != null) {
                out.writeLine(barangayLine)
            }
            out.writeLine(dashLine)

            // Bold large Voucher Code
            out.writeLine("VOUCHER CODE")
            out.write(CMD_BOLD_ON)
            out.write(CMD_TEXT_DOUBLE_WH)
            out.writeLine(sanitizeAscii(entry.code))
            out.write(CMD_TEXT_NORMAL)
            out.write(CMD_BOLD_OFF)

            // Promo/Duration & Price
            out.writeLine("Promo: $duration")
            out.write(CMD_BOLD_ON)
            out.writeLine("Price: $priceText")
            out.write(CMD_BOLD_OFF)

            // Login portal guide & index
            out.writeLine("Connect WiFi -> Open browser")
            out.writeLine("#${idx + 1}/${entries.size} $commentLabel")

            // Dashed cut line between each voucher
            out.writeLine(dashLine)
            out.write(CMD_FEED_2)
        }

        out.write(CMD_ALIGN_LEFT)
        out.write(CMD_FEED_4)
        return out.toByteArray()
    }

    fun buildTestPrintBytes(
        paperWidth: ThermalPaperWidth,
        hotspotHeader: String,
        printerName: String
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val dashLine = "-".repeat(paperWidth.charsPerLine)
        val safeHeader = sanitizeAscii(hotspotHeader.ifBlank { AdminSettingsEntity.DEFAULT_HOTSPOT_HEADER })
        val safePrinter = sanitizeAscii(printerName.ifBlank { "Thermal Printer" })

        out.write(CMD_INIT)
        out.write(CMD_ALIGN_CENTER)
        out.write(CMD_BOLD_ON)
        out.write(CMD_TEXT_NORMAL)
        out.writeLine(safeHeader)
        out.writeLine("THERMAL PRINTER TEST")
        out.write(CMD_BOLD_OFF)
        out.writeLine(dashLine)
        out.writeLine("Paper: ${paperWidth.detailLabel}")
        out.writeLine("Device: ${safePrinter.take(paperWidth.charsPerLine)}")
        out.writeLine("Sample Voucher:")
        out.write(CMD_BOLD_ON)
        out.write(CMD_TEXT_DOUBLE_WH)
        out.writeLine("TEST-8899")
        out.write(CMD_TEXT_NORMAL)
        out.write(CMD_BOLD_OFF)
        out.writeLine("Promo: 3 Hours | PHP 10.00")
        out.writeLine("Connect WiFi -> Open browser")
        out.writeLine(dashLine)
        out.write(CMD_ALIGN_LEFT)
        out.write(CMD_FEED_4)
        return out.toByteArray()
    }

    private fun formatThermalPrice(unitPrice: Double): String {
        return "PHP ${"%.2f".format(Locale.US, unitPrice)}"
    }

    private fun sanitizeAscii(raw: String): String {
        return raw
            .replace("₱", "PHP ")
            .replace("•", "-")
            .replace("→", "->")
            .map { ch -> if (ch.code in 32..126) ch else ' ' }
            .joinToString("")
            .trim()
    }

    private fun ByteArrayOutputStream.writeLine(line: String) {
        write(line.toByteArray(Charsets.US_ASCII))
        write(0x0A)
    }
}
