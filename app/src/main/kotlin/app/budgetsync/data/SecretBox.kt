package app.budgetsync.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps a small secret unreadable in the settings file. */
interface SecretBox {
    /** [plain] sealed, or null when it cannot be sealed so that [open] gives it back. */
    fun seal(plain: String): String?

    /** What was sealed, or null when it can no longer be opened. */
    fun open(sealed: String): String?
}

/** AES-GCM with a key made and kept in the Android Keystore. */
object KeystoreBox : SecretBox {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "basecamp_pairing_code"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    /** The last one opened: the code is asked for on every change, and the Keystore is slow. */
    @Volatile private var last: Pair<String, String>? = null

    override fun seal(plain: String): String? = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val sealed = Base64.getEncoder().encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)))
        sealed.takeIf { decrypt(it) == plain }
    }.getOrNull()

    override fun open(sealed: String): String? {
        last?.let { (s, plain) -> if (s == sealed) return plain }
        return runCatching { decrypt(sealed) }.getOrNull()?.also { last = sealed to it }
    }

    private fun decrypt(sealed: String): String {
        val bytes = Base64.getDecoder().decode(sealed)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        return String(c.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
    }

    @Synchronized private fun key(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
        )
        return generator.generateKey()
    }
}
