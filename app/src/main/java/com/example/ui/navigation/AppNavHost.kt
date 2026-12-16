package com.example.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AdminLoginScreen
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
    const val RESELLER_DASHBOARD = "reseller_dashboard"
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
            AdminDashboardScreen(
                adminMobileNumber = authState.adminMobileNumber,
                isDefaultPasswordActive = authState.isDefaultAdminPasswordActive,
                registeredResellerCount = authState.registeredResellerCount,
                activationCodes = authState.activationCodes,
                adminSettings = dashboardState.adminSettings,
                allPromos = dashboardState.allPromos,
                allResellers = dashboardState.allResellers,
                allOrders = dashboardState.allOrders,
                isLoading = authState.isLoading || dashboardState.isBusy,
                credentialUpdateError = authState.adminCredentialUpdateError,
                credentialUpdateSuccess = authState.adminCredentialUpdateSuccess,
                activationCodeActionError = authState.activationCodeActionError,
                activationCodeActionSuccess = authState.activationCodeActionSuccess,
                adminFeedbackMessage = dashboardState.adminFeedbackMessage,
                adminFeedbackIsError = dashboardState.adminFeedbackIsError,
                mikrotikTestMessage = dashboardState.mikrotikTestMessage,
                mikrotikTestIsError = dashboardState.mikrotikTestIsError,
                adminErrorAlert = dashboardState.adminErrorAlert,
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
                onSaveMikrotikSettings = { ip, user, pass, header, server, length, charset ->
                    dashboardViewModel.saveMikrotikSettings(
                        routerIp = ip,
                        username = user,
                        password = pass,
                        hotspotHeaderName = header,
                        hotspotServer = server,
                        voucherCodeLength = length,
                        voucherCodeCharset = charset
                    )
                },
                onTestMikrotikConnection = { ip, user, pass ->
                    dashboardViewModel.testMikrotikConnection(ip, user, pass)
                },
                onSavePromo = { promoId, title, priceInput, mikrotikProfile, isActive, onDone ->
                    dashboardViewModel.savePromo(
                        promoId = promoId,
                        title = title,
                        priceInput = priceInput,
                        mikrotikProfile = mikrotikProfile,
                        isActive = isActive,
                        onSuccess = onDone
                    )
                },
                onDeletePromo = { promoId ->
                    dashboardViewModel.deletePromo(promoId)
                },
                onUpdateResellerCommission = { resellerId, commissionInput, onDone ->
                    dashboardViewModel.updateResellerCommission(resellerId, commissionInput, onDone)
                },
                onApproveOrder = { orderId ->
                    dashboardViewModel.approveOrder(orderId)
                },
                onDismissErrorAlert = { dashboardViewModel.dismissAdminErrorAlert() },
                onClearAdminFeedback = { dashboardViewModel.clearAdminFeedback() },
                onLogoutClick = {
                    authViewModel.logout()
                    dashboardViewModel.setActiveReseller(null)
                    navController.popBackStack(AppRoutes.ROLE_SELECTION, inclusive = false)
                }
            )
        }

        composable(AppRoutes.RESELLER_DASHBOARD) {
            val loggedInReseller = authState.loggedInReseller
            LaunchedEffect(loggedInReseller?.id) {
                dashboardViewModel.setActiveReseller(loggedInReseller?.id)
            }

            ResellerDashboardScreen(
                reseller = dashboardState.currentReseller ?: loggedInReseller,
                adminSettings = dashboardState.adminSettings,
                activePromos = dashboardState.activePromos,
                orders = dashboardState.resellerOrders,
                pendingReceiptImagePath = dashboardState.pendingReceiptImagePath,
                isBusy = dashboardState.isBusy,
                feedbackMessage = dashboardState.resellerFeedbackMessage,
                feedbackIsError = dashboardState.resellerFeedbackIsError,
                onAttachReceiptImage = { uri ->
                    dashboardViewModel.attachReceiptImage(context, uri)
                },
                onClearReceiptImage = { dashboardViewModel.clearPendingReceiptImage() },
                onSubmitPaymentOrder = { promoId, quantity, gcashRefNumber, onSuccess ->
                    dashboardViewModel.submitPaymentOrder(
                        promoId = promoId,
                        quantity = quantity,
                        gcashRefNumber = gcashRefNumber,
                        onSuccess = onSuccess
                    )
                },
                onDownloadTicketFiles = { order ->
                    dashboardViewModel.downloadTicketFiles(context, order)
                },
                onNotifyInfo = { message ->
                    dashboardViewModel.notifyResellerInfo(message)
                },
                onClearFeedback = { dashboardViewModel.clearResellerFeedback() },
                onLogoutClick = {
                    authViewModel.logout()
                    dashboardViewModel.setActiveReseller(null)
                    navController.popBackStack(AppRoutes.ROLE_SELECTION, inclusive = false)
                }
            )
        }
    }
}
