package app.budgetsync.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsParserTest {
    private fun ok(body: String): ParsedSms {
        val parsed = SmsParser.parse(body)
        assertNotNull("should parse: $body", parsed)
        return parsed!!
    }

    private fun money(body: String): ParsedSms {
        val parsed = SmsParser.parse(body, includeIncoming = true)
        assertNotNull("should parse: $body", parsed)
        return parsed!!
    }

    private fun incoming(body: String): ParsedSms = money(body).also { assertTrue("should be incoming: $body", it.incoming) }

    @Test fun englishPurchaseWithMerchant() {
        val p = ok("Purchase of EGP 250.50 at CARREFOUR MAADI on 12/09 with card ending 1234")
        assertEquals(250.5, p.amount, 0.001)
        assertEquals("CARREFOUR MAADI", p.merchant)
    }

    @Test fun debitedIgnoresBalanceAmount() {
        val p = ok("Your account was debited with LE 1,200 at Amazon. Balance: LE 5,000")
        assertEquals(1200.0, p.amount, 0.001)
        assertEquals("Amazon", p.merchant)
    }

    @Test fun amountBeforeCurrency() {
        assertEquals(75.0, ok("POS transaction of 75 EGP approved").amount, 0.001)
    }

    @Test fun balanceFirstStillPicksSpending() {
        assertEquals(90.0, ok("Available balance EGP 4,000. You paid EGP 90 at Uber").amount, 0.001)
    }

    @Test fun arabicDigitsAndMerchant() {
        val p = ok("تم خصم مبلغ ٣٥٠ جنيه لدى كارفور")
        assertEquals(350.0, p.amount, 0.001)
        assertEquals("كارفور", p.merchant)
    }

    @Test fun arabicWithdrawalNoMerchant() {
        val p = ok("تم سحب 500 جنيه من ماكينة ATM")
        assertEquals(500.0, p.amount, 0.001)
    }

    @Test fun arabicPurchaseDecimalSeparator() {
        assertEquals(120.5, ok("تم شراء بمبلغ ١٢٠٫٥ جنيه عند سبينس").amount, 0.001)
    }

    @Test fun otpRejected() {
        assertNull(SmsParser.parse("Your OTP is 123456 for purchase of EGP 100"))
        assertNull(SmsParser.parse("رمز التحقق 4821 لعملية شراء بمبلغ 100 جنيه"))
    }

    @Test fun incomingMoneyRejected() {
        assertNull(SmsParser.parse("EGP 5,000 has been credited to your account"))
        assertNull(SmsParser.parse("تم إيداع 1000 جنيه في حسابك"))
        assertNull(SmsParser.parse("Refund of EGP 300 received"))
    }

    @Test fun creditNoticeMentioningAPurchaseLimitIsRejected() {
        assertNull(SmsParser.parse("Your account was credited with EGP 5,000. Daily purchase limit EGP 10,000"))
        assertNull(SmsParser.parse("تم إيداع 2000 جنيه. الحد اليومي للشراء 10000 جنيه"))
    }

    @Test fun debitStillAcceptedWhenTheTextAlsoMentionsCredit() {
        // a transfer: money leaves this account and is credited to someone else
        assertEquals(500.0, ok("EGP 500 debited from your account and credited to Ahmed").amount, 0.001)
    }

    @Test fun noAmountOrNoSpendingWordRejected() {
        assertNull(SmsParser.parse("Purchase approved at Carrefour"))
        assertNull(SmsParser.parse("Your balance is EGP 500"))
        assertNull(SmsParser.parse("Hello, how are you?"))
    }

    @Test fun wordsContainingLeAreNotCurrency() {
        assertNull(SmsParser.parse("Debit alert: SALE 50 items at store"))
    }

    // Incoming money (IPN transfers, salary)

    @Test fun ipnCreditIsIncomeWithSender() {
        val p = incoming("Your account **1234 has been credited with EGP 1,500.00 via IPN transfer from AHMED MOHAMED on 28/11/2026. Available balance EGP 6,200.00")
        assertEquals(1500.0, p.amount, 0.001)
        assertEquals("AHMED MOHAMED", p.merchant)
        assertTrue(p.ipn)
    }

    @Test fun bankIpnReceivedMessage() {
        // a bank's incoming-transfer wording (synthetic values); it names no sender
        val body = "IPN transfer received with amount of EGP 500.00 on 0000 on 01/01 at 08:00 PM. Ref# 0000aaaa. For more details call 19999."
        val p = incoming(body)
        assertEquals(500.0, p.amount, 0.001)
        assertEquals("", p.merchant)
        assertTrue(p.ipn)
        assertNull("not offered when income detection is off", SmsParser.parse(body))
        assertEquals(1250.75, incoming(body.replace("500.00", "1,250.75")).amount, 0.001)
    }

    @Test fun bankIpnSentMessageIsSpending() {
        // a bank's outgoing-transfer wording (synthetic values): it names no one, only the card it left ("from 0000")
        val body = "IPN transfer sent with amount of EGP 50.00 from 0000 on 01/01 at 01:00 AM. Ref# 0000bbbb. For more details call 19999."
        for (income in listOf(true, false)) {
            val v = SmsParser.analyze(body, includeIncoming = income)
            assertEquals(SmsParser.Reason.SPENDING, v.reason)
            val p = v.parsed!!
            assertEquals(50.0, p.amount, 0.001)
            assertFalse("money sent is never income", p.incoming)
            assertTrue(p.ipn)
            assertTrue(p.sent)
            assertEquals("", p.merchant)
            assertEquals("0000", p.cardRef)
        }
        assertEquals(950.0, SmsParser.parse(body.replace("50.00", "950.00"))!!.amount, 0.001)
    }

    @Test fun instapayReceived() {
        val p = incoming("You have received EGP 300 from Sara Ali via InstaPay. Ref 123456")
        assertEquals(300.0, p.amount, 0.001)
        assertEquals("Sara Ali", p.merchant)
        assertTrue(p.ipn)
    }

    @Test fun ipnNamingTheSenderIsIncomingEvenWithoutACreditWord() {
        val p = incoming("IPN EGP 750 from SAMPLE PAYER, ref 5521")
        assertEquals(750.0, p.amount, 0.001)
        assertEquals("SAMPLE PAYER", p.merchant)
    }

    @Test fun sentYouIsIncoming() {
        val p = incoming("AHMED sent you EGP 400 via InstaPay")
        assertEquals(400.0, p.amount, 0.001)
        assertTrue(p.ipn)
    }

    @Test fun arabicInstantTransferIn() {
        val p = incoming("تم إضافة مبلغ ٢٠٠٠ جنيه إلى حسابك من أحمد محمد عن طريق تحويل لحظي")
        assertEquals(2000.0, p.amount, 0.001)
        assertEquals("أحمد محمد", p.merchant)
        assertTrue(p.ipn)
    }

    @Test fun arabicInstapayReceivedFromSomeone() {
        val p = incoming("تم استلام تحويل انستاباي بمبلغ 500 جنيه من طرف محمود علي")
        assertEquals(500.0, p.amount, 0.001)
        assertEquals("محمود علي", p.merchant)
    }

    @Test fun salaryIsIncomeButNotIpn() {
        val p = incoming("Salary of EGP 12,000 credited to your account")
        assertEquals(12000.0, p.amount, 0.001)
        assertFalse(p.ipn)
    }

    @Test fun incomingIgnoredUnlessSwitchedOn() {
        assertNull(SmsParser.parse("You have received EGP 300 from Sara Ali via InstaPay"))
    }

    @Test fun incomingTransferToYourAccountNumberIsIncome() {
        val p = incoming("Incoming transfer of EGP 500 to account ****1234")
        assertEquals(500.0, p.amount, 0.001)
        assertFalse(p.sent)
        assertEquals("1234", p.cardRef)
        // a fee for it is still spending
        assertFalse(money("Incoming transfer fee of EGP 5 debited from account ****1234").incoming)
    }

    @Test fun sentIpnTransfersStaySpending() {
        val en = money("IPN transfer of EGP 500.00 to AHMED MOHAMED was successful. Ref 998877")
        assertFalse(en.incoming)
        assertEquals(500.0, en.amount, 0.001)
        assertTrue(en.ipn)
        assertFalse(money("You sent EGP 200 to Omar via InstaPay").incoming)
        assertFalse(money("تم تحويل مبلغ 500 جنيه إلى أحمد محمد عبر انستاباي").incoming)
        assertFalse(money("EGP 500 debited from your account and credited to Ahmed").incoming)
    }

    @Test fun offersAndCardRepaymentsAreNotIncome() {
        assertNull(SmsParser.parse("Get 10% cashback up to EGP 100 on your card purchases", includeIncoming = true))
        assertNull(SmsParser.parse("Thank you. Your credit card payment of EGP 2,000.00 has been received", includeIncoming = true))
        assertNull(SmsParser.parse("Refund of EGP 300 received", includeIncoming = true))
    }

    @Test fun declinedOrFailedIsIgnored() {
        assertNull(SmsParser.parse("Purchase of EGP 500 at Zara was declined"))
        assertNull(SmsParser.parse("IPN transfer of EGP 500 from Ahmed failed", includeIncoming = true))
        assertNull(SmsParser.parse("عملية شراء بمبلغ 500 جنيه مرفوضة"))
    }

    // Notifications from a money app (Telda)

    private fun app(body: String) = SmsParser.parse(body, includeIncoming = true, fromMoneyApp = true)

    @Test fun moneyAppIncomingNeedsNoAccountWord() {
        val p = app("Money received\nYou received EGP 500 from @sara")!!
        assertTrue(p.incoming)
        assertEquals(500.0, p.amount, 0.001)
        assertEquals("@sara", p.merchant)
        assertNull("an SMS saying the same is too vague", SmsParser.parse("You received EGP 500 from @sara", includeIncoming = true))
    }

    @Test fun moneyAppSpendingAndSending() {
        val spent = app("Payment successful\nYou spent EGP 120.50 at Talabat")!!
        assertFalse(spent.incoming)
        assertEquals(120.5, spent.amount, 0.001)
        assertEquals("Talabat", spent.merchant)
        val sent = app("You sent EGP 200 to @ahmed")!!
        assertFalse(sent.incoming)
        assertEquals(200.0, sent.amount, 0.001)
    }

    @Test fun moneyAppOffersRequestsAndOtpsIgnored() {
        assertNull(app("Get 5% cashback up to EGP 50 this weekend"))
        assertNull(app("Ahmed requested EGP 200 from you"))
        assertNull(app("Your OTP for a payment of EGP 300 is 4821"))
    }

    // Reversals

    private fun reversal(body: String, income: Boolean = true, app: Boolean = false): ParsedSms {
        val v = SmsParser.analyze(body, includeIncoming = income, fromMoneyApp = app)
        assertEquals("should be a reversal: $body", SmsParser.Reason.REVERSAL, v.reason)
        assertTrue(v.parsed!!.reversal)
        assertFalse("a reversal is never income: $body", v.parsed!!.incoming)
        return v.parsed!!
    }

    @Test fun englishReversals() {
        val p = reversal("Your transaction of EGP 500.00 at TALABAT has been reversed. Available balance EGP 3,200")
        assertEquals(500.0, p.amount, 0.001)
        assertEquals("TALABAT", p.merchant)
        assertEquals(250.75, reversal("Reversal of EGP 250.75 credited to your account ending 1234").amount, 0.001)
        assertEquals(90.0, reversal("Transaction reversal: EGP 90 at Uber was refunded to your card", income = false).amount, 0.001)
        assertEquals(120.0, reversal("Payment reversed\nEGP 120 at Talabat was returned to your wallet", app = true).amount, 0.001)
    }

    @Test fun arabicReversals() {
        assertEquals(500.0, reversal("تم عكس العملية بمبلغ ٥٠٠ جنيه لدى طلبات").amount, 0.001)
        assertEquals("طلبات", reversal("تم عكس العملية بمبلغ ٥٠٠ جنيه لدى طلبات").merchant)
        assertEquals(300.0, reversal("تم إلغاء العملية بمبلغ 300 جنيه وإضافة المبلغ إلى حسابك").amount, 0.001)
        assertEquals(75.5, reversal("عكس عملية شراء بمبلغ 75.5 ج.م").amount, 0.001)
    }

    @Test fun reversalIsNotCountedAsIncome() {
        // used to be read as incoming money because of "reversed" and "credited"
        val body = "EGP 1,000 reversed and credited to your account"
        assertNull("not offered as income", SmsParser.parse(body, includeIncoming = true)?.takeIf { it.incoming })
        assertEquals(SmsParser.Reason.REVERSAL, SmsParser.analyze(body, includeIncoming = true).reason)
    }

    @Test fun refundIsStillIncome() {
        val p = incoming("Refund of EGP 300 credited to your account from AMAZON")
        assertEquals(300.0, p.amount, 0.001)
        assertFalse(p.reversal)
        assertTrue(incoming("تم استرداد 150 جنيه إلى حسابك").incoming)
    }

    @Test fun otpAndFailedStillWinOverReversal() {
        assertEquals(SmsParser.Reason.OTP, SmsParser.analyze("Your OTP 1234 to confirm the reversal of EGP 100").reason)
        assertEquals(SmsParser.Reason.FAILED, SmsParser.analyze("Reversal of EGP 100 failed").reason)
    }

    // Accounts: cash withdrawals and transfers out

    @Test fun cashWithdrawalAndTransferOutAreFlagged() {
        assertTrue(ok("ATM withdrawal of EGP 2,000 from your account").cash)
        assertTrue(ok("تم سحب 500 جنيه من ماكينة ATM").cash)
        assertFalse(ok("Purchase of EGP 250.50 at CARREFOUR MAADI").cash)
        assertTrue(money("IPN transfer of EGP 500.00 to AHMED MOHAMED was successful").sent)
        assertFalse(ok("Purchase of EGP 250.50 at CARREFOUR MAADI").sent)
    }

    // Reasons kept in the training log

    @Test fun reasonsExplainEachDecision() {
        fun r(body: String, income: Boolean = true) = SmsParser.analyze(body, includeIncoming = income).reason
        assertEquals(SmsParser.Reason.SPENDING, r("Purchase of EGP 250.50 at CARREFOUR MAADI"))
        assertEquals(SmsParser.Reason.INCOMING, r("IPN transfer received with amount of EGP 500.00 on 0000 on 01/01 at 08:00 PM."))
        assertEquals(SmsParser.Reason.INCOMING_OFF, r("IPN transfer received with amount of EGP 500.00 on 0000", income = false))
        assertEquals(SmsParser.Reason.OTP, r("Your OTP is 123456 for purchase of EGP 100"))
        assertEquals(SmsParser.Reason.FAILED, r("Purchase of EGP 500 at Zara was declined"))
        assertEquals(SmsParser.Reason.OFFER, r("Get 10% cashback up to EGP 100 on your card purchases"))
        assertEquals(SmsParser.Reason.CARD_PAYMENT, r("Thank you. Your credit card payment of EGP 2,000.00 has been received"))
        assertEquals(SmsParser.Reason.NO_ACCOUNT, r("Refund of EGP 300 received"))
        assertEquals(SmsParser.Reason.NO_AMOUNT, r("Purchase approved at Carrefour"))
        assertEquals(SmsParser.Reason.NOT_MONEY, r("Hello, how are you?"))
    }

    // Wordings of supported banks and wallets, with invented merchants, names, numbers and amounts

    private fun verdict(body: String, app: Boolean = false) = SmsParser.analyze(body, includeIncoming = true, fromMoneyApp = app)

    @Test fun qnbCardPurchase() {
        val p = ok(
            "Your Debit Card **1234 had a Successful transaction of EGP 185.00 @PAYMOB*SAMPLE CAFE,your available " +
                "bal.EGP400.00 for lost/stolen card call 19999"
        )
        assertEquals(185.0, p.amount, 0.001)
        assertEquals("PAYMOB*SAMPLE CAFE", p.merchant)
        assertEquals("1234", p.cardRef)
        assertFalse(p.incoming)
    }

    @Test fun qnbMerchantPaddingCollapses() {
        val p = ok(
            "Your Debit Card **1234 had a Successful transaction of EGP 3000.00 @SAMPLE                  CA,your available " +
                "bal.EGP200.00 for lost/stolen card call 19999"
        )
        assertEquals(3000.0, p.amount, 0.001)
        assertEquals("SAMPLE CA", p.merchant)
    }

    @Test fun qnbIpnReceivedNamesNoOne() {
        val v = verdict("IPN transfer received with amount of EGP 3000.00 on 5678 on 02/01 at 09:00 AM. Ref# 0000cccc. For more details call 19999.")
        assertEquals(SmsParser.Reason.INCOMING, v.reason)
        assertEquals(3000.0, v.parsed!!.amount, 0.001)
        assertTrue(v.parsed!!.ipn)
        assertEquals("", v.parsed!!.merchant)
    }

    @Test fun qnbCardReversal() {
        val p = reversal("Your transaction with Debit Card **1234 @Sample Top Up APP with EGP 320.00 has been reversed")
        assertEquals(320.0, p.amount, 0.001)
        assertEquals("Sample Top Up APP", p.merchant)
    }

    @Test fun hsbcIpnInwardNamesPayer() {
        val p = incoming(
            "Your HSBC Account ********9999 was credited with IPN inward transfer for EGP 2,400.00 on 02-01-2026 20:00 from " +
                "SAMPLE NAME with reference 0000dddd. For further details, please contact HSBC call centre"
        )
        assertEquals(2400.0, p.amount, 0.001)
        assertEquals("SAMPLE NAME", p.merchant)
        assertTrue(p.ipn)
        assertEquals("9999", p.cardRef)
    }

    @Test fun hsbcPurchaseIgnoresMaskedAccountAndFindsMerchant() {
        // the tail of the masked account ("-678 EGP") used to be read as the amount
        val body = "From HSBC: 01JAN26 SAMPLE MARKET Purchase from 000-000***-678 EGP 295.00- Your available balance is EGP 2,000.00"
        val v = SmsParser.analyze(body, includeIncoming = true)
        assertEquals(SmsParser.Reason.SPENDING, v.reason)
        assertEquals(295.0, v.parsed!!.amount, 0.001)
        assertEquals("SAMPLE MARKET", v.parsed!!.merchant)
        assertEquals("678", v.parsed!!.cardRef)
        assertFalse(v.parsed!!.incoming)
    }

    @Test fun maskedNumbersBeforeCurrencyAreNeverAmounts() {
        assertNull(SmsParser.parse("Purchase on card xxxx1234 EGP"))
        assertEquals(40.0, ok("Purchase on card **1234 EGP 40 at Shell").amount, 0.001)
        assertEquals(75.0, ok("POS transaction of 75 EGP approved").amount, 0.001)
    }

    @Test fun atmIsNotAMerchant() {
        assertEquals("", ok("ATM withdrawal of EGP 2,000 from your account").merchant)
        assertEquals("Shell", ok("Purchase of EGP 40 at Shell").merchant)
    }

    @Test fun teldaWordings() {
        val received = verdict("You received an IPN transfer for EGP 3,200", app = true)
        assertEquals(SmsParser.Reason.INCOMING, received.reason)
        assertEquals(3200.0, received.parsed!!.amount, 0.001)
        assertTrue(received.parsed!!.ipn)

        val spent = verdict("You spent EGP 105 at Kashier Sample Sch\nBalance: EGP 3,000.00", app = true).parsed!!
        assertEquals(105.0, spent.amount, 0.001)
        assertEquals("Kashier Sample Sch", spent.merchant)
        assertFalse(spent.incoming)

        val gift = verdict("Sent you EGP 100 for \"Monthly sub.\"", app = true).parsed!!
        assertTrue(gift.incoming)
        assertEquals(100.0, gift.amount, 0.001)
        assertEquals("the note is kept when no one is named", "Monthly sub.", gift.merchant)
        assertEquals("@sara", app("You received EGP 500 from @sara for \"dinner\"")!!.merchant)
    }

    @Test fun teldaPotMovesAreNotMoney() {
        for (body in listOf(
            "Your transfer from Main Account to Savings space was successful",
            "Your transfer from Savings space to Main Account was successful",
            "Your transfer of EGP 500 from Main Account to Rainy Day space was successful",
        )) assertEquals(body, SmsParser.Reason.NOT_MONEY, verdict(body, app = true).reason)
        // the same words from a bank are about a real transfer
        assertEquals(SmsParser.Reason.SPENDING, verdict("Transfer of EGP 500 to SAMPLE NAME was successful").reason)
    }

    @Test fun failedPinIsAFailureNotAnOtp() {
        assertEquals(
            SmsParser.Reason.FAILED, verdict("Your cash withdrawal of EGP 500 has failed due to incorrect PIN", app = true).reason,
        )
        assertEquals(SmsParser.Reason.OTP, verdict("Your OTP for a payment of EGP 300 is 4821").reason)
    }

    // Which card or account a message is about

    @Test fun cardRefIsTheLastDigitsOfYourCardOrAccount() {
        assertEquals("1234", SmsParser.findCardRef("Purchase of EGP 250 at SAMPLE MARKET with card ending 1234"))
        assertEquals("4321", SmsParser.findCardRef("Your Debit Card **4321 had a Successful transaction of EGP 10.00"))
        assertEquals("5678", SmsParser.findCardRef("Your Account XXXXXXXX5678 was credited with EGP 100"))
        assertEquals("0000", SmsParser.findCardRef("IPN transfer sent with amount of EGP 50.00 from 0000 on 01/01"))
        assertEquals("678", SmsParser.findCardRef("Purchase from 000-000***-678 EGP 95.00"))
        assertEquals("2468", SmsParser.findCardRef("تم خصم 100 جنيه من بطاقة رقم 2468"))
        assertEquals("", SmsParser.findCardRef("You spent EGP 105 at Sample Cafe"))
        assertEquals("not a year or a date", "", SmsParser.findCardRef("Salary of EGP 100 credited on 01/01/2026"))
    }

    @Test fun cardRefSkipsTheNumberMoneyWasSentTo() {
        assertEquals("", SmsParser.findCardRef("You sent EGP 200 to ****9876 via InstaPay"))
        assertEquals("1111", SmsParser.findCardRef("EGP 200 sent from card **1111 to ****9876"))
        assertEquals("1234", SmsParser.parse("Purchase of EGP 40 at Sample Fuel with card ending 1234")!!.cardRef)
    }

    // ---- Telda transfers that name no amount --------------------------------------------------------------------

    private fun telda(body: String) = SmsParser.analyze(body, includeIncoming = true, fromMoneyApp = true)

    @Test fun teldaTransferWithoutAmountIsKeptWithAmountZero() {
        val v = telda("Transfer successful\nYour transfer to Sample Name was sent successfully")
        assertEquals(SmsParser.Reason.NEEDS_AMOUNT, v.reason)
        assertEquals(0.0, v.parsed!!.amount, 0.0)
        assertEquals("Sample Name", v.parsed!!.merchant)
        assertTrue(v.parsed!!.sent)
        assertFalse(v.parsed!!.incoming)

        val handle = telda("You sent money to @samplename")
        assertEquals(SmsParser.Reason.NEEDS_AMOUNT, handle.reason)
        assertEquals("samplename", handle.parsed!!.merchant)
    }

    @Test fun teldaTransferToOwnAccountNamesIt() {
        val v = telda("Your transfer to your Savings account was successful")
        assertEquals(SmsParser.Reason.NEEDS_AMOUNT, v.reason)
        assertEquals("Savings", v.parsed!!.merchant)
    }

    @Test fun sameTextAsBankSmsStillHasNoAmount() {
        val v = SmsParser.analyze("Transfer successful\nYour transfer to Sample Name was sent successfully", includeIncoming = true)
        assertNull(v.parsed)
        assertEquals(SmsParser.Reason.NO_AMOUNT, v.reason)
    }

    @Test fun teldaPotMoveFailedAndIncomingWithoutAmountStayIgnored() {
        assertEquals(SmsParser.Reason.NOT_MONEY, telda("Your transfer from Main Account to Savings space was successful").reason)
        assertEquals(SmsParser.Reason.FAILED, telda("Your transfer to Sample Name failed").reason)
        assertNull(telda("Sample Name sent you money").parsed)
    }

    @Test fun teldaNotificationWithAnAmountIsUnchanged() {
        val v = telda("You sent EGP 200 to Sample Name")
        assertEquals(SmsParser.Reason.SPENDING, v.reason)
        assertEquals(200.0, v.parsed!!.amount, 0.0)
    }
}
