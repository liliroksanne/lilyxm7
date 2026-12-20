package com.lilyxm7.vitara

data class ParsedGeminiReply(
    val cleanReply: String,
    val tags: List<String>
)

/**
 * Extrae etiquetas [CMD:...] y [MISCHIEF:...] de la respuesta de Gemini (o regla aprendida)
 * devolviendo el texto limpio para mostrar en popup y leer en voz alta.
 */
object GeminiResponseParser {
    private val cmdRegex = Regex("\\[CMD:([^\\]]+)]", RegexOption.IGNORE_CASE)
    private val mischiefRegex = Regex("\\[MISCHIEF:([A-Za-z0-9_:]+)]", RegexOption.IGNORE_CASE)

    fun parse(raw: String): ParsedGeminiReply {
        val cmdTags = cmdRegex.findAll(raw).map { it.groupValues[1].trim() }.toList()
        val legacyMischief = mischiefRegex.findAll(raw).map { "MISCHIEF:${it.groupValues[1].trim()}" }.toList()
        val allTags = cmdTags + legacyMischief
        val clean = raw
            .replace(Regex("\\s*\\[CMD:[^\\]]+]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\[MISCHIEF:[^\\]]+]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return ParsedGeminiReply(cleanReply = clean, tags = allTags)
    }
}
