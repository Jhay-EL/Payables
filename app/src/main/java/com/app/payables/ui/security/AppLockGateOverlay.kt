package com.app.payables.ui.security

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.app.payables.R
import com.app.payables.theme.AppBackdropSurface
import com.app.payables.theme.AppButton
import com.app.payables.theme.AppGradientPreset
import com.app.payables.theme.AppIconBadge
import com.app.payables.theme.AppTextButton
import com.app.payables.theme.LocalAppDimensions
import com.app.payables.util.AppLockMethod
import com.app.payables.util.BiometricAuthHelper
import com.app.payables.util.BiometricAvailability
import com.app.payables.util.SecurityCredentialHasher
import com.app.payables.util.SettingsManager
import com.app.payables.util.findFragmentActivity

@Composable
fun AppLockGateOverlay(
    settingsManager: SettingsManager,
    useGradientBackground: Boolean,
    gradientPreset: AppGradientPreset,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = remember(context) { context.findFragmentActivity() }
    val (spacing, radii, iconSizes) = LocalAppDimensions.current

    val lockMethod = remember { settingsManager.getAppLockMethod() }
    val allowDeviceCredential = lockMethod == AppLockMethod.Biometrics
    val biometricAvailability = remember(context, lockMethod) {
        BiometricAuthHelper.checkAvailability(context, allowDeviceCredential = allowDeviceCredential)
    }
    val canUseBiometrics = (biometricAvailability == BiometricAvailability.Available) &&
        ((lockMethod == AppLockMethod.Biometrics) || (lockMethod.isCustomCredential && settingsManager.isBiometricQuickUnlockEnabled()))

    var enteredPin by remember { mutableStateOf("") }
    var enteredPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var errorNonce by remember { mutableIntStateOf(0) }
    var patternResetNonce by remember { mutableIntStateOf(0) }
    var biometricTriggerNonce by remember { mutableIntStateOf(0) }

    // Intercept Back so the user minimizes the app rather than dismissing the lock gate
    BackHandler(enabled = true) {
        activity?.moveTaskToBack(true)
    }

    fun launchBiometricPrompt() {
        val hostActivity = activity ?: return
        val negativeText = when (lockMethod) {
            AppLockMethod.Pin -> resources.getString(R.string.security_fallback_pin)
            AppLockMethod.Password -> resources.getString(R.string.security_fallback_password)
            AppLockMethod.Pattern -> resources.getString(R.string.security_fallback_pattern)
            else -> null
        }
        BiometricAuthHelper.authenticate(
            activity = hostActivity,
            title = resources.getString(R.string.security_biometric_prompt_title),
            subtitle = resources.getString(R.string.security_biometric_prompt_subtitle),
            negativeButtonText = negativeText,
            allowDeviceCredential = allowDeviceCredential,
            onSuccess = onUnlocked,
            onFallbackOrCancel = { },
            onError = { message ->
                if (message.isNotBlank()) {
                    errorMessage = message
                }
            },
        )
    }

    LaunchedEffect(canUseBiometrics, biometricTriggerNonce) {
        if (canUseBiometrics) {
            launchBiometricPrompt()
        }
    }

    AppBackdropSurface(
        modifier = Modifier.fillMaxSize(),
        useGradient = useGradientBackground,
        gradientPreset = gradientPreset,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.md, vertical = spacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                AppIconBadge(
                    backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                    size = iconSizes.heroBadgeContainer,
                    cornerRadius = radii.lg,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(iconSizes.lg),
                    )
                }

                Spacer(modifier = Modifier.height(spacing.md))

                Text(
                    text = stringResource(R.string.security_lock_screen_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(spacing.xs))

                val instruction = when (lockMethod) {
                    AppLockMethod.Biometrics -> stringResource(R.string.security_lock_screen_biometric_subtitle)
                    AppLockMethod.Pin -> stringResource(R.string.security_lock_screen_pin_subtitle)
                    AppLockMethod.Password -> stringResource(R.string.security_lock_screen_password_subtitle)
                    AppLockMethod.Pattern -> stringResource(R.string.security_lock_screen_pattern_subtitle)
                    AppLockMethod.None -> ""
                }
                Text(
                    text = instruction,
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

                Spacer(modifier = Modifier.height(spacing.lg))

                when (lockMethod) {
                    AppLockMethod.Pin -> {
                        PinPadInput(
                            pin = enteredPin,
                            onPinChange = {
                                enteredPin = it
                                errorMessage = null
                            },
                            onSubmit = {
                                if (settingsManager.verifySecurityCredential(enteredPin)) {
                                    onUnlocked()
                                } else {
                                    enteredPin = ""
                                    errorMessage = resources.getString(R.string.security_error_wrong_pin)
                                    errorNonce++
                                }
                            },
                            submitLabel = stringResource(R.string.security_unlock_button),
                            isError = errorMessage != null,
                            errorNonce = errorNonce,
                            showBiometricButton = canUseBiometrics,
                            onBiometricClick = {
                                errorMessage = null
                                biometricTriggerNonce++
                            },
                        )
                    }

                    AppLockMethod.Password -> {
                        fun verifyPassword() {
                            if (settingsManager.verifySecurityCredential(enteredPassword)) {
                                onUnlocked()
                            } else {
                                enteredPassword = ""
                                errorMessage = resources.getString(R.string.security_error_wrong_password)
                            }
                        }

                        OutlinedTextField(
                            value = enteredPassword,
                            onValueChange = {
                                enteredPassword = it
                                errorMessage = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text(stringResource(R.string.security_password_label)) },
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
                            keyboardActions = KeyboardActions(onDone = { verifyPassword() }),
                            isError = errorMessage != null,
                        )

                        Spacer(modifier = Modifier.height(spacing.md))

                        AppButton(
                            onClick = ::verifyPassword,
                            enabled = enteredPassword.isNotEmpty(),
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.security_unlock_button))
                        }

                        if (canUseBiometrics) {
                            Spacer(modifier = Modifier.height(spacing.sm))
                            AppTextButton(
                                onClick = {
                                    errorMessage = null
                                    biometricTriggerNonce++
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fingerprint,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.security_use_biometrics))
                            }
                        }
                    }

                    AppLockMethod.Pattern -> {
                        PatternLockGrid(
                            resetKey = patternResetNonce,
                            isError = errorMessage != null,
                            onPatternCompleted = { nodes ->
                                val serialized = SecurityCredentialHasher.serializePattern(nodes)
                                if (settingsManager.verifySecurityCredential(serialized)) {
                                    onUnlocked()
                                } else {
                                    errorMessage = resources.getString(R.string.security_error_wrong_pattern)
                                    patternResetNonce++
                                }
                            },
                        )

                        if (canUseBiometrics) {
                            Spacer(modifier = Modifier.height(spacing.md))
                            AppTextButton(
                                onClick = {
                                    errorMessage = null
                                    biometricTriggerNonce++
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fingerprint,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.security_use_biometrics))
                            }
                        }
                    }

                    AppLockMethod.Biometrics -> {
                        if (biometricAvailability == BiometricAvailability.Available) {
                            AppButton(
                                onClick = {
                                    errorMessage = null
                                    biometricTriggerNonce++
                                },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fingerprint,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.security_unlock_with_biometrics))
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.security_biometrics_unavailable_on_lock),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    AppLockMethod.None -> {
                        LaunchedEffect(Unit) { onUnlocked() }
                    }
                }
            }
        }
    }
}
