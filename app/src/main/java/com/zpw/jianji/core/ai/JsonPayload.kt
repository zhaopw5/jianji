package com.zpw.jianji.core.ai

/**
 * Many OpenAI-compatible models ignore the "bare JSON" instruction and wrap the object
 * in a Markdown fence or add a short explanation. Accept those transport wrappers while
 * keeping the actual payload parser strict.
 */
internal fun extractJsonObject(raw: String): String {
    var text = raw.trim()
    if (text.startsWith("```")) {
        val firstLineEnd = text.indexOf('\n')
        val closingFence = text.lastIndexOf("```")
        if (firstLineEnd >= 0 && closingFence > firstLineEnd) {
            text = text.substring(firstLineEnd + 1, closingFence).trim()
        }
    }
    val firstBrace = text.indexOf('{')
    val lastBrace = text.lastIndexOf('}')
    return if (firstBrace >= 0 && lastBrace > firstBrace) {
        text.substring(firstBrace, lastBrace + 1)
    } else {
        text
    }
}
