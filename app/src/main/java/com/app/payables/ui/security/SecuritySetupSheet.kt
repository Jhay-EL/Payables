package com.app.payables.ui.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import com.app.payables.R
import com.app.payables.theme.AppButton
import com.app.payables.theme.AppModalBottomSheet
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.util.AppLockMethod
import com.app.payables.util.SecurityCredentialHasher

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySetupSheet(
    method: AppLockMethod,
    onDismiss: () -> Unit,
    onCredentialConfirmed: (String) -> Unit,
) {
    val (spacing) = LocalAppDimensions.current
    var isConfirmStep by remember(method) { mutableStateOf(false) }
    var firstEntry by remember(method) { mutableStateOf("") }
    var currentPin by remember(method) { mutableStateOf("") }
    var currentPassword by remember(method) { mutableStateOf("") }
    var showPassword by remember(method) { mutableStateOf(false) }
    var patternResetNonce by remember(method) { mutableIntStateOf(0) }
    var errorMessage by remember(method) { mutableStateOf<String?>(null) }
    var errorNonce by remember(method) { mutableIntStateOf(0) }

    val pinLengthError = stringResource(R.string.security_error_pin_length)
    val pinMismatchError = stringResource(R.string.security_error_pin_mismatch)
    val passwordLengthError = stringResource(R.string.security_error_password_length)
    val passwordMismatchError = stringResource(R.string.security_error_password_mismatch)
    val patternLengthError = stringResource(R.string.security_error_pattern_length)
    val patternMismatchError = stringResource(R.string.security_error_pattern_mismatch)

    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetGesturesEnabled = method != AppLockMethod.Pattern,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = spacing.md)
                .padding(bottom = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val title = when (method) {
                AppLockMethod.Pin -> if (isConfirmStep) {
                    stringResource(R.string.security_setup_pin_confirm_title)
                } else {
                    stringResource(R.string.security_setup_pin_title)
                }
                AppLockMethod.Password -> if (isConfirmStep) {
                    stringResource(R.string.security_setup_password_confirm_title)
                } else {
                    stringResource(R.string.security_setup_password_title)
                }
                AppLockMethod.Pattern -> if (isConfirmStep) {
                    stringResource(R.string.security_setup_pattern_confirm_title)
                } else {
                    stringResource(R.string.security_setup_pattern_title)
                }
                else -> ""
            }

            val subtitle = when (method) {
                AppLockMethod.Pin -> stringResource(R.string.security_setup_pin_subtitle)
                AppLockMethod.Password -> stringResource(R.string.security_setup_password_subtitle)
                AppLockMethod.Pattern -> stringResource(R.string.security_setup_pattern_subtitle)
                else -> ""
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height(spacing.xs))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(spacing.sm))
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(spacing.md))

            when (method) {
                AppLockMethod.Pin -> {
                    fun submitPin() {
                        if (!isConfirmStep) {
                            if (!SecurityCredentialHasher.isValidPin(currentPin)) {
                                errorMessage = pinLengthError
                                errorNonce++
                                return
                            }
                            firstEntry = currentPin
                            currentPin = ""
                            errorMessage = null
                            isConfirmStep = true
                        } else {
                            if (currentPin == firstEntry) {
                                onCredentialConfirmed(firstEntry)
                            } else {
                                currentPin = ""
                                errorMessage = pinMismatchError
                                errorNonce++
                            }
                        }
                    }

                    PinPadInput(
                        pin = currentPin,
                        onPinChange = { updated ->
                            currentPin = updated
                            errorMessage = null
                        },
                        onSubmit = ::submitPin,
                        submitLabel = if (isConfirmStep) {
                            stringResource(R.string.common_confirm)
                        } else {
                            stringResource(R.string.common_continue)
                        },
                        isError = errorMessage != null,
                        errorNonce = errorNonce,
                    )
                }

                AppLockMethod.Password -> {
                    fun submitPassword() {
                        if (!isConfirmStep) {
                            if (!SecurityCredentialHasher.isValidPassword(currentPassword)) {
                                errorMessage = passwordLengthError
                                return
                            }
                            firstEntry = currentPassword
                            currentPassword = ""
                            errorMessage = null
                            isConfirmStep = true
                        } else {
                            if (currentPassword == firstEntry) {
                                onCredentialConfirmed(firstEntry)
                            } else {
                                currentPassword = ""
                                errorMessage = passwordMismatchError
                            }
                        }
                    }

                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = {
                            currentPassword = it
                            errorMessage = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = {
                            Text(
                                text = if (isConfirmStep) {
                                    stringResource(R.string.security_password_confirm_label)
                                } else {
                                    stringResource(R.string.security_password_label)
                                },
                            )
                        },
                        visualTransformation = if (showPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = stringResource(R.string.security_toggle_password_visibility),
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitPassword() }),
                        isError = errorMessage != null,
                    )

                    Spacer(modifier = Modifier.height(spacing.md))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                    ) {
                        if (isConfirmStep) {
                            AppTextButton(
                                onClick = {
                                    isConfirmStep = false
                                    currentPassword = ""
                                    firstEntry = ""
                                    errorMessage = null
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(R.string.common_back))
                            }
                        } else {
                            AppTextButton(
                                onClick = onDismiss,
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(R.string.common_cancel))
                            }
                        }
                        AppButton(
                            onClick = ::submitPassword,
                            enabled = currentPassword.isNotEmpty(),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text(
                                if (isConfirmStep) {
                                    stringResource(R.string.common_confirm)
                                } else {
                                    stringResource(R.string.common_continue)
                                },
                            )
                        }
                    }
                }

                AppLockMethod.Pattern -> {
                    PatternLockGrid(
                        resetKey = patternResetNonce,
                        isError = errorMessage != null,
                        onPatternCompleted = { nodes ->
                            if (!isConfirmStep) {
                                if (!SecurityCredentialHasher.isValidPattern(nodes)) {
                                    errorMessage = patternLengthError
                                    patternResetNonce++
                                } else {
                                    firstEntry = SecurityCredentialHasher.serializePattern(nodes)
                                    errorMessage = null
                                    isConfirmStep = true
                                    patternResetNonce++
                                }
                            } else {
                                val serialized = SecurityCredentialHasher.serializePattern(nodes)
                                if (serialized == firstEntry) {
                                    onCredentialConfirmed(firstEntry)
                                } else {
                                    errorMessage = patternMismatchError
                                    patternResetNonce++
                                }
                            }
                        },
                    )

                    Spacer(modifier = Modifier.height(spacing.sm))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        if (isConfirmStep) {
                            AppTextButton(
                                onClick = {
                                    isConfirmStep = false
                                    firstEntry = ""
                                    errorMessage = null
                                    patternResetNonce++
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(R.string.security_redraw_pattern))
                            }
                        } else {
                            AppTextButton(
                                onClick = onDismiss,
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text(stringResource(R.string.common_cancel))
                            }
                        }
                    }
                }

                else -> Unit
            }

            Spacer(modifier = Modifier.height(spacing.sm))

            Text(
                text = stringResource(R.string.security_setup_local_warning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = spacing.sm),
            )
        }
    }
}
