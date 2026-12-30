package com.manglish.app.engine.normalizer

object ChatTextCleaner {
    private val WA_HEADER_REGEX = Regex(
        """^(\[\d{1,2}:\d{2}(?:\s*[apAP][mM])?,\s*\d{1,2}/\d{1,2}/\d{2,4}\]|\d{1,2}/\d{1,2}/\d{2,4},\s*\d{1,2}:\d{2}(?:\s*[apAP][mM])?\s*-\s*)\s*[^:]+:\s*"""
    )

    fun cleanWhatsAppCopiedText(input: String): String {
        return input.lines()
            .map { it.replace(WA_HEADER_REGEX, "").trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }
}
