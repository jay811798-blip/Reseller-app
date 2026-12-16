package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.ResellerEntity
import com.example.ui.components.BannerType
import com.example.ui.components.MobileNumberField
import com.example.ui.components.PasswordField
import com.example.ui.components.StatusBanner
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ResellerAccountTab(
    reseller: ResellerEntity?,
    isBusy: Boolean,
    accountError: String?,
    accountSuccess: String?,
    onUpdateResellerInfo: (
        resellerId: Long,
        fullName: String,
        mobileNumber: String,
        onDone: () -> Unit
    ) -> Unit,
    onUpdateResellerPassword: (
        resellerId: Long,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String,
        onDone: () -> Unit
    ) -> Unit,
    onClearAccountMessages: () -> Unit,
    onLogoutClick: () -> Unit
) {
    var showEditInfoDialog by rememberSaveable { mutableStateOf(false) }
    var showEditPasswordDialog by rememberSaveable { mutableStateOf(false) }

    val commissionLabel = remember(reseller?.commissionRate) {
        val rate = reseller?.commissionRate ?: 0.0
        if (rate % 1.0 == 0.0) "${rate.toInt()}%" else "${"%.1f".format(rate)}%"
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 580.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        ElevatedCard(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reseller_account_header_card")
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(50.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = reseller?.fullName ?: "Reseller",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("reseller_account_name")
                        )
                        Text(
                            text = reseller?.mobileNumber ?: "—",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.9f),
                            modifier = Modifier.testTag("reseller_account_mobile")
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("reseller_account_barangay")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationCity,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = reseller?.originBarangay?.ifBlank { "Unassigned Barangay" }
                                    ?: "Unassigned Barangay",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Surface(
                        color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("reseller_account_commission")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Percent,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$commissionLabel Off",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Text(
                    text = "Assigned Barangay & Commission % are locked and managed by Admin.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondary.copy(alpha = 0.8f)
                )
            }
        }

        StatusBanner(
            message = accountSuccess,
            type = BannerType.SUCCESS,
            testTag = "reseller_account_success_banner"
        )

        ElevatedCard(
            onClick = {
                if (reseller != null) {
                    onClearAccountMessages()
                    showEditInfoDialog = true
                }
            },
            enabled = reseller != null && !isBusy,
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("reseller_edit_info_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(18.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Edit Info",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Update your full name or contact mobile number",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        ElevatedCard(
            onClick = {
                if (reseller != null) {
                    onClearAccountMessages()
                    showEditPasswordDialog = true
                }
            },
            enabled = reseller != null && !isBusy,
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("reseller_edit_password_button")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(18.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "Edit Password",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Verify your current password to set a new login password",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        OutlinedButton(
            onClick = onLogoutClick,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("reseller_account_logout_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = null
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.logout_button),
                style = MaterialTheme.typography.labelLarge
            )
        }
    }

    if (showEditInfoDialog && reseller != null) {
        EditResellerInfoDialog(
            reseller = reseller,
            commissionLabel = commissionLabel,
            isBusy = isBusy,
            errorMessage = accountError,
            onDismiss = {
                onClearAccountMessages()
                showEditInfoDialog = false
            },
            onSave = { name, mobile ->
                onUpdateResellerInfo(
                    reseller.id,
                    name,
                    mobile
                ) {
                    showEditInfoDialog = false
                }
            },
            onInputChanged = onClearAccountMessages
        )
    }

    if (showEditPasswordDialog && reseller != null) {
        EditResellerPasswordDialog(
            isBusy = isBusy,
            errorMessage = accountError,
            onDismiss = {
                onClearAccountMessages()
                showEditPasswordDialog = false
            },
            onSave = { currentPassword, newPassword, confirmPassword ->
                onUpdateResellerPassword(
                    reseller.id,
                    currentPassword,
                    newPassword,
                    confirmPassword
                ) {
                    showEditPasswordDialog = false
                }
            },
            onInputChanged = onClearAccountMessages
        )
    }
}

@Composable
private fun EditResellerInfoDialog(
    reseller: ResellerEntity,
    commissionLabel: String,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (
        fullName: String,
        mobileNumber: String
    ) -> Unit,
    onInputChanged: () -> Unit
) {
    var fullName by rememberSaveable(reseller.id) { mutableStateOf(reseller.fullName) }
    var mobileNumber by rememberSaveable(reseller.id) { mutableStateOf(reseller.mobileNumber) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = "Edit Reseller Info",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                StatusBanner(
                    message = errorMessage,
                    type = BannerType.ERROR,
                    testTag = "edit_reseller_info_error_banner"
                )

                OutlinedTextField(
                    value = fullName,
                    onValueChange = {
                        fullName = it
                        onInputChanged()
                    },
                    label = { Text("Full Name") },
                    leadingIcon = { Icon(Icons.Rounded.Badge, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_reseller_name_input")
                )

                MobileNumberField(
                    value = mobileNumber,
                    onValueChange = {
                        mobileNumber = it
                        onInputChanged()
                    },
                    label = "Contact / Mobile Number",
                    imeAction = ImeAction.Done,
                    isError = errorMessage != null,
                    testTag = "edit_reseller_mobile_input"
                )

                OutlinedTextField(
                    value = reseller.originBarangay.ifBlank { "Unassigned Barangay" },
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    label = { Text("Assigned Barangay (Read-Only)") },
                    supportingText = { Text("Only Admin can assign or change barangay") },
                    leadingIcon = { Icon(Icons.Rounded.LocationCity, contentDescription = null) },
                    trailingIcon = { Icon(Icons.Rounded.Lock, contentDescription = "Locked") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_reseller_barangay_readonly")
                )

                OutlinedTextField(
                    value = "$commissionLabel Off",
                    onValueChange = {},
                    readOnly = true,
                    enabled = false,
                    label = { Text("Commission Percentage (Read-Only)") },
                    supportingText = { Text("Only Admin can change commission %") },
                    leadingIcon = { Icon(Icons.Rounded.Percent, contentDescription = null) },
                    trailingIcon = { Icon(Icons.Rounded.Lock, contentDescription = "Locked") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_reseller_commission_readonly")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(fullName, mobileNumber) },
                enabled = !isBusy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_reseller_info_button")
            ) {
                Text("Save Info")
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
private fun EditResellerPasswordDialog(
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ) -> Unit,
    onInputChanged: () -> Unit
) {
    var currentPassword by rememberSaveable { mutableStateOf("") }
    var newPassword by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }
    var currentVisible by rememberSaveable { mutableStateOf(false) }
    var newVisible by rememberSaveable { mutableStateOf(false) }
    var confirmVisible by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text = "Edit Password",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusBanner(
                    message = errorMessage,
                    type = BannerType.ERROR,
                    testTag = "edit_reseller_password_error_banner"
                )

                PasswordField(
                    value = currentPassword,
                    onValueChange = {
                        currentPassword = it
                        onInputChanged()
                    },
                    label = "Current Password",
                    passwordVisible = currentVisible,
                    onTogglePasswordVisibility = { currentVisible = !currentVisible },
                    imeAction = ImeAction.Next,
                    isError = errorMessage != null,
                    testTag = "reseller_current_password_input",
                    toggleTestTag = "reseller_current_password_toggle"
                )

                PasswordField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        onInputChanged()
                    },
                    label = "New Password",
                    passwordVisible = newVisible,
                    onTogglePasswordVisibility = { newVisible = !newVisible },
                    imeAction = ImeAction.Next,
                    isError = errorMessage != null,
                    testTag = "reseller_new_password_input",
                    toggleTestTag = "reseller_new_password_toggle"
                )

                PasswordField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        onInputChanged()
                    },
                    label = "Confirm New Password",
                    passwordVisible = confirmVisible,
                    onTogglePasswordVisibility = { confirmVisible = !confirmVisible },
                    imeAction = ImeAction.Done,
                    onImeAction = {
                        if (!isBusy) onSave(currentPassword, newPassword, confirmPassword)
                    },
                    isError = errorMessage != null,
                    testTag = "reseller_confirm_password_input",
                    toggleTestTag = "reseller_confirm_password_toggle"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(currentPassword, newPassword, confirmPassword) },
                enabled = !isBusy,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("save_reseller_password_button")
            ) {
                Text("Save Password")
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
