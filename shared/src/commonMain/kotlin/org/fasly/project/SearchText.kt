package org.fasly.project

/**
 * Arabic-aware "similar" search normalisation: folds letter variants
 * (أ إ آ -> ا, ى ئ -> ي, ة -> ه, ؤ -> و, ڤ -> ف, چ -> ج ...), drops tashkeel
 * and tatweel, and turns Arabic-Indic digits into Latin ones. Mirrors
 * `normalizeSearch` in the React app.
 */
fun normalizeArabicSearch(value: String): String {
    val out = StringBuilder()
    for (ch in value) {
        val code = ch.code
        if (code == 0x0640 || code in 0x064B..0x065F || code == 0x0670 || code in 0x06D6..0x06ED) continue
        val mapped = when (code) {
            0x0622, 0x0623, 0x0625, 0x0627, 0x0671, 0x0672, 0x0673, 0x0675 -> '\u0627'
            0x0649, 0x064A, 0x0626, 0x06CC, 0x06D0, 0x06D1 -> '\u064A'
            0x0629 -> '\u0647'
            0x0624 -> '\u0648'
            0x06A9, 0x06AA, 0x06AB -> '\u0643'
            0x06A4, 0x06A5 -> '\u0641'
            0x0686, 0x0687 -> '\u062C'
            0x06BE, 0x06C0, 0x06C1, 0x06C2, 0x06D5 -> '\u0647'
            in 0x0660..0x0669 -> '0' + (code - 0x0660)
            in 0x06F0..0x06F9 -> '0' + (code - 0x06F0)
            else -> ch
        }
        out.append(mapped.lowercaseChar())
    }
    return out.toString().replace(Regex("\\s+"), " ").trim()
}

/** True when [query] matches [haystack] by similarity (Arabic folded), or is blank. */
fun matchesArabicSearch(haystack: String, query: String): Boolean {
    val q = normalizeArabicSearch(query)
    if (q.isBlank()) return true
    return normalizeArabicSearch(haystack).contains(q)
}
