package si.mojefinance.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import si.mojefinance.data.Store
import java.security.MessageDigest
import java.security.SecureRandom

/** Zaklepanje aplikacije: prstni odtis/obraz s PIN-om telefona ali lasten PIN. */
object Security {
    private const val AUTH = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun biometricAvailable(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun promptBiometric(activity: FragmentActivity, onSuccess: () -> Unit, onError: (String) -> Unit) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) =
                    onError(errString.toString())
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Odkleni Moje Finance")
            .setSubtitle("Prstni odtis, obraz ali PIN telefona")
            .setAllowedAuthenticators(AUTH)
            .build()
        prompt.authenticate(info)
    }

    private fun hash(pin: String, salt: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }

    fun setPin(pin: String) {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val salt = bytes.joinToString("") { "%02x".format(it) }
        Store.pinSalt = salt
        Store.pinHash = hash(pin, salt)
    }

    fun checkPin(pin: String): Boolean {
        val salt = Store.pinSalt ?: return false
        return hash(pin, salt) == Store.pinHash
    }
}
