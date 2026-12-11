package com.cohere.flow.security

import android.app.KeyguardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages Ultrasonic Fingerprint / Biometric Vault Locking for Cohere on Galaxy S26 Ultra.
 *
 * - Protects opening the Cohere app (History, Audio Vault, Scratchpad, Dictionary, API keys, Settings)
 * - Auto-locks after the user's configured background timeout (Immediate, 1m, 5m, 15m)
 * - Also provides lock-screen guard (`isDeviceKeyguardLocked`) so hardware triggers cannot capture audio while locked
 */
class BiometricLockManager(private val context: Context) {

    private val _isVaultLocked = MutableStateFlow(false)
    val isVaultLocked: StateFlow<Boolean> = _isVaultLocked.asStateFlow()

    @Volatile
    private var lastBackgroundedMs: Long = 0L

    @Volatile
    private var hasUnlockedInSession: Boolean = false

    fun isBiometricAvailable(): Boolean {
        val bm = BiometricManager.from(context)
        val auth = BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        return bm.canAuthenticate(auth) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun isDeviceKeyguardLocked(): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        return km.isDeviceLocked
    }

    fun onAppBackgrounded(lockEnabled: Boolean) {
        if (!lockEnabled) return
        lastBackgroundedMs = System.currentTimeMillis()
    }

    fun onAppForegrounded(lockEnabled: Boolean, timeoutSec: Int) {
        if (!lockEnabled) {
            _isVaultLocked.value = false
            return
        }
        if (!hasUnlockedInSession) {
            _isVaultLocked.value = true
            return
        }
        val elapsedSec = (System.currentTimeMillis() - lastBackgroundedMs) / 1000L
        if (lastBackgroundedMs > 0L && elapsedSec >= timeoutSec.coerceAtLeast(0)) {
            _isVaultLocked.value = true
        }
    }

    fun lockNow() {
        hasUnlockedInSession = false
        _isVaultLocked.value = true
    }

    fun markUnlocked() {
        hasUnlockedInSession = true
        lastBackgroundedMs = 0L
        _isVaultLocked.value = false
    }

    fun promptUnlock(
        activity: FragmentActivity,
        onError: (String) -> Unit = {},
        onSuccess: () -> Unit = {}
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                markUnlocked()
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    onError(errString.toString())
                }
            }
        }

        val prompt = BiometricPrompt(activity, executor, callback)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Cohere Vault")
            .setSubtitle("Verify fingerprint to access encrypted transcripts & audio")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        prompt.authenticate(promptInfo)
    }
}
