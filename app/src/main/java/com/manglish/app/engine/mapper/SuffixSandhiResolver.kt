package com.manglish.app.engine.mapper

object SuffixSandhiResolver {

    data class SuffixRule(
        val suffix: String,
        val malayalamSuffix: String,
        val sandhiType: SandhiType
    )

    enum class SandhiType {
        DIRECT_ATTACH,       // Appends direct matra/suffix
        ELIDE_VOWEL_ATTACH,  // Drops ending vowel of root (e.g. vannu -> vann + illa -> വന്നില്ല)
        GLIDE_Y_ATTACH,      // Inserts 'y' glide (e.g. ariya + illa -> അറിയ + യില്ല -> അറിയില്ല / അറിയുകയില്ല)
        CASE_LOCATIVE,       // -il (വീട്ടിൽ)
        CASE_DATIVE,         // -nu / -inu (അവന് / അതിന്)
        CASE_POSSESSIVE      // -nte (എന്റെ, അവന്റെ)
    }

    // Ordered by suffix length descending to match longest suffix first
    private val SUFFIX_RULES = listOf(
        SuffixRule("ittilla", "ിട്ടില്ല", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("athukondu", "അതുകൊണ്ട്", SandhiType.DIRECT_ATTACH),
        SuffixRule("athukond", "അതുകൊണ്ട്", SandhiType.DIRECT_ATTACH),
        SuffixRule("engilum", "എങ്കിലും", SandhiType.DIRECT_ATTACH),
        SuffixRule("enkilum", "എങ്കിലും", SandhiType.DIRECT_ATTACH),
        SuffixRule("engil", "എങ്കിൽ", SandhiType.DIRECT_ATTACH),
        SuffixRule("enkil", "എങ്കിൽ", SandhiType.DIRECT_ATTACH),
        SuffixRule("allallo", "അല്ലല്ലോ", SandhiType.DIRECT_ATTACH),
        SuffixRule("illaatha", "ഇല്ലാത്ത", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("illathe", "ഇല്ലാതെ", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("illallo", "ഇല്ലല്ലോ", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("aano", "ആണോ", SandhiType.DIRECT_ATTACH),
        SuffixRule("aane", "ആണ്", SandhiType.DIRECT_ATTACH),
        SuffixRule("aanu", "ആണ്", SandhiType.DIRECT_ATTACH),
        SuffixRule("undo", "ഉണ്ടോ", SandhiType.DIRECT_ATTACH),
        SuffixRule("undu", "ഉണ്ട്", SandhiType.DIRECT_ATTACH),
        SuffixRule("und", "ഉണ്ട്", SandhiType.DIRECT_ATTACH),
        SuffixRule("alle", "അല്ലേ", SandhiType.DIRECT_ATTACH),
        SuffixRule("alla", "അല്ല", SandhiType.DIRECT_ATTACH),
        SuffixRule("illa", "ില്ല", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("ode", "ഓടെ", SandhiType.DIRECT_ATTACH),
        SuffixRule("aayi", "ആയി", SandhiType.DIRECT_ATTACH),
        SuffixRule("nte", "ന്റെ", SandhiType.CASE_POSSESSIVE),
        SuffixRule("ude", "ുടെ", SandhiType.DIRECT_ATTACH),
        SuffixRule("inu", "ിന്", SandhiType.CASE_DATIVE),
        SuffixRule("il", "ിൽ", SandhiType.CASE_LOCATIVE),
        SuffixRule("al", "ാൽ", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("um", "ും", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("oo", "ൂ", SandhiType.ELIDE_VOWEL_ATTACH),
        SuffixRule("o", "ോ", SandhiType.ELIDE_VOWEL_ATTACH)
    )

    /**
     * Resolves compound words like "vannilla", "cheythittilla", "veettil", "sughamano"
     */
    fun resolveCompound(
        word: String,
        rootLookup: (String) -> String?
    ): String? {
        val lower = word.lowercase()
        if (lower.length <= 3) return null

        for (rule in SUFFIX_RULES) {
            if (lower.endsWith(rule.suffix) && lower.length > rule.suffix.length + 1) {
                val stem = lower.substring(0, lower.length - rule.suffix.length)

                // Try looking up the stem as a direct root
                val directRoot = rootLookup(stem)
                if (directRoot != null) {
                    return mergeRootWithSuffix(directRoot, stem, rule)
                }

                // If stem ends in 'u' or 'i' (e.g., vannu -> vann), try restoring trailing vowel
                if (rule.sandhiType == SandhiType.ELIDE_VOWEL_ATTACH) {
                    val rootWithU = rootLookup(stem + "u")
                    if (rootWithU != null) {
                        return mergeRootWithSuffix(rootWithU, stem + "u", rule)
                    }
                    val rootWithI = rootLookup(stem + "i")
                    if (rootWithI != null) {
                        return mergeRootWithSuffix(rootWithI, stem + "i", rule)
                    }
                    val rootWithA = rootLookup(stem + "a")
                    if (rootWithA != null) {
                        return mergeRootWithSuffix(rootWithA, stem + "a", rule)
                    }
                }
            }
        }
        return null
    }

    private fun mergeRootWithSuffix(
        rootMalayalam: String,
        stemEnglish: String,
        rule: SuffixRule
    ): String {
        return when (rule.sandhiType) {
            SandhiType.DIRECT_ATTACH -> {
                "$rootMalayalam ${rule.malayalamSuffix}"
            }
            SandhiType.ELIDE_VOWEL_ATTACH -> {
                // If root ends in virama / u-sign (് / ു / ി), trim and attach suffix
                val trimmed = rootMalayalam.trimEnd('്', 'ു', 'ി', 'ാ', 'െ', 'േ')
                "$trimmed${rule.malayalamSuffix}"
            }
            SandhiType.CASE_POSSESSIVE -> {
                val trimmed = rootMalayalam.trimEnd('്')
                "$trimmed${rule.malayalamSuffix}"
            }
            SandhiType.CASE_LOCATIVE -> {
                val trimmed = rootMalayalam.trimEnd('്')
                "$trimmed${rule.malayalamSuffix}"
            }
            SandhiType.CASE_DATIVE -> {
                val trimmed = rootMalayalam.trimEnd('്')
                "$trimmed${rule.malayalamSuffix}"
            }
            SandhiType.GLIDE_Y_ATTACH -> {
                "$rootMalayalam${rule.malayalamSuffix}"
            }
        }
    }
}
