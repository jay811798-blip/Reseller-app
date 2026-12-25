package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.screens.AdminBarangayDetailScreen
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AdminLoginScreen
import com.example.ui.screens.AdminResellerDetailScreen
import com.example.ui.screens.ResellerDashboardScreen
import com.example.ui.screens.ResellerLoginScreen
import com.example.ui.screens.ResellerRegistrationScreen
import com.example.ui.screens.RoleSelectionScreen
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.DashboardViewModel

object AppRoutes {
    const val ROLE_SELECTION = "role_selection"
    const val ADMIN_LOGIN = "admin_login"
    const val RESELLER_LOGIN = "reseller_login"
    const val RESELLER_REGISTER = "reseller_register"
    const val ADMIN_DASHBOARD = "admin_dashboard"
    const val ADMIN_BARANGAY_DETAIL = "admin_barangay/{barangayId}"
    const val ADMIN_RESELLER_DETAIL = "admin_reseller/{resellerId}"
    const val RESELLER_DASHBOARD = "reseller_dashboard"

    fun barangayDetail(barangayId: Long): String = "admin_barangay/$barangayId"
    fun resellerDetail(resellerId: Long): String = "admin_reseller/$resellerId"
}

@Composable
fun HotspotVoucherNavHost(
    authViewModel: AuthViewModel,
    dashboardViewModel: DashboardViewModel,
    navController: NavHostController = rememberNavController(),
    modifier: Modifier = Modifier
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    NavHost(
        navController = navController,
        startDestination = AppRoutes.ROLE_SELECTION,
        modifier = modifier
    ) {
        composable(AppRoutes.ROLE_SELECTION) {
            RoleSelectionScreen(
                onAdminLoginClick = {
                    authViewModel.clearAdminLoginError()
                    navController.navigate(AppRoutes.ADMIN_LOGIN)
                },
                onResellerLoginClick = {
                    authViewModel.clearResellerLoginMessages()
                    navController.navigate(AppRoutes.RESELLER_LOGIN)
                }
            )
        }

        composable(AppRoutes.ADMIN_LOGIN) {
            LaunchedEffect(Unit) {
                authViewModel.refreshAdminCredentialsFromServer()
            }
            AdminLoginScreen(
                isLoading = authState.isLoading,
                isDefaultPasswordActive = authState.isDefaultAdminPasswordActive,
                errorMessage = authState.adminLoginError,
                onBackClick = {
                    authViewModel.clearAdminLoginError()
                    navController.popBackStack()
                },
                onLoginClick = { mobile, password ->
                    authViewModel.loginAdmin(mobile, password) {
                        dashboardViewModel.clearAdminFeedback()
                        dashboardViewModel.hydrateAdminFromServer()
                        navController.navigate(AppRoutes.ADMIN_DASHBOARD) {
                            popUpTo(AppRoutes.ROLE_SELECTION) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                },
                onInputChanged = { authViewModel.clearAdminLoginError() }
            )
        }

        composable(AppRoutes.RESELLER_LOGIN) {
            ResellerLoginScreen(
                isLoading = authState.isLoading,
                errorMessage = authState.resellerLoginError,
                successMessage = authState.resellerLoginSuccessMessage,
                onBackClick = {
                    authViewModel.clearResellerLoginMessages()
                    navController.popBackStack()
                },
                onLoginClick = { mobile, password ->
                    authViewModel.loginReseller(mobile, password) {
                        dashboardViewModel.beginResellerSession(context)
                        navController.navigate(AppRoutes.RESELLER_DASHBOARD) {
                            popUpTo(AppRoutes.ROLE_SELECTION) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                },
                onRegisterHereClick = {
                    authViewModel.clearResellerLoginMessages()
                    authViewModel.clearResellerRegistrationError()
                    navController.navigate(AppRoutes.RESELLER_REGISTER)
                },
                onInputChanged = { authViewModel.clearResellerLoginMessages() }
            )
        }

        composable(AppRoutes.RESELLER_REGISTER) {
            ResellerRegistrationScreen(
                isLoading = authState.isLoading,
                errorMessage = authState.resellerRegistrationError,
                onBackClick = {
                    authViewModel.clearResellerRegistrationError()
                    navController.popBackStack()
                },
                onCreateAccountClick = { fullName, mobile, password, confirmPassword, activationCode ->
                    authViewModel.registerReseller(
                        fullName = fullName,
                        mobileNumber = mobile,
                        password = password,
                        confirmPassword = confirmPassword,
                        activationCode = activationCode
                    ) {
                        navController.popBackStack()
                    }
                },
                onInputChanged = { authViewModel.clearResellerRegistrationError() }
            )
        }

        composable(AppRoutes.ADMIN_DASHBOARD) {
            LaunchedEffect(Unit) {
                if (!dashboardState.isSyncing) {
                    dashboardViewModel.hydrateAdminFromServer(showFeedback = false)
                }
            }
            AdminDashboardScreen(
                adminMobileNumber = authState.adminMobileNumber,
                isDefaultPasswordActive = authState.isDefaultAdminPasswordActive,
                registeredResellerCount = authState.registeredResellerCount,
                activationCodes = authState.activationCodes,
                adminSettings = dashboardState.adminSettings,
                allBarangays = dashboardState.allBarangays,
                allResellers = dashboardState.allResellers,
                allOrders = dashboardState.allOrders,
                allVoucherCodes = dashboardState.allVoucherCodes,
                isSyncingTicketUsage = dashboardState.isSyncingTicketUsage,
                onSyncTicketUsage = {
                    dashboardViewModel.syncTicketUsageForAdmin(barangayId = null, showFeedback = true)
                },
                isLoading = authState.isLoading || dashboardState.isBusy,
                credentialUpdateError = authState.adminCredentialUpdateError,
                credentialUpdateSuccess = authState.adminCredentialUpdateSuccess,
                activationCodeActionError = authState.activationCodeActionError,
                activationCodeActionSuccess = authState.activationCodeActionSuccess,
                adminFeedbackMessage = dashboardState.adminFeedbackMessage,
                adminFeedbackIsError = dashboardState.adminFeedbackIsError,
                adminErrorAlert = dashboardState.adminErrorAlert,
                pendingFallbackOrderId = dashboardState.pendingFallbackOrderId,
                approvingOrderIds = dashboardState.approvingOrderIds,
                onOpenBarangayPage = { barangayId ->
                    dashboardViewModel.clearAdminFeedback()
                    authViewModel.clearActivationCodeMessages()
                    navController.navigate(AppRoutes.barangayDetail(barangayId))
                },
                onOpenResellerDetail = { resellerId ->
                    dashboardViewModel.clearAdminFeedback()
                    navController.navigate(AppRoutes.resellerDetail(resellerId))
                },
                onAddBarangay = { name, hostPort, apiMode, user, pass, server, header, codeLen, initialPromos, onDone ->
                    dashboardViewModel.addBarangay(
                        name = name,
                        remoteHostPort = hostPort,
                        apiMode = apiMode,
                        apiUsername = user,
                        apiPassword = pass,
                        hotspotServer = server,
                        hotspotHeaderName = header,
                        voucherCodeLength = codeLen,
                        initialPromos = initialPromos
                    ) {
                        onDone()
                    }
                },
                onUpdateAdminCredentials = { newMobile, newPassword, confirmPassword, onDone ->
                    authViewModel.updateAdminCredentials(
                        newMobileNumber = newMobile,
                        newPassword = newPassword,
                        confirmPassword = confirmPassword,
                        onSuccess = onDone
                    )
                },
                onClearCredentialMessages = { authViewModel.clearAdminCredentialMessages() },
                onGenerateActivationCodes = { count, commissionInput ->
                    authViewModel.generateActivationCodes(count, commissionInput)
                },
                onCopyActivationCode = { code ->
                    authViewModel.notifyCodeCopied(code)
                },
                onClearActivationCodeMessages = { authViewModel.clearActivationCodeMessages() },
                onUploadGcashQr = { uri ->
                    dashboardViewModel.uploadGcashQrImage(context, uri)
                },
                onSaveGcashDetails = { accountName, accountNumber ->
                    dashboardViewModel.saveGcashDetails(accountName, accountNumber)
                },
                onUpdateResellerCommission = { resellerId, commissionInput, onDone ->
                    dashboardViewModel.updateResellerCommission(resellerId, commissionInput, onDone)
                },
                onApproveOrder = { orderId ->
                    dashboardViewModel.approveOrder(orderId)
                },
                onApproveOrderOfflinePreview = { orderId ->
                    dashboardViewModel.approveOrderOfflinePreview(orderId)
                },
                onRejectOrder = { orderId, reason ->
                    dashboardViewModel.rejectOrder(orderId, reason)
                },
                onDismissErrorAlert = { dashboardViewModel.dismissAdminErrorAlert() },
                onClearAdminFeedback = { dashboardViewModel.clearAdminFeedback() },
                onLogoutClick = {
                    authViewModel.logout()
                    dashboardViewModel.setActiveReseller(null)
                    navController.popBackStack(AppRoutes.ROLE_SELECTION, inclusive = false)
                },
                isSyncing = dashboardState.isSyncing,
                onRefreshClick = {
                    dashboardViewModel.hydrateAdminFromServer(showFeedback = true)
                },
                onSetupTabOpened = {
                    dashboardViewModel.refreshGcashFromServer(showFeedback = false)
                }
            )
        }

        composable(
            route = AppRoutes.ADMIN_BARANGAY_DETAIL,
            arguments = listOf(navArgument("barangayId") { type = NavType.LongType })
        ) { backStackEntry ->
            val barangayId = backStackEntry.arguments?.getLong("barangayId") ?: 0L
            LaunchedEffect(barangayId) {
                dashboardViewModel.refreshBarangayDetailFromServer(showFeedback = false)
            }
            val barangay = remember(dashboardState.allBarangays, barangayId) {
                dashboardState.allBarangays.firstOrNull { it.id == barangayId }
            }
            val barangayPromos = remember(dashboardState.allPromos, barangayId) {
                dashboardState.allPromos.filter { it.barangayId == barangayId }
            }
            val barangayResellers = remember(dashboardState.allResellers, barangayId, barangay) {
                val matchKeys = buildSet {
                    barangay?.name?.trim()?.lowercase()?.replace(Regex("[^a-z0-9]"), "")
                        ?.takeIf { it.isNotEmpty() }?.let { add(it) }
                    barangay?.originLabel?.trim()?.lowercase()?.replace(Regex("[^a-z0-9]"), "")
                        ?.takeIf { it.isNotEmpty() }?.let { add(it) }
                }
                dashboardState.allResellers.filter { r ->
                    if (r.barangayId == barangayId) return@filter true
                    val originKey = r.originBarangay.trim().lowercase().replace(Regex("[^a-z0-9]"), "")
                    originKey.isNotEmpty() && originKey in matchKeys
                }
            }
            val barangayOrders = remember(dashboardState.allOrders, barangayId) {
                dashboardState.allOrders.filter { it.barangayId == barangayId }
            }
            val barangayCodes = remember(authState.activationCodes, barangayId) {
                authState.activationCodes.filter { it.barangayId == barangayId }
            }

            AdminBarangayDetailScreen(
                barangay = barangay,
                barangayPromos = barangayPromos,
                barangayResellers = barangayResellers,
                barangayOrders = barangayOrders,
                barangayActivationCodes = barangayCodes,
                isBusy = authState.isLoading || dashboardState.isBusy,
                feedbackMessage = dashboardState.adminFeedbackMessage,
                feedbackIsError = dashboardState.adminFeedbackIsError,
                testMessage = dashboardState.barangayTestMessage,
                testIsError = dashboardState.barangayTestIsError,
                activationCodeError = authState.activationCodeActionError,
                activationCodeSuccess = authState.activationCodeActionSuccess,
                onBackClick = {
                    dashboardViewModel.clearAdminFeedback()
                    dashboardViewModel.clearDeleteBarangayError()
                    authViewModel.clearActivationCodeMessages()
                    navController.popBackStack()
                },
                onTestConnection = { id, hostPort, apiMode, user, pass ->
                    dashboardViewModel.testBarangayConnection(id, hostPort, apiMode, user, pass)
                },
                onSaveRouterSettings = { id, name, hostPort, apiMode, user, pass, server, header, len, charset ->
                    dashboardViewModel.updateBarangayRouterSettings(
                        barangayId = id,
                        name = name,
                        remoteHostPort = hostPort,
                        apiMode = apiMode,
                        apiUsername = user,
                        apiPassword = pass,
                        hotspotServer = server,
                        hotspotHeaderName = header,
                        voucherCodeLength = len,
                        voucherCodeCharset = charset
                    )
                },
                onSavePromo = { promoId, title, priceInput, mikrotikProfile, isActive, bId, onDone ->
                    dashboardViewModel.savePromo(
                        promoId = promoId,
                        title = title,
                        priceInput = priceInput,
                        mikrotikProfile = mikrotikProfile,
                        isActive = isActive,
                        barangayId = bId,
                        onSuccess = onDone
                    )
                },
                onDeletePromo = { promoId ->
                    dashboardViewModel.deletePromo(promoId)
                },
                onGenerateActivationCodes = { count, commissionInput, bId, origin, creator ->
                    authViewModel.generateActivationCodes(
                        count = count,
                        commissionPercentInput = commissionInput,
                        barangayId = bId,
                        originBarangay = origin,
                        createdBy = creator
                    )
                },
                onCopyActivationCode = { code ->
                    authViewModel.notifyCodeCopied(code)
                },
                onAddResellerForBarangay = { fullName, mobile, password, commissionInput, bId, onDone ->
                    authViewModel.createResellerForBarangay(
                        fullName = fullName,
                        mobileNumber = mobile,
                        password = password,
                        commissionInput = commissionInput,
                        barangayId = bId,
                        onSuccess = onDone
                    )
                },
                onOpenResellerDetail = { resellerId ->
                    dashboardViewModel.clearAdminFeedback()
                    navController.navigate(AppRoutes.resellerDetail(resellerId))
                },
                onDeleteReseller = { resellerId, onDone ->
                    dashboardViewModel.deleteReseller(resellerId, onDone)
                },
                onClearMessages = {
                    dashboardViewModel.clearAdminFeedback()
                    authViewModel.clearActivationCodeMessages()
                },
                isSyncing = dashboardState.isSyncing,
                onRefreshClick = {
                    dashboardViewModel.refreshBarangayDetailFromServer(showFeedback = true)
                },
                remoteBarangayKey = barangay?.let { dashboardViewModel.getRemoteBarangayKey(it) }.orEmpty(),
                isDeletingBarangay = dashboardState.isDeletingBarangay,
                deleteBarangayError = dashboardState.deleteBarangayError,
                onDeleteBarangay = { id, onDone ->
                    dashboardViewModel.deleteBarangay(id) {
                        onDone()
                        navController.popBackStack()
                    }
                },
                onClearDeleteBarangayError = {
                    dashboardViewModel.clearDeleteBarangayError()
                }
            )
        }

        composable(
            route = AppRoutes.ADMIN_RESELLER_DETAIL,
            arguments = listOf(navArgument("resellerId") { type = NavType.LongType })
        ) { backStackEntry ->
            val resellerId = backStackEntry.arguments?.getLong("resellerId") ?: 0L
            LaunchedEffect(resellerId) {
                dashboardViewModel.refreshResellersFromServer(showFeedback = false)
            }
            val reseller = remember(dashboardState.allResellers, resellerId) {
                dashboardState.allResellers.firstOrNull { it.id == resellerId }
            }
            val resellerOrders = remember(dashboardState.allOrders, resellerId) {
                dashboardState.allOrders.filter { it.resellerId == resellerId }
            }

            AdminResellerDetailScreen(
                reseller = reseller,
                orders = resellerOrders,
                isBusy = dashboardState.isBusy,
                feedbackMessage = dashboardState.adminFeedbackMessage,
                feedbackIsError = dashboardState.adminFeedbackIsError,
                onBackClick = {
                    dashboardViewModel.clearAdminFeedback()
                    navController.popBackStack()
                },
                onSaveCommission = { id, commissionInput ->
                    dashboardViewModel.updateResellerCommission(id, commissionInput)
                },
                onDeleteReseller = { id, onDone ->
                    dashboardViewModel.deleteReseller(id) {
                        onDone()
                        navController.popBackStack()
                    }
                },
                isSyncing = dashboardState.isSyncing,
                onRefreshClick = {
                    dashboardViewModel.refreshResellersFromServer(showFeedback = true)
                }
            )
        }

        composable(AppRoutes.RESELLER_DASHBOARD) {
            val loggedInReseller = authState.loggedInReseller
            val lifecycleOwner = LocalLifecycleOwner.current
            val latestReseller by rememberUpdatedState(dashboardState.currentReseller ?: loggedInReseller)
            var skipInitialResume by remember(loggedInReseller?.id) { mutableStateOf(true) }

            LaunchedEffect(loggedInReseller?.id) {
                com.example.util.ResellerSessionStore.attachContext(context)
                dashboardViewModel.setActiveReseller(loggedInReseller?.id, context)
                dashboardViewModel.loadSavedPrinterPrefs(context)
                if (loggedInReseller != null) {
                    dashboardViewModel.loadOrderDraft(context, loggedInReseller.id)
                    if (!dashboardViewModel.hasLoadedProfilesFor(loggedInReseller.id)) {
                        dashboardViewModel.hydrateResellerFromServer(resellerOverride = loggedInReseller)
                    }
                }
            }

            DisposableEffect(lifecycleOwner, loggedInReseller?.id) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        if (skipInitialResume) {
                            skipInitialResume = false
                        } else if (dashboardViewModel.shouldSkipResumeRefresh(context)) {
                            // Never wipe or reload Order Tickets when returning from the file picker or while a draft is active.
                        } else {
                            latestReseller?.let { target ->
                                dashboardViewModel.refreshResellerProfiles(
                                    resellerOverride = target,
                                    showFeedback = false,
                                    keepExistingWhileLoading = true
                                )
                            }
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            ResellerDashboardScreen(
                reseller = dashboardState.currentReseller ?: loggedInReseller,
                adminSettings = dashboardState.adminSettings,
                activePromos = dashboardState.resellerProfiles,
                orders = dashboardState.resellerOrders,
                voucherCodes = dashboardState.resellerVoucherCodes,
                isSyncingTicketUsage = dashboardState.isSyncingTicketUsage,
                onSyncTicketUsage = {
                    val targetId = (dashboardState.currentReseller ?: loggedInReseller)?.id
                    dashboardViewModel.syncTicketUsageForReseller(resellerId = targetId, showFeedback = true)
                },
                isLoadingMonthlyReport = dashboardState.isLoadingResellerReport,
                monthlyReportSummary = dashboardState.resellerMonthlyReportSummary,
                monthlyReportMonthKey = dashboardState.resellerMonthlyReportMonthKey,
                monthlyReportPurgedCount = dashboardState.resellerMonthlyReportPurgedCount,
                monthlyReportError = dashboardState.resellerMonthlyReportError,
                onLoadMonthlyReport = { month ->
                    dashboardViewModel.loadResellerMonthlyReport(
                        resellerOverride = dashboardState.currentReseller ?: loggedInReseller,
                        month = month
                    )
                },
                pendingReceiptImagePath = dashboardState.pendingReceiptImagePath,
                orderDraft = dashboardState.orderDraft,
                selectedPrinterName = dashboardState.selectedPrinterName,
                selectedPrinterAddress = dashboardState.selectedPrinterAddress,
                thermalPaperWidth = dashboardState.thermalPaperWidth,
                isPrintingThermal = dashboardState.isPrintingThermal,
                isBusy = authState.isLoading || dashboardState.isBusy,
                feedbackMessage = dashboardState.resellerFeedbackMessage,
                feedbackIsError = dashboardState.resellerFeedbackIsError,
                accountError = authState.resellerAccountError,
                accountSuccess = authState.resellerAccountSuccess,
                onAttachReceiptImage = { uri ->
                    dashboardViewModel.attachReceiptImage(context, uri)
                },
                onClearReceiptImage = { dashboardViewModel.clearPendingReceiptImage(context) },
                onUpdateDraftQuantity = { promoId, qty ->
                    dashboardViewModel.updateDraftQuantity(context, promoId, qty)
                },
                onSetDraftShowGcash = { show ->
                    dashboardViewModel.setDraftShowGcash(context, show)
                    if (show) {
                        dashboardViewModel.refreshGcashFromServer(showFeedback = false)
                    }
                },
                onUpdateDraftScrollPosition = { scrollPos ->
                    dashboardViewModel.updateDraftScrollPosition(context, scrollPos)
                },
                onClearOrderDraft = {
                    dashboardViewModel.clearOrderDraft(context, clearReceipt = false)
                },
                onPruneStaleDraftQuantities = { validIds ->
                    dashboardViewModel.pruneStaleDraftQuantities(context, validIds)
                },
                onBeforeOpenReceiptPicker = { scrollPos ->
                    dashboardViewModel.markFilePickerLaunched(context, scrollPos)
                },
                onFilePickerReturned = {
                    dashboardViewModel.onFilePickerReturned(context)
                },
                onConsumePendingScrollRestore = {
                    dashboardViewModel.consumePendingScrollRestore(context)
                },
                onSubmitBatchOrder = { items, onSuccess ->
                    dashboardViewModel.submitBatchPaymentOrder(
                        items = items,
                        context = context,
                        onSuccess = onSuccess
                    )
                },
                onExportPrintableSheet = { order, format ->
                    dashboardViewModel.exportPrintableSheet(context, order, format)
                },
                onSelectThermalPrinter = { device ->
                    dashboardViewModel.selectThermalPrinter(context, device)
                },
                onSelectPaperWidth = { width ->
                    dashboardViewModel.setThermalPaperWidth(context, width)
                },
                onTestPrintThermal = { header, onResult ->
                    dashboardViewModel.testPrintThermalPrinter(context, header, onResult)
                },
                onPrintOrderBluetooth = { order, onResult ->
                    dashboardViewModel.printOrderViaBluetooth(context, order, onResult)
                },
                onUpdateResellerInfo = { resellerId, fullName, mobile, onDone ->
                    authViewModel.updateResellerInfo(
                        resellerId = resellerId,
                        fullName = fullName,
                        mobileNumber = mobile,
                        onSuccess = onDone
                    )
                },
                onUpdateResellerPassword = { resellerId, currentPassword, newPassword, confirmPassword, onDone ->
                    authViewModel.updateResellerPassword(
                        resellerId = resellerId,
                        currentPassword = currentPassword,
                        newPassword = newPassword,
                        confirmPassword = confirmPassword,
                        onSuccess = onDone
                    )
                },
                onClearAccountMessages = { authViewModel.clearResellerAccountMessages() },
                onNotifyInfo = { message ->
                    dashboardViewModel.notifyResellerInfo(message)
                },
                onClearFeedback = { dashboardViewModel.clearResellerFeedback() },
                onLogoutClick = {
                    authViewModel.logout()
                    dashboardViewModel.setActiveReseller(null, context)
                    navController.popBackStack(AppRoutes.ROLE_SELECTION, inclusive = false)
                },
                isSyncing = dashboardState.isSyncing,
                onRefreshClick = {
                    dashboardViewModel.hydrateResellerFromServer(
                        resellerOverride = dashboardState.currentReseller ?: loggedInReseller,
                        showFeedback = true
                    )
                },
                isLoadingProfiles = dashboardState.isLoadingProfiles,
                profilesLoadError = dashboardState.profilesLoadError,
                onRetryLoadProfiles = {
                    dashboardViewModel.refreshResellerProfiles(
                        resellerOverride = dashboardState.currentReseller ?: loggedInReseller,
                        showFeedback = false,
                        keepExistingWhileLoading = false
                    )
                },
                onOrderTabReentered = {
                    if (!dashboardViewModel.shouldSkipResumeRefresh(context)) {
                        dashboardViewModel.refreshResellerProfiles(
                            resellerOverride = dashboardState.currentReseller ?: loggedInReseller,
                            showFeedback = false,
                            keepExistingWhileLoading = true
                        )
                    }
                }
            )
        }
    }
}
