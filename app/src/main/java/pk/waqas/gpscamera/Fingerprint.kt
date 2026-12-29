package pk.waqas.gpscamera

import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.widget.Button
import android.widget.LinearLayout
import androidx.annotation.RequiresApi

// Adds a fingerprint button to the PIN screen. The PIN always still works.
@RequiresApi(28)
internal fun MainActivity.addFingerprint(screen: LinearLayout, unlock: () -> Unit) {
    screen.addView(Button(this).apply {
        text = t("Use fingerprint", "فنگر پرنٹ استعمال کریں")
        setOnClickListener {
            BiometricPrompt.Builder(context)
                .setTitle(t("Unlock", "کھولیں"))
                .setNegativeButton(t("Use PIN", "پن استعمال کریں"), mainExecutor) { _, _ -> }
                .build()
                .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = unlock()
                    override fun onAuthenticationError(code: Int, message: CharSequence) = toast(message.toString())
                })
        }
    })
}
