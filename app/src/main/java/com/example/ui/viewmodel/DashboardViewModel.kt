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
import com.example.data.local.entity.VoucherCodeEntity
import com.example.data.local.entity.VoucherOrderEntity
import com.example.data.repository.AuthResult
import com.example.data.repository.CartItemRequest
import com.example.data.repository.MonthYearKey
import com.example.data.repository.MonthlySummaryStats
import com.example.data.repository.PromoDraft
import com.example.data.repository.VoucherRepository
import com.example.util.BluetoothPrinterDevice
import com.example.util.CommissionHelper
import com.example.util.EscPosThermalPrinter
import com.example.util.ResellerSessionStore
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
import org.json.JSONObject

data class OrderDraftState(
    val quantitiesByPromoId: Map<Long, Int> = emptyMap(),
    val showGcashSection: Boolean = false,
    val scrollPosition: Int = 0,
    val pendingScrollRestore: Int? = null,
    val isAwaitingFilePicker: Boolean = false
) {
    fun hasActiveDraft(): Boolean =
        quantitiesByPromoId.isNotEmpty() || showGcashSection
}

data class DashboardUiState(
    val adminSettings: AdminSettingsEntity = AdminSettingsEntity(),
    val allBarangays: List<BarangayEntity> = emptyList(),
    val allPromos: List<TicketPromoEntity> = emptyList(),
    val activePromos: List<TicketPromoEntity> = emptyList(),
    val allResellers: List<ResellerEntity> = emptyList(),
    val allOrders: List<VoucherOrderEntity> = emptyList(),
    val allVoucherCodes: List<VoucherCodeEntity> = emptyList(),
    val currentReseller: ResellerEntity? = null,
    val resellerOrders: List<VoucherOrderEntity> = emptyList(),
    val resellerVoucherCodes: List<VoucherCodeEntity> = emptyList(),
    val isSyncingTicketUsage: Boolean = false,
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
    val approvingOrderIds: Set<Long> = emptySet(),
    val orderDraft: OrderDraftState = OrderDraftState(),
    val isDeletingBarangay: Boolean = false,
    val deleteBarangayError: String? = null,
    val isLoadingResellerReport: Boolean = false,
    val resellerMonthlyReportSummary: MonthlySummaryStats? = null,
    val resellerMonthlyReportMonthKey: String? = null,
    val resellerMonthlyReportPurgedCount: Int = 0,
    val resellerMonthlyReportError: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val repository: VoucherRepository
) : ViewModel() {

    private val activeResellerId = MutableStateFlow<Long?>(null)
    private var resellerProfilesFetchSeq: Long = 0L
    private var lastLoadedProfilesResellerId: Long? = null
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
            repository.allVoucherCodesFlow.collect { codes ->
                _uiState.update { state -> state.copy(allVoucherCodes = codes) }
            }
        }

        viewModelScope.launch {
            activeResellerId.flatMapLatest { id ->
                if (id == null) {
                    flowOf(Triple<ResellerEntity?, List<VoucherOrderEntity>, List<VoucherCodeEntity>>(null, emptyList(), emptyList()))
                } else {
                    combine(
                        repository.observeReseller(id),
                        repository.observeOrdersForReseller(id),
                        repository.observeVoucherCodesForReseller(id)
                    ) { reseller, orders, codes ->
                        Triple(reseller, orders, codes)
                    }
                }
            }.collect { (reseller, orders, codes) ->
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
                        resellerOrders = orders,
                        resellerVoucherCodes = codes
                    )
                }
            }
        }
    }

    fun setActiveReseller(resellerId: Long?, context: Context? = null) {
        val previousId = activeResellerId.value
        val isSwitchingOrClearing = previousId != resellerId || resellerId == null
        activeResellerId.value = resellerId
        if (isSwitchingOrClearing) {
            resellerProfilesFetchSeq++
            lastLoadedProfilesResellerId = null
            if (resellerId == null) {
                ResellerSessionStore.clearSession()
                if (context != null) {
                    clearPersistedOrderDraft(context)
                }
            }
        }
        _uiState.update { state ->
            if (!isSwitchingOrClearing) {
                state
            } else {
                state.copy(
                    currentReseller = if (previousId != resellerId || resellerId == null) null else state.currentReseller,
                    resellerFeedbackMessage = null,
                    resellerFeedbackIsError = false,
                    pendingReceiptImagePath = null,
                    resellerProfiles = emptyList(),
                    isLoadingProfiles = true,
                    profilesLoadError = null,
                    orderDraft = OrderDraftState(),
                    isLoadingResellerReport = false,
                    resellerMonthlyReportSummary = null,
                    resellerMonthlyReportMonthKey = null,
                    resellerMonthlyReportPurgedCount = 0,
                    resellerMonthlyReportError = null
                )
            }
        }
    }

    fun beginResellerSession(context: Context? = null) {
        resellerProfilesFetchSeq++
        lastLoadedProfilesResellerId = null
        if (context != null) {
            clearPersistedOrderDraft(context)
        }
        _uiState.update {
            it.copy(
                resellerProfiles = emptyList(),
                isLoadingProfiles = true,
                profilesLoadError = null,
                resellerFeedbackMessage = null,
                resellerFeedbackIsError = false,
                pendingReceiptImagePath = null,
                orderDraft = OrderDraftState()
            )
        }
    }

    fun hasLoadedProfilesFor(resellerId: Long): Boolean {
        val state = _uiState.value
        return lastLoadedProfilesResellerId == resellerId &&
            state.resellerProfiles.isNotEmpty() &&
            !state.isLoadingProfiles &&
            state.profilesLoadError == null
    }

    fun shouldSkipResumeRefresh(context: Context): Boolean {
        val state = _uiState.value
        if (state.orderDraft.isAwaitingFilePicker || state.orderDraft.hasActiveDraft()) {
            return true
        }
        val prefs = context.getSharedPreferences(ORDER_DRAFT_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_AWAITING_PICKER, false)) {
            return true
        }
        val targetId = activeResellerId.value ?: state.currentReseller?.id
        if (targetId != null && prefs.getLong(KEY_RESELLER_ID, -1L) == targetId) {
            val savedQty = prefs.getString(KEY_QUANTITIES_JSON, "").orEmpty()
            val savedShowGcash = prefs.getBoolean(KEY_SHOW_GCASH, false)
            if (savedShowGcash || (savedQty.isNotBlank() && savedQty != "{}")) {
                return true
            }
        }
        return false
    }

    fun loadOrderDraft(context: Context, resellerId: Long) {
        val prefs = context.getSharedPreferences(ORDER_DRAFT_PREFS, Context.MODE_PRIVATE)
        val savedResellerId = prefs.getLong(KEY_RESELLER_ID, -1L)
        if (savedResellerId != resellerId) return

        val savedQuantities = runCatching {
            val raw = prefs.getString(KEY_QUANTITIES_JSON, "").orEmpty()
            if (raw.isBlank()) {
                emptyMap()
            } else {
                val obj = JSONObject(raw)
                var runningTotal = 0
                buildMap<Long, Int> {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        val promoId = key.toLongOrNull() ?: continue
                        val remaining = (VoucherRepository.MAX_TOTAL_TICKETS - runningTotal).coerceAtLeast(0)
                        if (remaining == 0) break
                        val qty = obj.optInt(key, 0).coerceIn(0, remaining)
                        if (qty > 0) {
                            put(promoId, qty)
                            runningTotal += qty
                        }
                    }
                }
            }
        }.getOrDefault(emptyMap())

        val savedShowGcash = prefs.getBoolean(KEY_SHOW_GCASH, false)
        val savedScrollPos = prefs.getInt(KEY_SCROLL_POS, 0).coerceAtLeast(0)
        val savedPendingRestore = if (prefs.contains(KEY_PENDING_SCROLL_RESTORE)) {
            prefs.getInt(KEY_PENDING_SCROLL_RESTORE, 0).coerceAtLeast(0)
        } else {
            null
        }
        val savedAwaitingPicker = prefs.getBoolean(KEY_AWAITING_PICKER, false)
        val savedReceiptPath = prefs.getString(KEY_RECEIPT_PATH, null)
            ?.takeIf { it.isNotBlank() && StorageHelper.safeExistingFile(it) != null }

        _uiState.update { state ->
            val currentDraft = state.orderDraft
            val mergedDraft = OrderDraftState(
                quantitiesByPromoId = currentDraft.quantitiesByPromoId.ifEmpty { savedQuantities },
                showGcashSection = currentDraft.showGcashSection || savedShowGcash,
                scrollPosition = if (currentDraft.scrollPosition > 0) currentDraft.scrollPosition else savedScrollPos,
                pendingScrollRestore = currentDraft.pendingScrollRestore
                    ?: savedPendingRestore
                    ?: savedScrollPos.takeIf { it > 0 && savedAwaitingPicker },
                isAwaitingFilePicker = currentDraft.isAwaitingFilePicker || savedAwaitingPicker
            )
            state.copy(
                orderDraft = mergedDraft,
                pendingReceiptImagePath = state.pendingReceiptImagePath ?: savedReceiptPath
            )
        }
    }

    fun updateDraftQuantity(context: Context, promoId: Long, quantity: Int) {
        _uiState.update { state ->
            val currentMap = state.orderDraft.quantitiesByPromoId
            val currentQty = currentMap[promoId] ?: 0
            val otherTotal = (currentMap.values.sum() - currentQty).coerceAtLeast(0)
            val maxForThisPromo = (VoucherRepository.MAX_TOTAL_TICKETS - otherTotal).coerceAtLeast(0)
            val clamped = quantity.coerceIn(0, maxForThisPromo)
            val updatedMap = currentMap.toMutableMap().apply {
                if (clamped == 0) remove(promoId) else put(promoId, clamped)
            }.toMap()
            val updatedDraft = state.orderDraft.copy(quantitiesByPromoId = updatedMap)
            persistOrderDraft(context, activeResellerId.value ?: state.currentReseller?.id, updatedDraft, state.pendingReceiptImagePath)
            state.copy(orderDraft = updatedDraft)
        }
    }

    fun setDraftShowGcash(context: Context, show: Boolean) {
        _uiState.update { state ->
            val updatedDraft = state.orderDraft.copy(showGcashSection = show)
            persistOrderDraft(context, activeResellerId.value ?: state.currentReseller?.id, updatedDraft, state.pendingReceiptImagePath)
            state.copy(orderDraft = updatedDraft)
        }
    }

    fun updateDraftScrollPosition(context: Context, scrollPosition: Int) {
        val safePos = scrollPosition.coerceAtLeast(0)
        val current = _uiState.value.orderDraft
        if (current.isAwaitingFilePicker || current.pendingScrollRestore != null || current.scrollPosition == safePos) return
        _uiState.update { state ->
            val updatedDraft = state.orderDraft.copy(scrollPosition = safePos)
            persistOrderDraft(context, activeResellerId.value ?: state.currentReseller?.id, updatedDraft, state.pendingReceiptImagePath)
            state.copy(orderDraft = updatedDraft)
        }
    }

    fun clearOrderDraft(context: Context, clearReceipt: Boolean = false) {
        clearPersistedOrderDraft(context)
        _uiState.update { state ->
            state.copy(
                orderDraft = OrderDraftState(),
                pendingReceiptImagePath = if (clearReceipt) null else state.pendingReceiptImagePath
            )
        }
    }

    fun pruneStaleDraftQuantities(context: Context, validPromoIds: Set<Long>) {
        if (validPromoIds.isEmpty()) return
        _uiState.update { state ->
            val currentMap = state.orderDraft.quantitiesByPromoId
            val filtered = currentMap.filterKeys { it in validPromoIds }
            if (filtered.size == currentMap.size) {
                state
            } else {
                val updatedDraft = state.orderDraft.copy(
                    quantitiesByPromoId = filtered,
                    showGcashSection = if (filtered.isEmpty()) false else state.orderDraft.showGcashSection
                )
                persistOrderDraft(context, activeResellerId.value ?: state.currentReseller?.id, updatedDraft, state.pendingReceiptImagePath)
                state.copy(orderDraft = updatedDraft)
            }
        }
    }

    fun markFilePickerLaunched(context: Context, currentScrollPosition: Int) {
        val safePos = currentScrollPosition.coerceAtLeast(0)
        _uiState.update { state ->
            val updatedDraft = state.orderDraft.copy(
                scrollPosition = safePos,
                pendingScrollRestore = safePos,
                isAwaitingFilePicker = true
            )
            persistOrderDraft(context, activeResellerId.value ?: state.currentReseller?.id, updatedDraft, state.pendingReceiptImagePath)
            state.copy(orderDraft = updatedDraft)
        }
    }

    fun onFilePickerReturned(context: Context) {
        _uiState.update { state ->
            val restoreTarget = state.orderDraft.pendingScrollRestore
                ?: state.orderDraft.scrollPosition.takeIf { it > 0 }
            val updatedDraft = state.orderDraft.copy(
                isAwaitingFilePicker = false,
                pendingScrollRestore = restoreTarget
            )
            persistOrderDraft(context, activeResellerId.value ?: state.currentReseller?.id, updatedDraft, state.pendingReceiptImagePath)
            state.copy(orderDraft = updatedDraft)
        }
    }

    fun consumePendingScrollRestore(context: Context) {
        _uiState.update { state ->
            if (state.orderDraft.pendingScrollRestore == null) {
                state
            } else {
                val updatedDraft = state.orderDraft.copy(pendingScrollRestore = null)
                persistOrderDraft(context, activeResellerId.value ?: state.currentReseller?.id, updatedDraft, state.pendingReceiptImagePath)
                state.copy(orderDraft = updatedDraft)
            }
        }
    }

    private fun persistOrderDraft(
        context: Context,
        resellerId: Long?,
        draft: OrderDraftState,
        receiptPath: String?
    ) {
        val prefs = context.getSharedPreferences(ORDER_DRAFT_PREFS, Context.MODE_PRIVATE)
        if (resellerId == null) return
        val json = JSONObject().apply {
            draft.quantitiesByPromoId.forEach { (id, qty) ->
                if (qty > 0) put(id.toString(), qty)
            }
        }
        prefs.edit().apply {
            putLong(KEY_RESELLER_ID, resellerId)
            putString(KEY_QUANTITIES_JSON, json.toString())
            putBoolean(KEY_SHOW_GCASH, draft.showGcashSection)
            putInt(KEY_SCROLL_POS, draft.scrollPosition.coerceAtLeast(0))
            if (draft.pendingScrollRestore != null) {
                putInt(KEY_PENDING_SCROLL_RESTORE, draft.pendingScrollRestore.coerceAtLeast(0))
            } else {
                remove(KEY_PENDING_SCROLL_RESTORE)
            }
            putBoolean(KEY_AWAITING_PICKER, draft.isAwaitingFilePicker)
            if (!receiptPath.isNullOrBlank()) {
                putString(KEY_RECEIPT_PATH, receiptPath)
            } else {
                remove(KEY_RECEIPT_PATH)
            }
            apply()
        }
    }

    private fun clearPersistedOrderDraft(context: Context) {
        context.getSharedPreferences(ORDER_DRAFT_PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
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

    fun refreshBarangayDetailFromServer(showFeedback: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val brResult = runCatching { repository.hydrateBarangaysOnly() }
            val resResult = runCatching { repository.hydrateResellersOnly() }
            runCatching { repository.hydrateActivationCodesOnly() }
            val (barangays, promos, brReached) = brResult.getOrDefault(Triple(0, 0, false))
            val (_, resReached) = resResult.getOrDefault(0 to false)
            val reached = brReached || resReached
            _uiState.update { state ->
                state.copy(
                    isSyncing = false,
                    adminFeedbackMessage = if (showFeedback) {
                        if (brReached) {
                            "Synced $barangays barangays and $promos profiles from server."
                        } else if (reached) {
                            "Synced resellers; could not refresh barangay profiles."
                        } else {
                            "Offline — showing cached local profiles."
                        }
                    } else state.adminFeedbackMessage,
                    adminFeedbackIsError = if (showFeedback) !brReached else state.adminFeedbackIsError
                )
            }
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
        showFeedback: Boolean = false,
        keepExistingWhileLoading: Boolean = true
    ) {
        val target = resellerOverride ?: _uiState.value.currentReseller ?: return
        val hadProfiles = _uiState.value.resellerProfiles.isNotEmpty()
        val preserveExisting = keepExistingWhileLoading && hadProfiles
        val seq = ++resellerProfilesFetchSeq
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncing = true,
                    isLoadingProfiles = if (preserveExisting) false else true,
                    profilesLoadError = if (preserveExisting) it.profilesLoadError else null,
                    resellerProfiles = if (preserveExisting) it.resellerProfiles else emptyList()
                )
            }
            val result = runCatching { repository.fetchLatestResellerProfiles(target) }
            if (seq != resellerProfilesFetchSeq) return@launch
            result.fold(
                onSuccess = { fetched ->
                    if (fetched.reachedServer) {
                        lastLoadedProfilesResellerId = target.id
                    }
                    _uiState.update { state ->
                        val baseReseller = fetched.syncedReseller ?: state.currentReseller?.takeIf { it.id == target.id } ?: target
                        val existingRate = state.currentReseller?.takeIf { it.id == target.id }?.commissionRate?.takeIf { it > 0.0 }
                            ?: target.commissionRate
                        val mergedReseller = baseReseller.copy(
                            commissionRate = CommissionHelper.mergeCommission(
                                existing = existingRate,
                                incoming = baseReseller.commissionRate,
                                allowExplicitZero = false
                            )
                        )
                        val nextProfiles = when {
                            fetched.reachedServer -> fetched.profiles
                            preserveExisting -> state.resellerProfiles
                            else -> emptyList()
                        }
                        val nextError = when {
                            fetched.reachedServer -> fetched.errorMessage
                            preserveExisting -> null
                            else -> fetched.errorMessage ?: "Unable to load latest ticket prices. Check your connection and tap Retry."
                        }
                        state.copy(
                            isSyncing = false,
                            isLoadingProfiles = false,
                            currentReseller = mergedReseller,
                            resellerProfiles = nextProfiles,
                            profilesLoadError = nextError,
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
                            resellerProfiles = if (preserveExisting) state.resellerProfiles else emptyList(),
                            profilesLoadError = if (preserveExisting) null else msg,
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
        val preserveExisting = _uiState.value.resellerProfiles.isNotEmpty()
        val seq = ++resellerProfilesFetchSeq
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncing = true,
                    isLoadingProfiles = if (preserveExisting) false else true,
                    profilesLoadError = if (preserveExisting) it.profilesLoadError else null,
                    resellerProfiles = if (preserveExisting) it.resellerProfiles else emptyList()
                )
            }
            val profilesResult = runCatching { repository.fetchLatestResellerProfiles(target) }
            if (seq == resellerProfilesFetchSeq) {
                profilesResult.fold(
                    onSuccess = { fetched ->
                        if (fetched.reachedServer) {
                            lastLoadedProfilesResellerId = target.id
                        }
                        _uiState.update { state ->
                            val baseReseller = fetched.syncedReseller ?: state.currentReseller?.takeIf { it.id == target.id } ?: target
                            val existingRate = state.currentReseller?.takeIf { it.id == target.id }?.commissionRate?.takeIf { it > 0.0 }
                                ?: target.commissionRate
                            val mergedReseller = baseReseller.copy(
                                commissionRate = CommissionHelper.mergeCommission(
                                    existing = existingRate,
                                    incoming = baseReseller.commissionRate,
                                    allowExplicitZero = false
                                )
                            )
                            val nextProfiles = when {
                                fetched.reachedServer -> fetched.profiles
                                preserveExisting -> state.resellerProfiles
                                else -> emptyList()
                            }
                            val nextError = when {
                                fetched.reachedServer -> fetched.errorMessage
                                preserveExisting -> null
                                else -> fetched.errorMessage ?: "Unable to load latest ticket prices. Check your connection and tap Retry."
                            }
                            state.copy(
                                isLoadingProfiles = false,
                                currentReseller = mergedReseller,
                                resellerProfiles = nextProfiles,
                                profilesLoadError = nextError
                            )
                        }
                    },
                    onFailure = { err ->
                        val msg = err.message?.takeIf { it.isNotBlank() }
                            ?: "Unable to load latest ticket prices. Check your connection and tap Retry."
                        _uiState.update { state ->
                            state.copy(
                                isLoadingProfiles = false,
                                resellerProfiles = if (preserveExisting) state.resellerProfiles else emptyList(),
                                profilesLoadError = if (preserveExisting) null else msg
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
                        val existingRate = state.currentReseller?.takeIf { it.id == target.id }?.commissionRate?.takeIf { it > 0.0 }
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

    fun refreshGcashFromServer(showFeedback: Boolean = false) {
        viewModelScope.launch {
            if (showFeedback) {
                _uiState.update { it.copy(isSyncing = true) }
            }
            val reached = runCatching { repository.hydrateGcashOnly() }.getOrDefault(false)
            if (showFeedback) {
                _uiState.update { state ->
                    state.copy(
                        isSyncing = false,
                        adminFeedbackMessage = if (reached) {
                            "GCash details refreshed from server."
                        } else {
                            "Offline — could not refresh GCash details."
                        },
                        adminFeedbackIsError = !reached
                    )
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
                    when (val saveResult = repository.saveGcashQrOnly(path)) {
                        is AuthResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    adminFeedbackMessage = "GCash QR code saved to server.",
                                    adminFeedbackIsError = false
                                )
                            }
                        }
                        is AuthResult.Error -> {
                            _uiState.update {
                                it.copy(
                                    isBusy = false,
                                    adminFeedbackMessage = saveResult.message,
                                    adminFeedbackIsError = true
                                )
                            }
                        }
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
                            adminFeedbackMessage = "GCash account details saved to server.",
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
                    val savedRate = result.data.commissionRate
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            adminFeedbackMessage = "Reseller commission saved to server: ${CommissionHelper.formatPercent(savedRate)}%.",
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

    fun getRemoteBarangayKey(barangay: BarangayEntity): String =
        repository.getRemoteBarangayKey(barangay)

    fun clearDeleteBarangayError() {
        _uiState.update { it.copy(deleteBarangayError = null) }
    }

    fun deleteBarangay(
        barangayId: Long,
        onSuccess: () -> Unit = {}
    ) {
        if (_uiState.value.isDeletingBarangay) return
        _uiState.update {
            it.copy(
                isDeletingBarangay = true,
                isBusy = true,
                deleteBarangayError = null,
                adminFeedbackMessage = null,
                adminFeedbackIsError = false
            )
        }
        viewModelScope.launch {
            try {
                when (val result = repository.deleteBarangay(barangayId)) {
                    is AuthResult.Success -> {
                        val removed = result.data
                        _uiState.update {
                            it.copy(
                                isDeletingBarangay = false,
                                isBusy = false,
                                deleteBarangayError = null,
                                adminFeedbackMessage = "Deleted barangay ${removed.name} from relay server.",
                                adminFeedbackIsError = false
                            )
                        }
                        onSuccess()
                    }
                    is AuthResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isDeletingBarangay = false,
                                isBusy = false,
                                deleteBarangayError = result.message,
                                adminFeedbackMessage = result.message,
                                adminFeedbackIsError = true
                            )
                        }
                    }
                }
            } finally {
                _uiState.update {
                    if (it.isDeletingBarangay) {
                        it.copy(isDeletingBarangay = false, isBusy = false)
                    } else {
                        it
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
                    _uiState.update { state ->
                        persistOrderDraft(
                            context = context,
                            resellerId = activeResellerId.value ?: state.currentReseller?.id,
                            draft = state.orderDraft,
                            receiptPath = path
                        )
                        state.copy(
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

    fun clearPendingReceiptImage(context: Context? = null) {
        _uiState.update { state ->
            if (context != null) {
                persistOrderDraft(
                    context = context,
                    resellerId = activeResellerId.value ?: state.currentReseller?.id,
                    draft = state.orderDraft,
                    receiptPath = null
                )
            }
            state.copy(pendingReceiptImagePath = null)
        }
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
        context: Context? = null,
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
                    if (context != null) {
                        clearPersistedOrderDraft(context)
                    }
                    _uiState.update {
                        it.copy(
                            isBusy = false,
                            pendingReceiptImagePath = null,
                            orderDraft = OrderDraftState(),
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

    fun syncTicketUsageForAdmin(barangayId: Long? = null, showFeedback: Boolean = true) {
        if (_uiState.value.isSyncingTicketUsage) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingTicketUsage = true) }
            val result = runCatching {
                repository.syncVoucherUsageFromMikrotik(barangayIdFilter = barangayId)
            }
            result.fold(
                onSuccess = { authResult ->
                    when (authResult) {
                        is AuthResult.Success -> {
                            val s = authResult.data
                            val msg = buildString {
                                if (s.barangaysChecked == 0 && s.newlyPurgedCount == 0) {
                                    append("No unsold tickets pending MikroTik usage sync.")
                                } else if (s.barangaysFailed > 0 && s.barangaysOnline == 0) {
                                    append("MikroTik sync offline/timed out — no tickets were changed or deleted.")
                                    s.errorMessage?.let { append(" ($it)") }
                                } else {
                                    append("Synced ${s.barangaysOnline}/${s.barangaysChecked} routers")
                                    append(" • ${s.movedToSoldCount} moved to Sold / Used")
                                    if (s.newlyPurgedCount > 0) {
                                        append(" • ${s.newlyPurgedCount} expired (>60d) purged")
                                    }
                                    if (s.barangaysFailed > 0) {
                                        append(" • ${s.barangaysFailed} offline (kept safely)")
                                    }
                                }
                            }
                            _uiState.update {
                                it.copy(
                                    isSyncingTicketUsage = false,
                                    adminFeedbackMessage = if (showFeedback) msg else it.adminFeedbackMessage,
                                    adminFeedbackIsError = if (showFeedback) (s.barangaysFailed > 0 && s.barangaysOnline == 0) else it.adminFeedbackIsError
                                )
                            }
                        }
                        is AuthResult.Error -> {
                            _uiState.update {
                                it.copy(
                                    isSyncingTicketUsage = false,
                                    adminFeedbackMessage = if (showFeedback) authResult.message else it.adminFeedbackMessage,
                                    adminFeedbackIsError = if (showFeedback) true else it.adminFeedbackIsError
                                )
                            }
                        }
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSyncingTicketUsage = false,
                            adminFeedbackMessage = if (showFeedback) {
                                "MikroTik sync failed safely — no tickets deleted. ${err.message.orEmpty()}".trim()
                            } else it.adminFeedbackMessage,
                            adminFeedbackIsError = if (showFeedback) true else it.adminFeedbackIsError
                        )
                    }
                }
            )
        }
    }

    fun syncTicketUsageForReseller(resellerId: Long?, showFeedback: Boolean = true) {
        if (resellerId == null || _uiState.value.isSyncingTicketUsage) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingTicketUsage = true) }
            val result = runCatching {
                repository.syncVoucherUsageFromMikrotik(resellerIdFilter = resellerId)
            }
            result.fold(
                onSuccess = { authResult ->
                    when (authResult) {
                        is AuthResult.Success -> {
                            val s = authResult.data
                            val msg = buildString {
                                if (s.barangaysChecked == 0 && s.newlyPurgedCount == 0) {
                                    append("All tickets are already up to date.")
                                } else if (s.barangaysFailed > 0 && s.barangaysOnline == 0) {
                                    append("Router offline/timed out — no tickets were changed or deleted.")
                                } else {
                                    append("Ticket usage updated • ${s.movedToSoldCount} moved to Sold / Used")
                                    if (s.newlyPurgedCount > 0) {
                                        append(" • ${s.newlyPurgedCount} expired (>60d) purged")
                                    }
                                    if (s.barangaysFailed > 0) {
                                        append(" • Router offline (tickets kept safely)")
                                    }
                                }
                            }
                            _uiState.update {
                                it.copy(
                                    isSyncingTicketUsage = false,
                                    resellerFeedbackMessage = if (showFeedback) msg else it.resellerFeedbackMessage,
                                    resellerFeedbackIsError = if (showFeedback) (s.barangaysFailed > 0 && s.barangaysOnline == 0) else it.resellerFeedbackIsError
                                )
                            }
                        }
                        is AuthResult.Error -> {
                            _uiState.update {
                                it.copy(
                                    isSyncingTicketUsage = false,
                                    resellerFeedbackMessage = if (showFeedback) authResult.message else it.resellerFeedbackMessage,
                                    resellerFeedbackIsError = if (showFeedback) true else it.resellerFeedbackIsError
                                )
                            }
                        }
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSyncingTicketUsage = false,
                            resellerFeedbackMessage = if (showFeedback) {
                                "Sync failed safely — no tickets deleted. ${err.message.orEmpty()}".trim()
                            } else it.resellerFeedbackMessage,
                            resellerFeedbackIsError = if (showFeedback) true else it.resellerFeedbackIsError
                        )
                    }
                }
            )
        }
    }

    fun loadResellerMonthlyReport(
        resellerOverride: ResellerEntity? = null,
        month: MonthYearKey = MonthYearKey.current()
    ) {
        val target = resellerOverride ?: _uiState.value.currentReseller ?: return
        val monthKeyId = "${month.year}-${month.monthZeroBased + 1}"
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingResellerReport = true,
                    resellerMonthlyReportError = null
                )
            }
            val result = runCatching { repository.fetchResellerMonthlyReport(target, month) }
            // Guard against stale response if reseller switched or logged out
            if (activeResellerId.value != null && activeResellerId.value != target.id) return@launch
            result.fold(
                onSuccess = { report ->
                    _uiState.update { state ->
                        state.copy(
                            isLoadingResellerReport = false,
                            resellerMonthlyReportSummary = report.summary,
                            resellerMonthlyReportMonthKey = if (report.summary != null) monthKeyId else state.resellerMonthlyReportMonthKey.takeIf { it != monthKeyId },
                            resellerMonthlyReportPurgedCount = if (report.summary != null) report.purgedCodesCount else 0,
                            resellerMonthlyReportError = report.errorMessage
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { state ->
                        state.copy(
                            isLoadingResellerReport = false,
                            resellerMonthlyReportError = err.message ?: "Unable to refresh monthly summary."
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

    companion object {
        private const val ORDER_DRAFT_PREFS = "order_draft_prefs"
        private const val KEY_RESELLER_ID = "reseller_id"
        private const val KEY_QUANTITIES_JSON = "quantities_json"
        private const val KEY_SHOW_GCASH = "show_gcash"
        private const val KEY_SCROLL_POS = "scroll_pos"
        private const val KEY_PENDING_SCROLL_RESTORE = "pending_scroll_restore"
        private const val KEY_AWAITING_PICKER = "awaiting_picker"
        private const val KEY_RECEIPT_PATH = "receipt_path"
    }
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
