package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.ActivationCodeEntity
import com.example.data.local.entity.AdminEntity
import com.example.data.local.entity.ResellerEntity
import com.example.data.repository.AuthRepository
import com.example.data.repository.AuthResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val isDefaultAdminPasswordActive: Boolean = true,
    val adminMobileNumber: String = AuthRepository.DEFAULT_ADMIN_NUMBER,
    val registeredResellerCount: Int = 0,
    val activationCodes: List<ActivationCodeEntity> = emptyList(),
    val loggedInAdmin: AdminEntity? = null,
    val loggedInReseller: ResellerEntity? = null,
    val isLoading: Boolean = false,
    val adminLoginError: String? = null,
    val resellerLoginError: String? = null,
    val resellerLoginSuccessMessage: String? = null,
    val resellerRegistrationError: String? = null,
    val adminCredentialUpdateError: String? = null,
    val adminCredentialUpdateSuccess: String? = null,
    val activationCodeActionError: String? = null,
    val activationCodeActionSuccess: String? = null
)

class AuthViewModel(
    private val repository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultAdminSeeded()
        }

        viewModelScope.launch {
            combine(
                repository.adminFlow,
                repository.resellerCountFlow,
                repository.activationCodesFlow
            ) { admin, resellerCount, codes ->
                Triple(admin, resellerCount, codes)
            }.collect { (admin, resellerCount, codes) ->
                _uiState.update { state ->
                    state.copy(
                        isDefaultAdminPasswordActive = admin?.isDefaultPassword ?: true,
                        adminMobileNumber = admin?.mobileNumber ?: AuthRepository.DEFAULT_ADMIN_NUMBER,
                        registeredResellerCount = resellerCount,
                        activationCodes = codes,
                        loggedInAdmin = if (state.loggedInAdmin != null && admin != null) admin else state.loggedInAdmin
                    )
                }
            }
        }
    }

    fun clearAdminLoginError() {
        _uiState.update { it.copy(adminLoginError = null) }
    }

    fun clearResellerLoginMessages() {
        _uiState.update {
            it.copy(
                resellerLoginError = null,
                resellerLoginSuccessMessage = null
            )
        }
    }

    fun clearResellerRegistrationError() {
        _uiState.update { it.copy(resellerRegistrationError = null) }
    }

    fun clearAdminCredentialMessages() {
        _uiState.update {
            it.copy(
                adminCredentialUpdateError = null,
                adminCredentialUpdateSuccess = null
            )
        }
    }

    fun clearActivationCodeMessages() {
        _uiState.update {
            it.copy(
                activationCodeActionError = null,
                activationCodeActionSuccess = null
            )
        }
    }

    fun notifyCodeCopied(code: String) {
        _uiState.update {
            it.copy(
                activationCodeActionError = null,
                activationCodeActionSuccess = "Copied $code to clipboard."
            )
        }
    }

    fun generateActivationCodes(count: Int, commissionPercentInput: String) {
        val commissionRate = if (commissionPercentInput.isBlank()) {
            0.0
        } else {
            commissionPercentInput.trim().toDoubleOrNull() ?: run {
                _uiState.update {
                    it.copy(
                        activationCodeActionError = "Enter a valid commission percentage (0 to 100).",
                        activationCodeActionSuccess = null
                    )
                }
                return
            }
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    activationCodeActionError = null,
                    activationCodeActionSuccess = null
                )
            }
            when (val result = repository.generateActivationCodes(count, commissionRate)) {
                is AuthResult.Success -> {
                    val generatedCount = result.data.size
                    val message = if (generatedCount == 1) {
                        "Generated activation code ${result.data.first().code}."
                    } else {
                        "Generated $generatedCount new activation codes."
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            activationCodeActionSuccess = message,
                            activationCodeActionError = null
                        )
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            activationCodeActionError = result.message,
                            activationCodeActionSuccess = null
                        )
                    }
                }
            }
        }
    }

    fun loginAdmin(
        mobileNumber: String,
        password: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, adminLoginError = null) }
            when (val result = repository.loginAdmin(mobileNumber, password)) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loggedInAdmin = result.data,
                            loggedInReseller = null,
                            adminLoginError = null,
                            adminCredentialUpdateSuccess = null,
                            adminCredentialUpdateError = null,
                            activationCodeActionError = null,
                            activationCodeActionSuccess = null
                        )
                    }
                    onSuccess()
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            adminLoginError = result.message
                        )
                    }
                }
            }
        }
    }

    fun updateAdminCredentials(
        newMobileNumber: String,
        newPassword: String,
        confirmPassword: String,
        onSuccess: () -> Unit
    ) {
        if (newPassword != confirmPassword) {
            _uiState.update {
                it.copy(adminCredentialUpdateError = "Passwords do not match.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    adminCredentialUpdateError = null,
                    adminCredentialUpdateSuccess = null
                )
            }
            when (val result = repository.updateAdminCredentials(newMobileNumber, newPassword)) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loggedInAdmin = result.data,
                            isDefaultAdminPasswordActive = result.data.isDefaultPassword,
                            adminMobileNumber = result.data.mobileNumber,
                            adminCredentialUpdateSuccess = "Admin number and password updated successfully.",
                            adminCredentialUpdateError = null
                        )
                    }
                    onSuccess()
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            adminCredentialUpdateError = result.message
                        )
                    }
                }
            }
        }
    }

    fun loginReseller(
        mobileNumber: String,
        password: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    resellerLoginError = null,
                    resellerLoginSuccessMessage = null
                )
            }
            when (val result = repository.loginReseller(mobileNumber, password)) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loggedInReseller = result.data,
                            loggedInAdmin = null,
                            resellerLoginError = null
                        )
                    }
                    onSuccess()
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            resellerLoginError = result.message
                        )
                    }
                }
            }
        }
    }

    fun registerReseller(
        fullName: String,
        mobileNumber: String,
        password: String,
        confirmPassword: String,
        activationCode: String,
        onSuccess: () -> Unit
    ) {
        if (password != confirmPassword) {
            _uiState.update {
                it.copy(resellerRegistrationError = "Passwords do not match.")
            }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    resellerRegistrationError = null
                )
            }
            when (
                val result = repository.registerReseller(
                    fullName = fullName,
                    mobileNumber = mobileNumber,
                    password = password,
                    activationCode = activationCode
                )
            ) {
                is AuthResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            resellerRegistrationError = null,
                            resellerLoginError = null,
                            resellerLoginSuccessMessage = "Account created for ${result.data.fullName}! You can now log in."
                        )
                    }
                    onSuccess()
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            resellerRegistrationError = result.message
                        )
                    }
                }
            }
        }
    }

    fun logout() {
        _uiState.update {
            it.copy(
                loggedInAdmin = null,
                loggedInReseller = null,
                adminLoginError = null,
                resellerLoginError = null,
                resellerLoginSuccessMessage = null,
                adminCredentialUpdateError = null,
                adminCredentialUpdateSuccess = null,
                activationCodeActionError = null,
                activationCodeActionSuccess = null
            )
        }
    }
}

class AuthViewModelFactory(
    private val repository: AuthRepository
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AuthViewModel::class.java)) {
            return AuthViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
