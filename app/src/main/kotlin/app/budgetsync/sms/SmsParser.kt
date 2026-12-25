package app.budgetsync.sms

import app.budgetsync.data.Amounts

/**
 * What a bank message says. [incoming] is money that came in (a transfer, salary, deposit); it is offered as income, never as
 * an expense. [ipn] marks an instant (IPN / InstaPay) transfer. For spending [merchant] is where the money went; for incoming
 * money it is who sent it, when the message says. [reversal] means an earlier transaction was taken back: it is never income,
 * it may cancel the matching spending. [sent] is money this account sent to someone (perhaps your own other account) and
 * [cash] a cash (ATM) withdrawal. [balance] is what the message says the account holds after it ("Available balance
 * EGP 4,000"), when it says. [cardRef] is the last digits of the card or account number the message names ("card ending
 * 1234", "**1234", "from 1234"), empty when it names none.
 */
data class ParsedSms(
    val amount: Double,
    val merchant: String,
    val incoming: Boolean = false,
    val ipn: Boolean = false,
    val reversal: Boolean = false,
    val sent: Boolean = false,
    val cash: Boolean = false,
    val balance: Double? = null,
    val cardRef: String = "",
)

/**
 * Generic bank-SMS rules (English and Arabic): an amount next to EGP / LE / جنيه, and wording that says whether money went out
 * or came in. OTPs, declined or failed operations and offers are ignored. Incoming money is only returned when
 * [parse]'s includeIncoming is true. The same rules read notifications from a money app such as Telda (fromMoneyApp): there
 * the money is in your own wallet by definition, so incoming money does not have to mention an account.
 * Returns null when the message should be ignored.
 */
object SmsParser {
    private val currency = """(?:EGP|E\.G\.P|LE|L\.E|E£|جنيه|ج\.م)"""
    private val number = """(\d[\d,]*(?:\.\d+)?)"""
    private val amountAfter = Regex("""(?<![\p{L}])$currency\.?\s*$number""", RegexOption.IGNORE_CASE)
    /**
     * "75 EGP". The figure must stand on its own: the tail of a masked account number ("from 000-000***-000 EGP 100.00", as
     * HSBC writes its purchases) is never an amount, so a digit, '*', '-', 'x', '#', '/' or '.' just before it rules it out.
     */
    private val amountBefore = Regex("""(?<![\d*\-xX#/.])$number\s*$currency(?![\p{L}])""", RegexOption.IGNORE_CASE)
    private val balanceHint = Regex("""(balance|available|avail|limit|رصيد|متاح)""", RegexOption.IGNORE_CASE)

    /**
     * "balance" / "Avl Bal" / "رصيد" (also inside "الرصيد" and "رصيدك"), followed only by filler words ("is now", "available",
     * "الحالي") and the currency up to the figure. Any other word in between ("balance has been topped up with EGP 500") means
     * the figure is not the balance. A credit "limit" is never read as a balance.
     */
    private val balanceWord = Regex("""(?:\b(?:balance|bal)\b|رصيد)""", RegexOption.IGNORE_CASE)
    private val currencyWord = """(?<![\p{L}])$currency\.?(?![\p{L}])"""
    private val balanceFiller =
        """(?:[\s:=,.()]+|(?:is|now|of|your|the|available|avail|avl|current|new|remaining|ledger|after|transaction|txn|""" +
            """المتاح|الحالي|المتبقي|الجديد|هو|بعد|العملية|ك)(?![\p{L}])|$currencyWord)"""
    private val balanceTail = Regex("""^((?:$balanceFiller)*?)(-?)\s*$number(?:\s*($currencyWord))?""", RegexOption.IGNORE_CASE)
    private val currencyAlone = Regex(currencyWord, RegexOption.IGNORE_CASE)

    private val otpEn = Regex("""\b(otp|one[- ]time|verification|passcode|password|cvv|pin|code)\b""", RegexOption.IGNORE_CASE)
    private val otpAr = listOf("رمز", "كود", "كلمة السر", "كلمة المرور", "التحقق")

    /** Nothing actually moved: a declined card, a failed transfer. */
    private val failedEn = Regex("""\b(declined|failed|unsuccessful|rejected|not completed|insufficient)\b""", RegexOption.IGNORE_CASE)
    private val failedAr = listOf("رفض", "مرفوض", "فشل", "لم تتم", "غير ناجحة", "غير كاف")

    /**
     * An earlier transaction taken back: "has been reversed", "transaction reversal", "تم عكس العملية", "تم إلغاء العملية".
     * Never income, even when the money comes back to the account.
     */
    private val reversalEn = Regex("""\b(reversed|reversal|reversing|reverse)\b""", RegexOption.IGNORE_CASE)
    private val reversalAr = listOf(
        "تم عكس", "عكس العملية", "عكس عملية", "إلغاء العملية", "الغاء العملية", "إلغاء عملية", "الغاء عملية", "تم إلغاء", "تم الغاء",
    )

    /** Cash taken out at a machine. From the hub account that is money moving into Cash, not spending. */
    private val cashEn = Regex("""\b(atm|cash\s+withdrawal|withdrawal|withdrawn|withdraw)\b""", RegexOption.IGNORE_CASE)
    private val cashAr = listOf("سحب", "صراف", "ماكينة")

    private val spendEn = Regex(
        """\b(purchase|purchased|debited|debit|paid|payment|spent|withdrawal|withdrawn|withdraw|charged|pos|transaction|txn)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val spendAr = listOf("خصم", "شراء", "سحب", "دفع", "مدفوعات", "عملية")
    private val debitEn = Regex("""\b(debited|paid|spent|withdrawn|withdrawal|charged)\b""", RegexOption.IGNORE_CASE)
    private val debitAr = listOf("خصم", "سحب", "دفع")

    /**
     * A transfer this account sent: "you sent", "transfer of EGP 500 to SAMPLE NAME" (but not "to your account"), and the
     * wording that names no one but the card it left: "IPN transfer sent with amount of EGP 50.00 from 0000".
     */
    private val sentEn = Regex(
        """\byou\s+(?:have\s+)?(?:sent|transferred)\b|\b(?:sent|transfer|transferred)\b[^\n]{0,40}?\bto\s+(?!your\b|you\b)""" +
            """|\btransfer\s+sent\b""",
        RegexOption.IGNORE_CASE,
    )
    private val sentAr = Regex("""قمت\s+ب(?:تحويل|إرسال|ارسال)|(?:تحويل|إرسال|ارسال)[^\n]{0,40}?(?:إلى|الى)\s+(?!حساب)""")

    /** "Incoming transfer of EGP 500 to account ****1234": money that arrived, although it reads "transfer ... to". */
    private val incomingTransferEn = Regex("""\b(?:incoming|inward)\s+(?:\w+\s+)?transfer\b""", RegexOption.IGNORE_CASE)

    private val incomingEn = Regex(
        """\b(credited|received|receive|incoming|deposit|deposited|refund|refunded|salary|cashback)\b|""" +
            """\bto\s+your\s+(?:account|acc|a/c|card|wallet)\b|\bsent\s+you\b""",
        RegexOption.IGNORE_CASE,
    )
    private val incomingAr = listOf(
        "إيداع", "ايداع", "أودع", "استلام", "استلمت", "استقبال", "استرداد", "راتب", "إضافة", "اضافة", "وارد",
        "إلى حسابك", "الى حسابك", "لحسابك",
    )

    /** Instant transfers through the IPN (InstaPay) network. */
    private val ipnEn = Regex("""\b(ipn|instapay|insta\s?pay|instant\s+(?:payment|transfer)s?)\b""", RegexOption.IGNORE_CASE)
    private val ipnAr = listOf("انستاباي", "إنستاباي", "انستا باي", "إنستا باي", "لحظي")

    /** Incoming money must land somewhere of yours; this keeps "get EGP 100 cashback" style adverts out. */
    private val accountWordEn = Regex("""\b(account|acct|acc|a/c|card|wallet|ipn|instapay|transfer|transferred)\b""", RegexOption.IGNORE_CASE)
    private val accountWordAr = listOf("حساب", "بطاقة", "كارت", "محفظة", "تحويل", "حوالة", "انستاباي", "إنستاباي", "لحظي")
    private val offerEn = Regex("""%|\b(up to|win|offer|enjoy|earn|get up|promo)\b""", RegexOption.IGNORE_CASE)
    private val offerAr = listOf("عرض", "اربح", "احصل", "خصم حتى")

    /** "Your card payment was received" is a bill being paid off, not money coming in. */
    private val cardPaymentEn = Regex("""\b(credit\s+card|card)\b[^\n]{0,60}\bpayment\b|\bpayment\b[^\n]{0,60}\b(credit\s+card|card)\b""", RegexOption.IGNORE_CASE)
    private val cardPaymentAr = listOf("سداد")

    /** "at X" / "@X" / "لدى X". "at" has to be a word of its own, so "ATM withdrawal" or "attempt" never starts a merchant. */
    private val merchantRe = Regex(
        """(?<![\p{L}])(?:at(?![\p{L}])|@|لدى|عند)\s*(.+?)(?=\s+(?:on|with|using|via|ref|card|ending|has|have|was|were|is|been|reversed|بتاريخ|بطاقة|بكارت|كارت|رصيد|يوم|الساعة)(?![\p{L}])|[,;\n]|\.(?:\s|$)|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val payerRe = Regex(
        """(?<![\p{L}])(?:from|من(?:\s+طرف)?)(?:\s*:\s*|\s+)(.+?)(?=\s+(?:on|via|using|ref|to|at|with|through|for|card|account|acc|a/c|bank|""" +
            """بتاريخ|يوم|الساعة|عن|عبر|بمبلغ|رصيد|إلى|الى|في|بنك|رقم)(?![\p{L}])|[,;\n]|\.(?:\s|$)|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val notAPayer = listOf("your", "you", "account", "acc", "a/c", "the ", "حساب", "خلال", "قبل")

    /**
     * HSBC names the merchant between the date and the kind of operation, with no "at":
     * "From HSBC: 01JAN26 SAMPLE MARKET Purchase from 000-000***-000 EGP 100.00-".
     */
    private val datedMerchantRe = Regex(
        """(?<![\p{L}\d])\d{2}(?:JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)\d{2,4}\s+(.+?)\s+(?:purchase|payment|withdrawal|refund|transaction)(?![\p{L}])""",
        RegexOption.IGNORE_CASE,
    )
    private val spaces = Regex("""\s+""")

    // ---- which card or account a message is about: its last digits ------------------------------------------------

    /** "card ending 1234", "ending with **1234", "ending in: 1234". */
    private val cardEnding = Regex("""\bending\s*(?:in|with)?\s*[:#]?\s*[*xX•#.]*\s*(\d{3,4})(?!\d)""", RegexOption.IGNORE_CASE)
    /** "card 1234", "account no. 1234", "A/C #1234". */
    private val cardWord = Regex(
        """\b(?:card|account|acct|acc|a/c|wallet)\s*(?:no\.?|number|num)?\s*[:#]?\s*[*xX•#]*(\d{4})(?![\d/])""", RegexOption.IGNORE_CASE,
    )
    /** "بطاقة رقم 1234", "المنتهية ب 1234". */
    private val cardWordAr = Regex("""(?:البطاقة|بطاقة|الكارت|كارت|الحساب|حساب|المنتهية|المنتهي)(?:\s*(?:رقم|بـ|ب|في|:))*\s*[*xX•#]*\s*(\d{3,4})(?!\d)""")
    /** A bare number after "from" or "on", as in "IPN transfer sent with amount of EGP 50.00 from 0000 on 01/01". */
    private val cardBare = Regex(
        """\b(?:from|on)\s+(\d{4})(?![\d/:.,\-])(?!\s*(?:EGP|LE|L\.E|E£|جنيه))""", RegexOption.IGNORE_CASE,
    )
    /** A masked number: "**1234", "XXXX1234", "000-000***-000". */
    private val cardMasked = Regex("""(?<![\p{L}])(?:[*xX•#]{2,}|\.{3,})[\s\-]*(\d{3,4})(?!\d)""")
    /** A masked number right after this is the other party's ("sent to ****5678"), not yours. */
    private val toWord = Regex("""(?:\bto|إلى|الى)\s*$""", RegexOption.IGNORE_CASE)

    /**
     * The last digits (3 or 4) of the card or account number [body] names as yours, or "" when it names none. A masked
     * number right after "to" belongs to whoever received the money and is skipped.
     */
    fun findCardRef(body: String): String {
        val text = normalize(body)
        for (re in listOf(cardEnding, cardWord, cardWordAr, cardBare)) re.find(text)?.let { return it.groupValues[1] }
        return cardMasked.findAll(text)
            .firstOrNull { m -> !toWord.containsMatchIn(text.substring(maxOf(0, m.range.first - 12), m.range.first)) }
            ?.groupValues?.get(1) ?: ""
    }

    /** A note the sender wrote, in quotes: Telda's "Sent you EGP 100 for "Monthly sub."". Used when no payer is named. */
    private val noteRe = Regex("""\bfor\s+["“]([^"”\n]{2,60})["”]""", RegexOption.IGNORE_CASE)

    /**
     * Money moved between pots inside the money app, which is the same account: "Your transfer from Main Account to Savings
     * space was successful".
     */
    private val pot = """(?:main\s+account|[\p{L}\d][\p{L}\d ]{0,30}?\s+space)"""
    private val potMove = Regex("""\bfrom\s+$pot\s+to\s+$pot(?![\p{L}])""", RegexOption.IGNORE_CASE)

    /** "Your transfer to your QNB account": a move to one of your own accounts, which has no "sent" wording. */
    private val ownTransferEn = Regex("""\btransfer(?:red)?\b[^\n]{0,40}?\bto\s+your\s+(?!account\b|acc\b|a/c\b|wallet\b|card\b)""", RegexOption.IGNORE_CASE)

    /**
     * Who the money went to when the message names no shop: "transfer to Sample Name was sent", "You sent money to
     * @samplename", "transfer to your QNB account". Telda leaves the amount out of such notifications.
     */
    private val recipientEn = Regex(
        """\b(?:sent|transfer|transferred)\b[^\n]{0,40}?\bto\s+(?:your\s+)?(@?[\p{L}\d][\p{L}\d .'_\-]*?)""" +
            """(?=\s+(?:account|acc|a/c|was|has|have|is|on|via|using|ref|successfully|with|from|for)(?![\p{L}])|[,;!\n]|\.(?:\s|${'$'})|${'$'})""",
        RegexOption.IGNORE_CASE,
    )
    private val recipientAr = Regex(
        """(?:تحويل|إرسال|ارسال)[^\n]{0,40}?(?:إلى|الى)\s+(?!حساب)(.+?)(?=\s+(?:بنجاح|بتاريخ|عبر|يوم|الساعة)(?![\p{L}])|[,;\n]|\.(?:\s|$)|$)""",
    )
    private val notARecipient = setOf("you", "your", "account", "acc", "a/c", "wallet", "card")

    /** Why a message was or was not turned into an item, kept in the training log. */
    enum class Reason {
        SPENDING, INCOMING, REVERSAL, OTP, FAILED, INCOMING_OFF, NO_ACCOUNT, OFFER, CARD_PAYMENT, NO_AMOUNT, NOT_MONEY,
        /** A money app (Telda) said money went out but not how much: kept with amount 0 so the user can type it in. */
        NEEDS_AMOUNT,
        /** Set after parsing: a reversal for which nothing waiting or saved had the same amount. */
        REVERSAL_NO_MATCH,
    }

    data class Verdict(val parsed: ParsedSms?, val reason: Reason)

    fun parse(body: String, includeIncoming: Boolean = false, fromMoneyApp: Boolean = false): ParsedSms? =
        analyze(body, includeIncoming, fromMoneyApp).parsed

    /** [parse] with the reason for its answer. */
    fun analyze(body: String, includeIncoming: Boolean = false, fromMoneyApp: Boolean = false): Verdict {
        fun no(reason: Reason) = Verdict(null, reason)
        val text = normalize(body)
        // A failure is checked first: "Your cash withdrawal of EGP 500 has failed due to incorrect PIN" mentions a PIN but
        // is no one-time code. Both are ignored either way; the reason only matters to the training log.
        if (failedEn.containsMatchIn(text) || failedAr.any { it in text }) return no(Reason.FAILED)
        if (isOtp(text)) return no(Reason.OTP)
        if (fromMoneyApp && potMove.containsMatchIn(text)) return no(Reason.NOT_MONEY)
        if (reversalEn.containsMatchIn(text) || reversalAr.any { it in text }) {
            val amount = findAmount(text) ?: return no(Reason.NO_AMOUNT)
            return Verdict(ParsedSms(amount, findMerchant(text), reversal = true, cardRef = findCardRef(text)), Reason.REVERSAL)
        }

        val sent = !incomingTransferEn.containsMatchIn(text) && (sentEn.containsMatchIn(text) || sentAr.containsMatchIn(text))
        val spending = sent || spendEn.containsMatchIn(text) || spendAr.any { it in text }
        val clearlyOut = sent || debitEn.containsMatchIn(text) || debitAr.any { it in text }
        val ipn = ipnEn.containsMatchIn(text) || ipnAr.any { it in text }
        val payer = if (clearlyOut) "" else findPayer(text)
        // A credit notice can mention a purchase or payment limit, so a message that also talks about money coming in
        // only counts as spending if it clearly says money went out. An IPN transfer that names who it came from is incoming.
        val incoming = !clearlyOut && (incomingEn.containsMatchIn(text) || incomingAr.any { it in text } || (ipn && payer.isNotEmpty()))

        if (incoming) {
            if (!includeIncoming) return no(Reason.INCOMING_OFF)
            if (!fromMoneyApp && !(accountWordEn.containsMatchIn(text) || accountWordAr.any { it in text })) return no(Reason.NO_ACCOUNT)
            if (offerEn.containsMatchIn(text) || offerAr.any { it in text }) return no(Reason.OFFER)
            if (cardPaymentEn.containsMatchIn(text) || cardPaymentAr.any { it in text }) return no(Reason.CARD_PAYMENT)
            val amount = findAmount(text) ?: return no(Reason.NO_AMOUNT)
            return Verdict(
                ParsedSms(amount, payer.ifEmpty { findNote(text) }, incoming = true, ipn = ipn, balance = findBalance(text), cardRef = findCardRef(text)),
                Reason.INCOMING,
            )
        }
        // only a money app: a bank SMS about a move to your own account keeps being ignored as before
        val ownTransfer = fromMoneyApp && ownTransferEn.containsMatchIn(text)
        if (!spending && !ownTransfer) return no(Reason.NOT_MONEY)
        val amount = findAmount(text) ?: run {
            // Telda's transfer notifications leave the amount out. Money clearly going out is kept with amount 0 (the user
            // types it in); a bank SMS without an amount, offers and anything unclear are still dropped.
            val out = clearlyOut || ownTransfer || ipn
            if (!fromMoneyApp || !out || offerEn.containsMatchIn(text) || offerAr.any { it in text }) return no(Reason.NO_AMOUNT)
            val who = findMerchant(text).ifEmpty { findRecipient(text) }
            return Verdict(
                ParsedSms(0.0, who, ipn = ipn, sent = sent || ownTransfer, cardRef = findCardRef(text)),
                Reason.NEEDS_AMOUNT,
            )
        }
        val cash = cashEn.containsMatchIn(text) || cashAr.any { it in text }
        return Verdict(
            ParsedSms(amount, findMerchant(text), ipn = ipn, sent = sent, cash = cash, balance = findBalance(text), cardRef = findCardRef(text)),
            Reason.SPENDING,
        )
    }

    fun isOtp(body: String): Boolean {
        val text = normalize(body)
        return otpEn.containsMatchIn(text) || otpAr.any { it in text }
    }

    private fun normalize(body: String): String {
        val sb = StringBuilder(body.length)
        for (c in body) sb.append(
            when (c) {
                in '٠'..'٩' -> '0' + (c - '٠')
                in '۰'..'۹' -> '0' + (c - '۰')
                '٫' -> '.'
                '٬' -> ','
                else -> c
            }
        )
        return sb.toString()
    }

    /**
     * What the message says the account holds after it: "Available balance EGP 6,200.00", "Avl Bal: LE 5,000",
     * "Your new balance is 950 EGP", "رصيدك الحالي 1,500 جنيه", "Balance: EGP -200" (overdrawn). The currency has to be next
     * to the figure, so a date or a masked card number after "balance" is never read as one. Null when there is none.
     */
    fun findBalance(body: String): Double? {
        val text = normalize(body)
        for (w in balanceWord.findAll(text)) {
            val m = balanceTail.find(text.substring(w.range.last + 1)) ?: continue
            if (!currencyAlone.containsMatchIn(m.groupValues[1]) && m.groupValues[4].isEmpty()) continue
            val v = m.groupValues[3].replace(",", "").toDoubleOrNull()?.let { Amounts.whole(it) } ?: continue
            return if (m.groupValues[2] == "-") -v else v
        }
        return null
    }

    private fun findAmount(text: String): Double? {
        val hits = (amountAfter.findAll(text) + amountBefore.findAll(text))
            .sortedBy { it.range.first }
            .filter { !balanceHint.containsMatchIn(text.substring(maxOf(0, it.range.first - 20), it.range.first)) }
        return hits.firstNotNullOfOrNull { it.groupValues[1].replace(",", "").toDoubleOrNull()?.let { v -> Amounts.whole(v) }?.takeIf { v -> v > 0 } }
    }

    /** "at X" first, then HSBC's "<date> X Purchase". Runs of spaces ("SAMPLE          CA") become one. */
    private fun findMerchant(text: String): String =
        sequenceOf(merchantRe, datedMerchantRe)
            .mapNotNull { re -> re.find(text)?.groupValues?.get(1)?.replace(spaces, " ")?.trim()?.trimEnd('.', ' ') }
            .firstOrNull { m -> m.length in 2..40 && !m.first().isDigit() } ?: ""

    /** The person or account a transfer went to ([recipientEn], [recipientAr]); empty when none is named. */
    private fun findRecipient(text: String): String =
        sequenceOf(recipientEn, recipientAr)
            .mapNotNull { re -> re.find(text)?.groupValues?.get(1)?.replace(spaces, " ")?.trim()?.trimEnd('.', ' ') }
            .firstOrNull { r -> r.length in 2..40 && r.lowercase() !in notARecipient } ?: ""

    private fun findNote(text: String): String = noteRe.find(text)?.groupValues?.get(1)?.replace(spaces, " ")?.trim() ?: ""

    /** Who sent the money: "from SAMPLE NAME", "من سامي", "from @sample". Skips "from your account", masked numbers and phone numbers. */
    private fun findPayer(text: String): String = payerRe.findAll(text)
        .map { it.groupValues[1].replace(spaces, " ").trim().trimEnd('.', ' ', ':') }
        .firstOrNull { p ->
            p.length in 2..40 && (p.first().isLetter() || p.first() == '@') && notAPayer.none { p.lowercase().startsWith(it) }
        } ?: ""
}
