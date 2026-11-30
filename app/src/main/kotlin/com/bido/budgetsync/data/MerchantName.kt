package com.bido.budgetsync.data

/** Turns the raw merchant text of a bank SMS ("GEIDEA*TALABAT  EGYPT") into something readable ("Talabat Egypt"). */
object MerchantName {
    private val prefix = Regex("""^[A-Z0-9 ._-]{1,10}$""")
    private val smallWords = setOf("THE", "AND", "FOR", "OF", "BY", "TO", "IN", "ON", "AT", "DE", "LA", "EL", "AL")

    fun clean(raw: String): String {
        var s = raw.trim()
        val star = s.indexOf('*')
        if (star >= 0) {
            val head = s.substring(0, star).trim()
            val rest = s.substring(star + 1).trim()
            // payment processors (GEIDEA*, KASHIER*, ...) and any short all-caps tag in front of the real name
            if (rest.isNotEmpty() && (head.isEmpty() || prefix.matches(head))) s = rest
        }
        return s.replace('*', ' ').split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ") { word(it) }
    }

    private fun word(w: String): String {
        val letters = w.filter { it.isLetter() }
        val allCaps = letters.isNotEmpty() && letters.none { it.isLowerCase() }
        if (!allCaps) return w
        if (letters.length <= 3 && w.uppercase() !in smallWords) return w
        return titleCase(w)
    }

    /** "MCDONALD'S" -> "Mcdonald's", "AL-FATH" -> "Al-Fath". */
    private fun titleCase(w: String): String {
        val sb = StringBuilder(w.length)
        var start = true
        for (c in w) {
            sb.append(if (start && c.isLetter()) c.uppercaseChar() else c.lowercaseChar())
            start = c == '-' || c == '/' || c == '&' || c == '.' || c == '('
        }
        return sb.toString()
    }
}
