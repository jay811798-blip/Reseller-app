package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.AdminSettingsEntity
import com.example.data.local.entity.BarangayEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.local.entity.TicketPromoEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.AuthResult
import com.example.data.repository.CartItemRequest
import com.example.data.repository.PromoDraft
import com.example.data.repository.VoucherRepository
import com.example.util.BluetoothPrinterDevice
import com.example.util.CommissionHelper
import com.example.util.EscPosThermalPrinter
import com.example.util.StorageHelper
import com.example.util.ThermalPaperWidth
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
    val allBarangays: List<BarangayEntity> = emptyList(),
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
    val barangayTestMessage: String? = null,
    val barangayTestIsError: Boolean = false,
    val adminErrorAlert: String? = null,
    val pendingFallbackOrderId: Long? = null,
    val resellerFeedbackMessage: String? = null,
    val resellerFeedbackIsError: Boolean = false,
    val pendingReceiptImagePath: String? = null,
    val selectedPrinterName: String? = null,
    val selectedPrinterAddress: String? = null,
    val thermalPaperWidth: ThermalPaperWidth = ThermalPaperWidth.MM_58,
    val isPrintingThermal: Boolean = false,
    val isSyncing: Boolean = false,
    val resellerProfiles: List<TicketPromoEntity> = emptyList(),
    val isLoadingProfiles: Boolean = true,
    val profilesLoadError: String? = null,
    val approvingOrderIds: Set<Long> = emptySet()
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val repository: VoucherRepository
) : ViewModel() {

    private val activeResellerId = MutableStateFlow<Long?>(null)
    private var resellerProfilesFetchSeq: Long = 0L
    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultsSeeded()
        }

        viewModelScope.launch {
            val baseFlow = combine(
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
            }
            combine(baseFlow, repository.allBarangaysFlow) { snapshot, barangays ->
                snapshot to barangays
            }.collect { (snapshot, barangays) ->
                _uiState.update { state ->
                    state.copy(
                        adminSettings = snapshot.settings,
                        allBarangays = barangays,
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
                    flowOf(null to emptyList<VoucherOrderEntity>())
                } else {
                    combine(
                        repository.observeReseller(id),
                        repository.observeOrdersForReseller(id)
                    ) { reseller, orders ->
                        reseller to orders
                    }
                }
            }.collect { (reseller, orders) ->
                _uiState.update { state ->
                    val mergedReseller = when {
                        reseller == null -> state.currentReseller?.takeIf { activeResellerId.value != null }
                        state.currentReseller != null && state.currentReseller.id == reseller.id ->
                            reseller.copy(
                                commissionRate = CommissionHelper.mergeCommission(
                                    existing = state.currentReseller.commissionRate,
                                    incoming = reseller.commissionRate,
                                    allowExplicitZero = false
                                )
                            )
                        else -> reseller
                    }
                    state.copy(
                        currentReseller = mergedReseller,
                        resellerOrders = orders
                    )
                }
            }
        }
    }

    fun setActiveReseller(resellerId: Long?) {
        val previousId = activeResellerId.value
        activeResellerId.value = resellerId
        if (previousId != resellerId || resellerId == null) {
            resellerProfilesFetchSeq++
        }
        _uiState.update { state ->
            state.copy(
                resellerFeedbackMessage = null,
                resellerFeedbackIsError = false,
                pendingReceiptImagePath = null,
                resellerProfiles = if (previousId != resellerId || resellerId == null) emptyList() else state.resellerProfiles,
                isLoadingProfiles = if (resellerId == null) true else if (previousId != resellerId) true else state.isLoadingProfiles,
                profilesLoadError = if (previousId != resellerId || resellerId == null) null else state.profilesLoadError
            )
        }
    }

    fun beginResellerSession() {
        resellerProfilesFetchSeq++
        _uiState.update {
            it.copy(
                resellerProfiles = emptyList(),
                isLoadingProfiles = true,
                profilesLoadError = null,
                resellerFeedbackMessage = null,
                resellerFeedbackIsError = false,
                pendingReceiptImagePath = null
            )
        }
    }

    fun hydrateAdminFromServer(showFeedback: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val result = runCatching { repository.hydrateForAdmin() }
            result.fold(
                onSuccess = { summary ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            adminFeedbackMessage = if (showFeedback) {
                                if (summary.reachedServer) {
                                    "Synced ${summary.barangaysSynced} barangays, ${summary.resellersSynced} resellers, ${summary.ordersSynced} orders."
                                } else {
                                    "Offline — showing cached local data."
                                }
                            } else state.adminFeedbackMessage,
                            adminFeedbackIsError = if (showFeedback) !summary.reachedServer else state.adminFeedbackIsError
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            adminFeedbackMessage = if (showFeedback) {
                                err.message ?: "Failed to sync from relay server."
                            } else state.adminFeedbackMessage,
                            adminFeedbackIsError = if (showFeedback) true else state.adminFeedbackIsError
                        )
                    }
                }
            )
        }
    }

    fun refreshBarangaysFromServer(showFeedback: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val result = runCatching { repository.hydrateBarangaysOnly() }
            result.fold(
                onSuccess = { (barangays, promos, reached) ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            adminFeedbackMessage = if (showFeedback) {
                                if (reached) {
                                    "Synced $barangays barangays and $promos profiles from server."
                                } else {
                                    "Offline — showing cached local profiles."
                                }
                            } else state.adminFeedbackMessage,
                            adminFeedbackIsError = if (showFeedback) !reached else state.adminFeedbackIsError
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            adminFeedbackMessage = if (showFeedback) {
                                err.message ?: "Failed to refresh barangay profiles."
                            } else state.adminFeedbackMessage,
                            adminFeedbackIsError = if (showFeedback) true else state.adminFeedbackIsError
                        )
                    }
                }
            )
        }
    }

    fun refreshResellersFromServer(showFeedback: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val result = runCatching { repository.hydrateResellersOnly() }
            result.fold(
                onSuccess = { (count, reached) ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            adminFeedbackMessage = if (showFeedback) {
                                if (reached) {
                                    "Synced $count resellers from server."
                                } else {
                                    "Offline — showing cached reseller data."
                                }
                            } else state.adminFeedbackMessage,
                            adminFeedbackIsError = if (showFeedback) !reached else state.adminFeedbackIsError
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            adminFeedbackMessage = if (showFeedback) {
                                err.message ?: "Failed to refresh reseller commission."
                            } else state.adminFeedbackMessage,
                            adminFeedbackIsError = if (showFeedback) true else state.adminFeedbackIsError
                        )
                    }
                }
            )
        }
    }

    fun refreshResellerProfiles(
        resellerOverride: ResellerEntity? = null,
        showFeedback: Boolean = false
    ) {
        val target = resellerOverride ?: _uiState.value.currentReseller ?: return
        val seq = ++resellerProfilesFetchSeq
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncing = true,
                    isLoadingProfiles = true,
                    profilesLoadError = null,
                    resellerProfiles = emptyList()
                )
            }
            val result = runCatching { repository.fetchLatestResellerProfiles(target) }
            if (seq != resellerProfilesFetchSeq) return@launch
            result.fold(
                onSuccess = { fetched ->
                    _uiState.update { state ->
                        val baseReseller = fetched.syncedReseller ?: state.currentReseller ?: target
                        val existingRate = state.currentReseller?.commissionRate?.takeIf { it > 0.0 }
                            ?: target.commissionRate
                        val mergedReseller = baseReseller.copy(
                            commissionRate = CommissionHelper.mergeCommission(
                                existing = existingRate,
                                incoming = baseReseller.commissionRate,
                                allowExplicitZero = false
                            )
                        )
                        state.copy(
                            isSyncing = false,
                            isLoadingProfiles = false,
                            currentReseller = mergedReseller,
                            resellerProfiles = if (fetched.reachedServer) fetched.profiles else emptyList(),
                            profilesLoadError = if (!fetched.reachedServer) {
                                fetched.errorMessage ?: "Unable to load latest ticket prices. Check your connection and tap Retry."
                            } else {
                                fetched.errorMessage
                            },
                            resellerFeedbackMessage = if (showFeedback) {
                                if (fetched.reachedServer) {
                                    "Loaded ${fetched.profiles.size} ticket profiles from server."
                                } else {
                                    fetched.errorMessage ?: "Offline — could not load latest ticket prices."
                                }
                            } else state.resellerFeedbackMessage,
                            resellerFeedbackIsError = if (showFeedback) !fetched.reachedServer else state.resellerFeedbackIsError
                        )
                    }
                },
                onFailure = { err ->
                    val msg = err.message?.takeIf { it.isNotBlank() }
                        ?: "Unable to load latest ticket prices. Check your connection and tap Retry."
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            isLoadingProfiles = false,
                            resellerProfiles = emptyList(),
                            profilesLoadError = msg,
                            resellerFeedbackMessage = if (showFeedback) msg else state.resellerFeedbackMessage,
                            resellerFeedbackIsError = if (showFeedback) true else state.resellerFeedbackIsError
                        )
                    }
                }
            )
        }
    }

    fun hydrateResellerFromServer(
        resellerOverride: ResellerEntity? = null,
        showFeedback: Boolean = false
    ) {
        val target = resellerOverride ?: _uiState.value.currentReseller ?: return
        val seq = ++resellerProfilesFetchSeq
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncing = true,
                    isLoadingProfiles = true,
                    profilesLoadError = null,
                    resellerProfiles = emptyList()
                )
            }
            val profilesResult = runCatching { repository.fetchLatestResellerProfiles(target) }
            if (seq == resellerProfilesFetchSeq) {
                profilesResult.fold(
                    onSuccess = { fetched ->
                        _uiState.update { state ->
                            val baseReseller = fetched.syncedReseller ?: state.currentReseller ?: target
                            val existingRate = state.currentReseller?.commissionRate?.takeIf { it > 0.0 }
                                ?: target.commissionRate
                            val mergedReseller = baseReseller.copy(
                                commissionRate = CommissionHelper.mergeCommission(
                                    existing = existingRate,
                                    incoming = baseReseller.commissionRate,
                                    allowExplicitZero = false
                                )
                            )
                            state.copy(
                                isLoadingProfiles = false,
                                currentReseller = mergedReseller,
                                resellerProfiles = if (fetched.reachedServer) fetched.profiles else emptyList(),
                                profilesLoadError = if (!fetched.reachedServer) {
                                    fetched.errorMessage ?: "Unable to load latest ticket prices. Check your connection and tap Retry."
                                } else {
                                    fetched.errorMessage
                                }
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = err.message?.takeIf { it.isNotBlank() }
                            ?: "Unable to load latest ticket prices. Check your connection and tap Retry."
                        _uiState.update { state ->
                            state.copy(
                                isLoadingProfiles = false,
                                resellerProfiles = emptyList(),
                                profilesLoadError = msg
                            )
                        }
                    }
                )
            }

            val result = runCatching { repository.hydrateForReseller(target) }
            if (seq != resellerProfilesFetchSeq) return@launch
            result.fold(
                onSuccess = { (refreshed, summary) ->
                    _uiState.update { state ->
                        val existingRate = state.currentReseller?.commissionRate?.takeIf { it > 0.0 }
                            ?: target.commissionRate
                        val safeReseller = refreshed.copy(
                            commissionRate = CommissionHelper.mergeCommission(
                                existing = existingRate,
                                incoming = refreshed.commissionRate,
                                allowExplicitZero = false
                            )
                        )
                        state.copy(
                            isSyncing = false,
                            currentReseller = safeReseller,
                            resellerFeedbackMessage = if (showFeedback) {
                                if (summary.reachedServer) {
                                    "Restored ${summary.ordersSynced} orders and latest promo rates."
                                } else {
                                    "Offline — could not load latest ticket prices."
                                }
                            } else state.resellerFeedbackMessage,
                            resellerFeedbackIsError = if (showFeedback) !summary.reachedServer else state.resellerFeedbackIsError
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { state ->
                        state.copy(
                            isSyncing = false,
                            resellerFeedbackMessage = if (showFeedback) {
                                err.message ?: "Failed to refresh from relay server."
                            } else state.resellerFeedbackMessage,
                            resellerFeedbackIsError = if (showFeedback) true else state.resellerFeedbackIsError
                        )
                    }
                }
            )
        }
    }

    fun clearAdminFeedback() {
        _uiState.update {
            it.copy(
                adminFeedbackMessage = null,
                adminFeedbackIsError = false,
                mikrotikTestMessage = null,
                mikrotikTestIsError = false,
                barangayTestMessage = null,
                barangayTestIsError = false
            )
        }
    }

    fun dismissAdminErrorAlert() {
        _uiState.update {
            it.copy(
                adminErrorAlert = null,
                pendingFallbackOrderId = null
            )
        }
    }

    fun clearResellerFeedback() {
        _uiState.update { it.copy(resellerFeedbackMessage = null, resellerFeedbackIsError = false) }
    }

    fun notifyResellerInfo(message: String) {
        _uiState.update { it.copy(resellerFeedbackMessage = message, resellerFeedbackIsError = false) }
    }

    fun addBarangay(
        name: String,
        remoteHostPort: String,
        apiMode: String,
        apiUsername: String,
        apiPassword: String,
        hotspotServer: String,
        hotspotHeaderName: String,
        voucherCodeLength: Int,
        initialPromos: List<PromoDraft>? = null,
        onSuccess: (BarangayEntity) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, adminFeedbackMessage = null) }
            when (
                val result = repository.addBarangay(
                    name = name,
                    remoteHostPort = remoteHostPort,
                    apiMode = apiMode,
                    apiUsername = apiUsername,
                    apiPassword = apiPassword,
                    hotspotServer = hotspotServer,
                    hotspotHeaderName = hotspotHeaderName,
                    voucherCodeLength = voucherCodeLength,
                    initialPromos = initialPromos
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Added ${result.data.name} (${result.data.remoteHostPort}).",
                            adminFeedbackIsError = false
                        )
                    }
                    onSuccess(result.data)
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

    fun updateBarangayRouterSettings(
        barangayId: Long,
        name: String,
        remoteHostPort: String,
        apiMode: String,
        apiUsername: String,
        apiPassword: String,
        hotspotServer: String,
        hotspotHeaderName: String,
        voucherCodeLength: Int,
        voucherCodeCharset: String
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    adminFeedbackMessage = null,
                    barangayTestMessage = null
                )
            }
            when (
                val result = repository.updateBarangayRouterSettings(
                    barangayId = barangayId,
                    name = name,
                    remoteHostPort = remoteHostPort,
                    apiMode = apiMode,
                    apiUsername = apiUsername,
                    apiPassword = apiPassword,
                    hotspotServer = hotspotServer,
                    hotspotHeaderName = hotspotHeaderName,
                    voucherCodeLength = voucherCodeLength,
                    voucherCodeCharset = voucherCodeCharset
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Saved router settings for ${result.data.name}.",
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

    fun testBarangayConnection(
        barangayId: Long,
        remoteHostPort: String,
        apiMode: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    barangayTestMessage = null,
                    barangayTestIsError = false
                )
            }
            when (
                val result = repository.testBarangayConnection(
                    barangayId = barangayId,
                    remoteHostPort = remoteHostPort,
                    apiMode = apiMode,
                    username = username,
                    password = password
                )
            ) {
                is AuthResult.Success -> {
                    val info = result.data
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            barangayTestMessage = "Online: ${info.boardName} (${info.version})",
                            barangayTestIsError = false
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            barangayTestMessage = result.message,
                            barangayTestIsError = true
                        )
                    }
                }
            }
        }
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
        barangayId: Long? = null,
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
                    isActive = isActive,
                    barangayId = barangayId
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
        onSuccess: () -> Unit = {}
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
                            adminFeedbackMessage = "Reseller commission updated to ${if (parsed % 1.0 == 0.0) parsed.toInt() else parsed}%.",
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

    fun deleteReseller(
        resellerId: Long,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, adminFeedbackMessage = null) }
            when (val result = repository.deleteReseller(resellerId)) {
                is AuthResult.Success -> {
                    val removed = result.data
                    val fromSuffix = removed.originBarangay.takeIf { it.isNotBlank() }?.let { " from $it" } ?: ""
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Removed reseller ${removed.fullName}$fromSuffix.",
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
        if (orderId in _uiState.value.approvingOrderIds) return
        _uiState.update {
            it.copy(
                approvingOrderIds = it.approvingOrderIds + orderId,
                isBusy = true,
                adminFeedbackMessage = null,
                adminErrorAlert = null,
                pendingFallbackOrderId = null
            )
        }
        viewModelScope.launch {
            try {
                when (val result = repository.approveOrderAndGenerateTickets(orderId)) {
                    is AuthResult.Success -> {
                        val origin = result.data.originBarangay.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                        _uiState.update {
                            it.copy(
                                isBusy = (it.approvingOrderIds - orderId).isNotEmpty(),
                                adminFeedbackMessage = "Order #${result.data.id}$origin approved! Created ${result.data.quantity} MikroTik vouchers.",
                                adminFeedbackIsError = false
                            )
                        }
                    }
                    is AuthResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isBusy = (it.approvingOrderIds - orderId).isNotEmpty(),
                                adminFeedbackMessage = result.message,
                                adminFeedbackIsError = true,
                                adminErrorAlert = result.message,
                                pendingFallbackOrderId = orderId
                            )
                        }
                    }
                }
            } finally {
                _uiState.update {
                    val remaining = it.approvingOrderIds - orderId
                    it.copy(
                        approvingOrderIds = remaining,
                        isBusy = remaining.isNotEmpty()
                    )
                }
            }
        }
    }

    fun approveOrderOfflinePreview(orderId: Long) {
        if (orderId in _uiState.value.approvingOrderIds) return
        _uiState.update {
            it.copy(
                approvingOrderIds = it.approvingOrderIds + orderId,
                isBusy = true,
                adminErrorAlert = null,
                pendingFallbackOrderId = null
            )
        }
        viewModelScope.launch {
            try {
                when (val result = repository.approveOrderOfflinePreview(orderId)) {
                    is AuthResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isBusy = (it.approvingOrderIds - orderId).isNotEmpty(),
                                adminFeedbackMessage = "Preview mode: Order #${result.data.id} approved offline with ${result.data.quantity} demo vouchers.",
                                adminFeedbackIsError = false
                            )
                        }
                    }
                    is AuthResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isBusy = (it.approvingOrderIds - orderId).isNotEmpty(),
                                adminFeedbackMessage = result.message,
                                adminFeedbackIsError = true
                            )
                        }
                    }
                }
            } finally {
                _uiState.update {
                    val remaining = it.approvingOrderIds - orderId
                    it.copy(
                        approvingOrderIds = remaining,
                        isBusy = remaining.isNotEmpty()
                    )
                }
            }
        }
    }

    fun rejectOrder(orderId: Long, reason: String? = null) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, adminFeedbackMessage = null) }
            when (val result = repository.rejectOrder(orderId, reason)) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Order #$orderId rejected.",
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
        onSuccess: () -> Unit
    ) {
        submitBatchPaymentOrder(
            items = listOf(CartItemRequest(promoId = promoId, quantity = quantity)),
            onSuccess = onSuccess
        )
    }

    fun submitBatchPaymentOrder(
        items: List<CartItemRequest>,
        onSuccess: () -> Unit
    ) {
        val resellerId = activeResellerId.value ?: return
        val receiptPath = _uiState.value.pendingReceiptImagePath

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, resellerFeedbackMessage = null) }
            when (
                val result = repository.submitBatchOrder(
                    resellerId = resellerId,
                    items = items,
                    gcashRefNumber = "",
                    receiptImagePath = receiptPath
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pendingReceiptImagePath = null,
                            resellerFeedbackMessage = "Combined order submitted! Order #${result.data.id} (${result.data.quantity} pcs) is pending Admin approval.",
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
        exportPrintableSheet(context, order, StorageHelper.SheetExportFormat.PDF)
    }

    fun exportPrintableSheet(
        context: Context,
        order: VoucherOrderEntity,
        format: StorageHelper.SheetExportFormat
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val result = StorageHelper.exportVoucherSheet(context, order, format)
            result.fold(
                onSuccess = { exported ->
                    val message = when (exported.format) {
                        StorageHelper.SheetExportFormat.PDF -> {
                            "Saved 4-column PDF (${exported.pdfFileName}) & HTML to ${exported.locationLabel}."
                        }
                        StorageHelper.SheetExportFormat.PNG -> {
                            val pagesText = if (exported.pageCount > 1) {
                                "${exported.pageCount} PNG pages"
                            } else {
                                exported.primaryFileName
                            }
                            "Saved 4-column PNG grid ($pagesText) to ${exported.locationLabel}."
                        }
                    }
                    val openResult = if (exported.format == StorageHelper.SheetExportFormat.PNG && exported.shareablePngFile != null) {
                        StorageHelper.openOrSharePng(context, exported.shareablePngFile)
                    } else {
                        StorageHelper.openOrSharePdf(context, exported.shareablePdfFile)
                    }
                    val finalMessage = if (openResult.isFailure) {
                        "$message No external viewer app installed; open it from your ${exported.locationLabel}."
                    } else {
                        message
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            resellerFeedbackMessage = finalMessage,
                            resellerFeedbackIsError = false
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            resellerFeedbackMessage = error.message ?: "Failed to generate printable sheet.",
                            resellerFeedbackIsError = true
                        )
                    }
                }
            )
        }
    }

    fun loadSavedPrinterPrefs(context: Context) {
        val savedPrinter = EscPosThermalPrinter.getSavedPrinter(context)
        val savedWidth = EscPosThermalPrinter.getSavedPaperWidth(context)
        _uiState.update {
            it.copy(
                selectedPrinterName = savedPrinter?.name,
                selectedPrinterAddress = savedPrinter?.address,
                thermalPaperWidth = savedWidth
            )
        }
    }

    fun selectThermalPrinter(context: Context, device: BluetoothPrinterDevice) {
        EscPosThermalPrinter.saveSelectedPrinter(context, device)
        _uiState.update {
            it.copy(
                selectedPrinterName = device.name,
                selectedPrinterAddress = device.address
            )
        }
    }

    fun setThermalPaperWidth(context: Context, width: ThermalPaperWidth) {
        EscPosThermalPrinter.savePaperWidth(context, width)
        _uiState.update { it.copy(thermalPaperWidth = width) }
    }

    fun testPrintThermalPrinter(
        context: Context,
        hotspotHeader: String,
        onComplete: (message: String, isError: Boolean) -> Unit
    ) {
        val address = _uiState.value.selectedPrinterAddress
        val printerName = _uiState.value.selectedPrinterName ?: "Thermal Printer"
        val width = _uiState.value.thermalPaperWidth
        if (address.isNullOrBlank()) {
            onComplete("Select a paired Bluetooth mini printer first.", true)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isPrintingThermal = true) }
            val bytes = EscPosThermalPrinter.buildTestPrintBytes(
                paperWidth = width,
                hotspotHeader = hotspotHeader,
                printerName = printerName
            )
            val result = EscPosThermalPrinter.sendBytesToPrinter(context, address, bytes)
            _uiState.update { it.copy(isPrintingThermal = false) }
            result.fold(
                onSuccess = {
                    onComplete("Test print sent to $printerName (${width.shortLabel}).", false)
                },
                onFailure = { err ->
                    onComplete(err.message ?: "Test print failed.", true)
                }
            )
        }
    }

    fun printOrderViaBluetooth(
        context: Context,
        order: VoucherOrderEntity,
        onComplete: (message: String, isError: Boolean) -> Unit
    ) {
        val address = _uiState.value.selectedPrinterAddress
        val printerName = _uiState.value.selectedPrinterName ?: "Thermal Printer"
        val width = _uiState.value.thermalPaperWidth
        if (address.isNullOrBlank()) {
            onComplete("Select a paired Bluetooth mini printer first.", true)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isPrintingThermal = true) }
            val bytes = EscPosThermalPrinter.buildOrderThermalBytes(
                order = order,
                paperWidth = width
            )
            val result = EscPosThermalPrinter.sendBytesToPrinter(context, address, bytes)
            result.fold(
                onSuccess = {
                    val count = order.stubEntries().size
                    _uiState.update {
                        it.copy(
                            isPrintingThermal = false,
                            resellerFeedbackMessage = "Printed $count vouchers on $printerName (${width.shortLabel}).",
                            resellerFeedbackIsError = false
                        )
                    }
                    onComplete("Printed $count vouchers cleanly.", false)
                },
                onFailure = { err ->
                    val errMsg = err.message ?: "Bluetooth printing failed."
                    _uiState.update {
                        it.copy(
                            isPrintingThermal = false,
                            resellerFeedbackMessage = errMsg,
                            resellerFeedbackIsError = true
                        )
                    }
                    onComplete(errMsg, true)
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
