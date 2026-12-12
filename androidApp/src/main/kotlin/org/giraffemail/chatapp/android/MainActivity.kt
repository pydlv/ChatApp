package org.giraffemail.chatapp.android

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import org.giraffemail.chatapp.ChatApp
import org.giraffemail.chatapp.storage.AndroidBiometricVaultManager
import org.giraffemail.chatapp.storage.AndroidVaultUnlockResult
import org.giraffemail.chatapp.ui.ChatController
import org.giraffemail.chatapp.ui.VaultLockScreen

class MainActivity : FragmentActivity() {
    private lateinit var vaultManager: AndroidBiometricVaultManager
    private var controller by mutableStateOf<ChatController?>(null)
    private var isAuthenticating by mutableStateOf(true)
    private var lockError by mutableStateOf<String?>(null)
    private var isKeyInvalidated by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        vaultManager = AndroidBiometricVaultManager(applicationContext)

        setContent {
            val activeController = controller
            if (activeController != null) {
                ChatApp(controller = activeController)
            } else {
                VaultLockScreen(
                    isAuthenticating = isAuthenticating,
                    errorMessage = lockError,
                    isKeyInvalidated = isKeyInvalidated,
                    onUnlockClick = { triggerBiometricUnlock() },
                    onResetVaultClick = if (isKeyInvalidated) {
                        {
                            vaultManager.resetVault()
                            isKeyInvalidated = false
                            lockError = null
                            triggerBiometricUnlock()
                        }
                    } else {
                        null
                    },
                )
            }
        }

        triggerBiometricUnlock()
    }

    private fun triggerBiometricUnlock() {
        isAuthenticating = true
        lockError = null
        isKeyInvalidated = false

        vaultManager.unlock(this) { result ->
            when (result) {
                is AndroidVaultUnlockResult.Unlocked -> {
                    isAuthenticating = false
                    lockError = null
                    isKeyInvalidated = false
                    controller?.close()
                    controller = ChatController(dataStore = result.store)
                }

                is AndroidVaultUnlockResult.Cancelled -> {
                    isAuthenticating = false
                    lockError = result.reason
                    isKeyInvalidated = false
                }

                is AndroidVaultUnlockResult.KeyInvalidated -> {
                    isAuthenticating = false
                    lockError = result.reason
                    isKeyInvalidated = true
                }

                is AndroidVaultUnlockResult.Error -> {
                    isAuthenticating = false
                    lockError = result.reason
                    isKeyInvalidated = false
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        controller?.close()
        controller = null
    }
}
