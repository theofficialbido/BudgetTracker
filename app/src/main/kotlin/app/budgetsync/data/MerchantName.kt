package app.budgetsync.data

/**
 * Turns a raw merchant text from a bank message ("GEIDEA*SAMPLE BISTRO") into something readable ("Sample Bistro").
 * Display only: stored descriptions are never rewritten, so the training log and matching keep the original text.
 *
 * - A payment-processor prefix up to and including a '*' is dropped when it is a known processor (Geidea, Kashier,
 *   Paymob, Fawry, …). Repeated prefixes go too.
 *   If nothing would be left, the text is kept.
 * - Runs of whitespace become one space; stray '*' at either end are trimmed.
 * - Words written entirely in capitals are put in Title Case ("SAMPLE" -> "Sample", "AL-SAMPLE" -> "Al-Sample"),
 *   except common acronyms (ATM, IPN, KFC, QNB, …) and words with digits. Mixed-case words and Arabic are left alone.
 */
object MerchantName {
    private val PROCESSORS = setOf(
        "GEIDEA", "GEIDEAE", "KASHIER", "PAYMOB", "FAWRY", "FAWRYPAY", "PAYSKY", "ACCEPT", "OPAY", "VALU", "MPGS",
        "PAYPAL", "PP", "SQ", "SP", "TST", "STRIPE", "CHECKOUT", "ADYEN", "PAYTABS", "AMAZON PAY", "GOOGLE", "APPLE",
    )

    private val ACRONYMS = setOf(
        "ATM", "IPN", "KFC", "QNB", "HSBC", "CIB", "NBE", "EGP", "USD", "EUR", "GBP", "POS", "ID", "UK", "USA", "UAE",
        "KSA", "LLC", "SAE", "DHL", "BM", "NBK", "ADIB", "AAIB", "TV", "PC", "B.TECH", "BTECH", "H&M", "IKEA",
        "WE", "VIP", "BMW", "CBE", "EG",
    )

    private val WHITESPACE = Regex("[\\s\\u00A0]+")

    fun clean(raw: String): String {
        var text = raw.replace(WHITESPACE, " ").trim().trim('*').trim()
        while (true) {
            val star = text.indexOf('*')
            if (star <= 0) break
            val prefix = text.substring(0, star).trim()
            val rest = text.substring(star + 1).trim().trimStart('*').trim()
            if (rest.isEmpty() || !isProcessor(prefix)) break
            text = rest
        }
        if (text.isEmpty()) return ""
        // Any '*' left joins a merchant to its detail ("UBER*TRIP"): both halves are the name, so it becomes a space.
        text = text.replace(Regex("\\s*\\*+\\s*"), " ").trim()
        return text.split(' ').joinToString(" ") { titleCaseIfShouting(it) }
    }

    /**
     * Only known payment processors are dropped. An unknown ALL-CAPS prefix is usually the merchant itself
     * ("UBER*TRIP", "NETFLIX*COM"), so it is kept.
     */
    private fun isProcessor(prefix: String): Boolean = prefix.trimEnd('-', '_', '.', ' ').uppercase() in PROCESSORS

    /**
     * The name used to recognise the same place in different messages, for category suggestions: [clean], lower case, and
     * a leading processor written as a word of its own dropped too ("Kashier Sample Caf", as a wallet shows "KASHIER*SAMPLE CAF").
     * Never shown.
     */
    fun key(raw: String): String {
        val words = clean(raw).lowercase().split(' ').filter { it.isNotBlank() }
        val rest = if (words.size > 1 && isProcessor(words[0])) words.drop(1) else words
        return rest.joinToString(" ")
    }

    private fun titleCaseIfShouting(word: String): String {
        val letters = word.filter { it.isLetter() }
        if (letters.isEmpty()) return word
        if (letters.any { it.isLowerCase() } || letters.none { it.isUpperCase() }) return word   // mixed case or no case (Arabic)
        if (word.any { it.isDigit() }) return word
        if (word.trim('.', ',', ':', ';', '(', ')').uppercase() in ACRONYMS) return word
        // Capitalise the first letter of each part, so "AL-SAMPLE" reads "Al-Sample" and "O'NEILL" reads "O'neill".
        val out = StringBuilder(word.length)
        var startOfPart = true
        for (c in word) {
            if (c.isLetter()) {
                out.append(if (startOfPart) c.uppercaseChar() else c.lowercaseChar())
                startOfPart = false
            } else {
                out.append(c)
                if (c == '-' || c == '/' || c == '&' || c == '.' || c == '(' || c == '*') startOfPart = true
            }
        }
        return out.toString()
    }
}
