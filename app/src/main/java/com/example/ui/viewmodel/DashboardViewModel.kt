package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.AuthResult
import com.example.data.repository.VoucherRepository
import com.example.util.StorageHelper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardUiState(
    val adminSettings: AdminSettingsEntity = AdminSettingsEntity(),
    val allPromos: List<TicketPromoEntity> = emptyList(),
    val activePromos: List<TicketPromoEntity> = emptyList(),
    val allResellers: List<ResellerEntity> = emptyList(),
    val allOrders: List<VoucherOrderEntity> = emptyList(),
    val currentReseller: ResellerEntity? = null,
    val resellerOrders: List<VoucherOrderEntity> = emptyList(),
    val isBusy: Boolean = false,
    val adminFeedbackMessage: String? = null,
    val adminFeedbackIsError: Boolean = false,
    val mikrotikTestMessage: String? = null,
    val mikrotikTestIsError: Boolean = false,
    val adminErrorAlert: String? = null,
    val resellerFeedbackMessage: String? = null,
    val resellerFeedbackIsError: Boolean = false,
    val pendingReceiptImagePath: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val repository: VoucherRepository
) : ViewModel() {

    private val activeResellerId = MutableStateFlow<Long?>(null)
    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultsSeeded()
        }

        viewModelScope.launch {
            combine(
                repository.adminSettingsFlow,
                repository.allPromosFlow,
                repository.activePromosFlow,
                repository.allResellersFlow,
                repository.allOrdersFlow
            ) { settings, allPromos, activePromos, resellers, orders ->
                AdminSnapshot(
                    settings = settings ?: AdminSettingsEntity(),
                    allPromos = allPromos,
                    activePromos = activePromos,
                    allResellers = resellers,
                    allOrders = orders
                )
            }.collect { snapshot ->
                _uiState.update { state ->
                    state.copy(
                        adminSettings = snapshot.settings,
                        allPromos = snapshot.allPromos,
                        activePromos = snapshot.activePromos,
                        allResellers = snapshot.allResellers,
                        allOrders = snapshot.allOrders
                    )
                }
            }
        }

        viewModelScope.launch {
            activeResellerId.flatMapLatest { id ->
                if (id == null) {
                    flowOf(Pair<ResellerEntity?, List<VoucherOrderEntity>>(null, emptyList()))
                } else {
                    combine(
                        repository.observeReseller(id),
                        repository.observeOrdersForReseller(id)
                    ) { reseller, orders ->
                        Pair(reseller, orders)
                    }
                }
            }.collect { (reseller, orders) ->
                _uiState.update { state ->
                    state.copy(
                        currentReseller = reseller,
                        resellerOrders = orders
                    )
                }
            }
        }
    }

    fun setActiveReseller(resellerId: Long?) {
        activeResellerId.value = resellerId
        _uiState.update {
            it.copy(
                resellerFeedbackMessage = null,
                resellerFeedbackIsError = false,
                pendingReceiptImagePath = null
            )
        }
    }

    fun clearAdminFeedback() {
        _uiState.update {
            it.copy(
                adminFeedbackMessage = null,
                adminFeedbackIsError = false,
                mikrotikTestMessage = null,
                mikrotikTestIsError = false
            )
        }
    }

    fun dismissAdminErrorAlert() {
        _uiState.update { it.copy(adminErrorAlert = null) }
    }

    fun clearResellerFeedback() {
        _uiState.update { it.copy(resellerFeedbackMessage = null, resellerFeedbackIsError = false) }
    }

    fun notifyResellerInfo(message: String) {
        _uiState.update { it.copy(resellerFeedbackMessage = message, resellerFeedbackIsError = false) }
    }

    fun uploadGcashQrImage(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, adminFeedbackMessage = null) }
            val result = StorageHelper.copyPickedImageToInternalStorage(
                context = context,
                sourceUri = uri,
                subDirName = "gcash",
                fileNamePrefix = "gcash_qr"
            )
            result.fold(
                onSuccess = { path ->
                    repository.saveGcashQrOnly(path)
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "GCash QR code image updated.",
                            adminFeedbackIsError = false
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = error.message ?: "Failed to load QR image.",
                            adminFeedbackIsError = true
                        )
                    }
                }
            )
        }
    }

    fun saveGcashDetails(accountName: String, accountNumber: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, adminFeedbackMessage = null) }
            when (val result = repository.saveGcashSettings(accountName, accountNumber, null)) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "GCash account details saved.",
                            adminFeedbackIsError = false
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = result.message,
                            adminFeedbackIsError = true
                        )
                    }
                }
            }
        }
    }

    fun saveMikrotikSettings(
        routerIp: String,
        username: String,
        password: String,
        hotspotHeaderName: String,
        hotspotServer: String,
        voucherCodeLength: Int,
        voucherCodeCharset: String
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    adminFeedbackMessage = null,
                    mikrotikTestMessage = null
                )
            }
            when (
                val result = repository.saveMikrotikSettings(
                    routerIp = routerIp,
                    username = username,
                    password = password,
                    hotspotHeaderName = hotspotHeaderName,
                    hotspotServer = hotspotServer,
                    voucherCodeLength = voucherCodeLength,
                    voucherCodeCharset = voucherCodeCharset
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "MikroTik router settings saved.",
                            adminFeedbackIsError = false
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = result.message,
                            adminFeedbackIsError = true
                        )
                    }
                }
            }
        }
    }

    fun testMikrotikConnection(
        routerIp: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    mikrotikTestMessage = null,
                    mikrotikTestIsError = false
                )
            }
            when (val result = repository.testMikrotikConnection(routerIp, username, password)) {
                is AuthResult.Success -> {
                    val info = result.data
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            mikrotikTestMessage = "Connected to ${info.boardName} (${info.version})!",
                            mikrotikTestIsError = false
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            mikrotikTestMessage = result.message,
                            mikrotikTestIsError = true
                        )
                    }
                }
            }
        }
    }

    fun savePromo(
        promoId: Long?,
        title: String,
        priceInput: String,
        mikrotikProfile: String,
        isActive: Boolean,
        onSuccess: () -> Unit
    ) {
        val parsedPrice = priceInput.trim().toDoubleOrNull()
        if (parsedPrice == null) {
            _uiState.update {
                it.copy(
                    adminFeedbackMessage = "Enter a valid ticket price.",
                    adminFeedbackIsError = true
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, adminFeedbackMessage = null) }
            when (
                val result = repository.savePromo(
                    promoId = promoId,
                    title = title,
                    price = parsedPrice,
                    mikrotikProfile = mikrotikProfile,
                    isActive = isActive
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Saved promo ${result.data.title}.",
                            adminFeedbackIsError = false
                        )
                    }
                    onSuccess()
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = result.message,
                            adminFeedbackIsError = true
                        )
                    }
                }
            }
        }
    }

    fun deletePromo(promoId: Long) {
        viewModelScope.launch {
            repository.deletePromo(promoId)
            _uiState.update {
                it.copy(
                    adminFeedbackMessage = "Ticket promo removed.",
                    adminFeedbackIsError = false
                )
            }
        }
    }

    fun updateResellerCommission(
        resellerId: Long,
        commissionInput: String,
        onSuccess: () -> Unit
    ) {
        val parsed = commissionInput.trim().toDoubleOrNull()
        if (parsed == null) {
            _uiState.update {
                it.copy(
                    adminFeedbackMessage = "Enter a valid commission percentage (0 to 100).",
                    adminFeedbackIsError = true
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, adminFeedbackMessage = null) }
            when (val result = repository.updateResellerCommission(resellerId, parsed)) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Reseller commission updated to ${parsed.toInt()}%.",
                            adminFeedbackIsError = false
                        )
                    }
                    onSuccess()
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = result.message,
                            adminFeedbackIsError = true
                        )
                    }
                }
            }
        }
    }

    fun approveOrder(orderId: Long) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    adminFeedbackMessage = null,
                    adminErrorAlert = null
                )
            }
            when (val result = repository.approveOrderAndGenerateTickets(orderId)) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Order #${result.data.id} approved! Created ${result.data.quantity} MikroTik vouchers (${result.data.mikrotikComment}).",
                            adminFeedbackIsError = false
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = result.message,
                            adminFeedbackIsError = true,
                            adminErrorAlert = result.message
                        )
                    }
                }
            }
        }
    }

    fun attachReceiptImage(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = StorageHelper.copyPickedImageToInternalStorage(
                context = context,
                sourceUri = uri,
                subDirName = "receipts",
                fileNamePrefix = "receipt"
            )
            result.fold(
                onSuccess = { path ->
                    _uiState.update {
                        it.copy(
                            pendingReceiptImagePath = path,
                            resellerFeedbackMessage = null,
                            resellerFeedbackIsError = false
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            resellerFeedbackMessage = error.message ?: "Failed to attach receipt image.",
                            resellerFeedbackIsError = true
                        )
                    }
                }
            )
        }
    }

    fun clearPendingReceiptImage() {
        _uiState.update { it.copy(pendingReceiptImagePath = null) }
    }

    fun submitPaymentOrder(
        promoId: Long,
        quantity: Int,
        gcashRefNumber: String,
        onSuccess: () -> Unit
    ) {
        val resellerId = activeResellerId.value ?: return
        val receiptPath = _uiState.value.pendingReceiptImagePath

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, resellerFeedbackMessage = null) }
            when (
                val result = repository.submitOrder(
                    resellerId = resellerId,
                    promoId = promoId,
                    quantity = quantity,
                    gcashRefNumber = gcashRefNumber,
                    receiptImagePath = receiptPath
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pendingReceiptImagePath = null,
                            resellerFeedbackMessage = "Payment confirmation submitted! Order #${result.data.id} is pending Admin approval.",
                            resellerFeedbackIsError = false
                        )
                    }
                    onSuccess()
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            resellerFeedbackMessage = result.message,
                            resellerFeedbackIsError = true
                        )
                    }
                }
            }
        }
    }

    fun downloadTicketFiles(context: Context, order: VoucherOrderEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = StorageHelper.exportVoucherStubPdfAndHtml(context, order)
            result.fold(
                onSuccess = { exported ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            resellerFeedbackMessage = "Saved ${exported.pdfFileName} & ${exported.htmlFileName} to ${exported.locationLabel}.",
                            resellerFeedbackIsError = false
                        )
                    }
                    StorageHelper.openOrSharePdf(context, exported.shareablePdfFile)
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            resellerFeedbackMessage = error.message ?: "Failed to generate voucher PDF.",
                            resellerFeedbackIsError = true
                        )
                    }
                }
            )
        }
    }

    private data class AdminSnapshot(
        val settings: AdminSettingsEntity,
        val allPromos: List<TicketPromoEntity>,
        val activePromos: List<TicketPromoEntity>,
        val allResellers: List<ResellerEntity>,
        val allOrders: List<VoucherOrderEntity>
    )
}

class DashboardViewModelFactory(
    private val repository: VoucherRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(DashboardViewModel::class.java)) {
            return DashboardViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
