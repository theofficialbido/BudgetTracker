package com.bido.budgetsync.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingLogTest {
    @Test fun otpDigitsAreMasked() {
        assertEquals("Your OTP is ###### for purchase of EGP ###", TrainingLog.safeText("Your OTP is 123456 for purchase of EGP 100"))
        assertEquals("رمز التحقق #### لعملية شراء", TrainingLog.safeText("رمز التحقق ٤٨٢١ لعملية شراء"))
    }

    @Test fun ordinaryMessagesAreKeptAsTheyAre() {
        val ipn = "IPN transfer received with amount of EGP 500.00 on 3164 on 28/11 at 08:49 PM. Ref# a43968c1. For more details call 16607."
        assertEquals(ipn, TrainingLog.safeText(ipn))
    }
}
