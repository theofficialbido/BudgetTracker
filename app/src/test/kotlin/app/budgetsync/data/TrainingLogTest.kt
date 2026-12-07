package app.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingLogTest {
    @Test fun otpDigitsAreMasked() {
        assertEquals("Your OTP is ###### for purchase of EGP ###", TrainingLog.safeText("Your OTP is 123456 for purchase of EGP 100"))
        assertEquals("رمز التحقق #### لعملية شراء", TrainingLog.safeText("رمز التحقق ٤٨٢١ لعملية شراء"))
    }

    @Test fun ordinaryMessagesAreKeptAsTheyAre() {
        val ipn = "IPN transfer received with amount of EGP 500.00 on 0000 on 28/11 at 08:49 PM. Ref# 0000aaaa. For more details call 19999."
        assertEquals(ipn, TrainingLog.safeText(ipn))
    }
}
