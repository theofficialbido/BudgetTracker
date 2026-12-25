package app.budgetsync.data

import android.content.Context
import app.budgetsync.TestDb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Where the pairing code is kept. The Keystore itself does not exist on the JVM, so a stand-in seals here. */
@RunWith(RobolectricTestRunner::class)
class PrefsTokenTest {
    private val stored get() = TestDb.context.getSharedPreferences("budgetsync", Context.MODE_PRIVATE)

    private object Reversing : SecretBox {
        override fun seal(plain: String) = "sealed:" + plain.reversed()
        override fun open(sealed: String) = sealed.removePrefix("sealed:").reversed()
    }

    private object Broken : SecretBox {
        override fun seal(plain: String): String? = null
        override fun open(sealed: String): String? = null
    }

    @Test fun theCodeIsStoredSealed() {
        Prefs(TestDb.context, Reversing).token = " ABCD-EFGH "
        assertEquals("ABCD-EFGH", Prefs(TestDb.context, Reversing).token)
        assertFalse(stored.all.values.any { it.toString().contains("ABCD-EFGH") })
    }

    @Test fun aCodeFromAnEarlierVersionIsSealedWhenRead() {
        stored.edit().putString("token", "ABCD-EFGH").commit()
        assertEquals("ABCD-EFGH", Prefs(TestDb.context, Reversing).token)
        assertFalse(stored.contains("token"))
        assertEquals("ABCD-EFGH", Prefs(TestDb.context, Reversing).token)
    }

    @Test fun clearingTheCodeRemovesTheSealedOne() {
        val prefs = Prefs(TestDb.context, Reversing)
        prefs.token = "ABCD-EFGH"
        prefs.token = ""
        assertEquals("", prefs.token)
        assertFalse(stored.contains(Prefs.TOKEN_SEALED))
    }

    @Test fun withoutAWorkingKeystoreThePairingStillWorks() {
        Prefs(TestDb.context, Broken).token = "ABCD-EFGH"
        assertEquals("ABCD-EFGH", Prefs(TestDb.context, Broken).token)
    }

    @Test fun aCodeWithoutLettersOrDigitsIsRefused() {
        val e = assertThrows(LinkException::class.java) { BaseCampClient("192.0.2.1:8765", "----") }
        assertEquals(LinkException.Kind.AUTH, e.kind)
    }
}
