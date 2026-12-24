package com.monoxer.mathmlcompose.mxhtml

import com.monoxer.mathmlcompose.mathml.MathMLParser

/**
 * [parse] returns null unless the text is wrapped in `<mxhtml>…</mxhtml>`
 * and every tag name is exactly one of [ALLOWED_TAGS].
 */
internal object MxhtmlParser {
    private const val OPEN_TAG = "<mxhtml>"
    private const val CLOSE_TAG = "</mxhtml>"
    private const val COMMENT_START = "<!--"
    private const val COMMENT_END = "-->"
    private const val MATH_OPEN_TAG = "<math"
    private const val MATH_CLOSE_TAG = "</math>"

    fun parse(text: String): MxhtmlDocument? {
        val trimmed = text.trim()
        if (!trimmed.startsWith(OPEN_TAG) || !trimmed.endsWith(CLOSE_TAG) || !hasOnlyAllowedTags(trimmed)) return null
        val builder = MxhtmlDocumentBuilder()
        builder.readBody(trimmed.substring(OPEN_TAG.length, trimmed.length - CLOSE_TAG.length))
        return builder.build()
    }

    private fun hasOnlyAllowedTags(text: String): Boolean {
        var i = text.indexOf('<')
        while (i != -1) {
            val next = text.allowedTagEnd(i) ?: return false
            i = text.indexOf('<', next)
        }
        return true
    }

    /** The index after the comment or allowed tag name at [start], or null if the tag is not allowed. */
    private fun String.allowedTagEnd(start: Int): Int? {
        if (startsWith(COMMENT_START, start)) return commentEnd(start)
        val nameStart = if (getOrNull(start + 1) == '/') start + 2 else start + 1
        val nameEnd = tagNameEnd(nameStart)
        return nameEnd.takeIf { substring(nameStart, nameEnd) in ALLOWED_TAGS }
    }

    private fun MxhtmlDocumentBuilder.readBody(body: String) {
        var i = 0
        while (i < body.length) {
            val tagStart = body.indexOf('<', i).let { if (it == -1) body.length else it }
            if (tagStart > i) text(decodeEntities(body.substring(i, tagStart)))
            i =
                when {
                    tagStart == body.length -> tagStart
                    body.startsWith(COMMENT_START, tagStart) -> body.commentEnd(tagStart)
                    body.isMathStart(tagStart) -> readMath(body, tagStart)
                    else -> readTag(body, tagStart)
                }
        }
    }

    private fun String.commentEnd(start: Int): Int {
        val end = indexOf(COMMENT_END, start)
        return if (end == -1) length else end + COMMENT_END.length
    }

    /** Hands the whole `<math>` element at [start] to [MathMLParser]. */
    private fun MxhtmlDocumentBuilder.readMath(
        body: String,
        start: Int,
    ): Int {
        val openEnd = body.indexOf('>', start)
        return when {
            openEnd == -1 -> {
                body.length
            }

            body[openEnd - 1] == '/' -> {
                openEnd + 1
            }

            else -> {
                val close = body.indexOf(MATH_CLOSE_TAG, openEnd)
                val end = if (close == -1) body.length else close + MATH_CLOSE_TAG.length
                math(MathMLParser.parse(body.substring(start, end)))
                end
            }
        }
    }

    private fun MxhtmlDocumentBuilder.readTag(
        body: String,
        start: Int,
    ): Int {
        val end = body.tagEnd(start)
        if (end == -1) return body.length
        val content = body.substring(start + 1, end)
        val closing = content.startsWith('/')
        val nameStart = if (closing) 1 else 0
        val name = content.substring(nameStart, content.tagNameEnd(nameStart))
        when {
            closing -> {
                close(name)
            }

            content.endsWith('/') -> {
                open(name)
                close(name)
            }

            else -> {
                open(name)
            }
        }
        return end + 1
    }

    /** The index of the `>` that ends the tag at [start], skipping quoted attribute values, or -1. */
    private fun String.tagEnd(start: Int): Int {
        var quote: Char? = null
        var afterEquals = false
        for (i in start until length) {
            val c = this[i]
            when {
                quote != null -> if (c == quote) quote = null
                afterEquals && (c == '"' || c == '\'') -> quote = c
                c == '>' -> return i
            }
            if (!c.isWhitespace()) afterEquals = c == '='
        }
        return -1
    }

    private fun String.isMathStart(at: Int): Boolean =
        startsWith(MATH_OPEN_TAG, at) &&
            getOrNull(at + MATH_OPEN_TAG.length)?.endsTagName() == true

    private fun String.tagNameEnd(from: Int): Int {
        var i = from
        while (i < length && !this[i].endsTagName()) i++
        return i
    }

    private fun Char.endsTagName() = isWhitespace() || this == '>' || this == '/'

    private val ENTITY = Regex("""&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z]+);""")

    private val CHAR_BY_ENTITY_NAME =
        mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0")

    private const val HEX_RADIX = 16

    private fun decodeEntities(text: String): String =
        ENTITY.replace(text) { match ->
            val entity = match.groupValues[1]
            val decoded =
                when {
                    entity.startsWith("#x") || entity.startsWith("#X") -> {
                        codePointToString(entity.drop(2).toIntOrNull(HEX_RADIX))
                    }

                    entity.startsWith("#") -> {
                        codePointToString(entity.drop(1).toIntOrNull())
                    }

                    else -> {
                        CHAR_BY_ENTITY_NAME[entity]
                    }
                }
            decoded ?: match.value
        }

    private const val MAX_CODE_POINT = 0x10FFFF
    private const val MIN_SUPPLEMENTARY_CODE_POINT = 0x10000
    private const val SURROGATE_BITS = 10
    private const val LOW_SURROGATE_MASK = 0x3FF
    private val SURROGATES = Char.MIN_SURROGATE.code..Char.MAX_SURROGATE.code

    private fun codePointToString(codePoint: Int?): String? =
        when {
            codePoint == null || codePoint !in 1..MAX_CODE_POINT || codePoint in SURROGATES -> {
                null
            }

            codePoint < MIN_SUPPLEMENTARY_CODE_POINT -> {
                codePoint.toChar().toString()
            }

            else -> {
                val offset = codePoint - MIN_SUPPLEMENTARY_CODE_POINT
                charArrayOf(
                    (Char.MIN_HIGH_SURROGATE.code + (offset shr SURROGATE_BITS)).toChar(),
                    (Char.MIN_LOW_SURROGATE.code + (offset and LOW_SURROGATE_MASK)).toChar(),
                ).concatToString()
            }
        }

    private val HTML_TAGS = setOf("mxhtml", "ruby", "rb", "rt", "u", "b", "p", "br", "blockquote", "hr", "span")

    private val MATHML_TAGS =
        setOf(
            "math",
            "maction",
            "maligngroup",
            "malignmark",
            "menclose",
            "merror",
            "mfenced",
            "mfrac",
            "mglyph",
            "mi",
            "mlabeledtr",
            "mlongdiv",
            "mmultiscripts",
            "mn",
            "mo",
            "mover",
            "mpadded",
            "mphantom",
            "mprescripts",
            "mroot",
            "mrow",
            "ms",
            "mscarries",
            "mscarry",
            "msgroup",
            "msline",
            "mspace",
            "msqrt",
            "msrow",
            "mstack",
            "mstyle",
            "msub",
            "msup",
            "msubsup",
            "mtable",
            "mtd",
            "mtext",
            "mtr",
            "munder",
            "munderover",
            "none",
        )

    private val ALLOWED_TAGS = HTML_TAGS + MATHML_TAGS
}
