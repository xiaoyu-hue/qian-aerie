// Copyright 2027 xiaoyu-hue
// SPDX-License-Identifier: Apache-2.0

package app.aerie.qian.feature.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.aerie.qian.R
import app.aerie.qian.core.security.AppLock
import kotlinx.coroutines.delay

/**
 * 应用锁解锁页：覆盖整个应用界面，生物识别优先（可用时进入页面自动弹出），PIN 兜底。
 * 成功解锁通过 [appLock.unlock] 置位状态流，由外壳移除本页。
 */
@Composable
fun LockScreen(appLock: AppLock, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var pin by rememberSaveable { mutableStateOf("") }
    var wrongPin by rememberSaveable { mutableStateOf(false) }
    var biometricFailed by rememberSaveable { mutableStateOf(false) }
    var cooldownMs by remember { mutableLongStateOf(0L) }
    val biometricAvailable = remember { appLock.biometricAvailable(context) }

    fun refreshCooldown() {
        cooldownMs = appLock.remainingCooldownMs()
    }

    fun tryPin() {
        wrongPin = false
        if (appLock.verifyPin(pin)) {
            appLock.unlock()
        } else {
            wrongPin = true
            pin = ""
            refreshCooldown()
        }
    }

    fun showBiometric() {
        val fragmentActivity = activity ?: return
        val prompt = BiometricPrompt(
            fragmentActivity,
            ContextCompat.getMainExecutor(fragmentActivity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    appLock.unlock()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        errorCode == BiometricPrompt.ERROR_USER_CANCELED
                    ) {
                        return
                    }
                    biometricFailed = true
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(fragmentActivity.getString(R.string.lock_biometric_title))
            .setSubtitle(fragmentActivity.getString(R.string.lock_biometric_subtitle))
            .setNegativeButtonText(fragmentActivity.getString(R.string.lock_biometric_negative))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(Unit) {
        if (biometricAvailable) showBiometric()
    }
    LaunchedEffect(cooldownMs) {
        if (cooldownMs > 0L) {
            delay(cooldownMs)
            refreshCooldown()
        }
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.lock_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            if (biometricAvailable) {
                OutlinedButton(onClick = { showBiometric() }, modifier = Modifier.padding(top = 24.dp)) {
                    Text(stringResource(R.string.lock_use_biometric))
                }
            }
            if (biometricFailed) {
                Text(
                    stringResource(R.string.lock_biometric_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            OutlinedTextField(
                value = pin,
                onValueChange = { value ->
                    wrongPin = false
                    if (value.length <= 6 && value.all { it.isDigit() }) pin = value
                },
                label = { Text(stringResource(R.string.lock_pin_label)) },
                isError = wrongPin || cooldownMs > 0L,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                modifier = Modifier.padding(top = 16.dp),
            )
            if (cooldownMs > 0L) {
                Text(
                    stringResource(R.string.lock_too_many_attempts, cooldownMs / 1000 + 1),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else if (wrongPin) {
                Text(
                    stringResource(R.string.lock_pin_wrong),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Button(
                onClick = { tryPin() },
                enabled = pin.length >= 4 && cooldownMs == 0L,
                modifier = Modifier.padding(top = 16.dp),
            ) {
                Text(stringResource(R.string.lock_unlock))
            }
        }
    }
}
