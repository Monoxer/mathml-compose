package com.monoxer.mathmlcompose.mxhtml

import com.monoxer.mathmlcompose.math.MathElement

internal class MxhtmlDocumentBuilder {
    // The document, then each open blockquote.
    private val containers = ArrayDeque<MutableList<MxhtmlBlock>>().apply { addLast(mutableListOf()) }
    private var inlines = mutableListOf<MxhtmlInline>()
    private var boldDepth = 0
    private var underlineDepth = 0
    private var ruby: RubyBuilder? = null
    private var inPElement = false

    private val style get() = MxhtmlTextStyle(bold = boldDepth > 0, underline = underlineDepth > 0)

    fun text(text: String) {
        val currentRuby = ruby
        if (currentRuby == null) {
            inlines += MxhtmlInline.Text(text, style)
        } else {
            currentRuby.text(text, style, underlineDepth)
        }
    }

    fun math(element: MathElement) {
        endRuby()
        inlines += MxhtmlInline.Math(element)
    }

    @Suppress("CyclomaticComplexMethod")
    fun open(name: String) {
        when (name) {
            "b" -> {
                boldDepth++
            }

            "u" -> {
                underlineDepth++
            }

            "br" -> {
                if (ruby == null) inlines += MxhtmlInline.LineBreak
            }

            "p" -> {
                endParagraph()
                inPElement = true
            }

            "hr" -> {
                endParagraph()
                containers.last() += MxhtmlBlock.HorizontalRule
            }

            "blockquote" -> {
                endParagraph()
                containers.addLast(mutableListOf())
            }

            "ruby" -> {
                endRuby()
                ruby = RubyBuilder()
            }

            "rt" -> {
                ruby?.startAnnotation(underlineDepth)
            }

            "rb" -> {
                ruby?.startBase()
            }

            // mxhtml, span and MathML tags outside `<math>` only wrap their content.
            else -> {}
        }
    }

    fun close(name: String) {
        when (name) {
            "b" -> boldDepth = (boldDepth - 1).coerceAtLeast(0)
            "u" -> underlineDepth = (underlineDepth - 1).coerceAtLeast(0)
            "p" -> endParagraph()
            "blockquote" -> closeBlockquote()
            "rt" -> ruby?.endAnnotation()
            "rb" -> ruby?.endBase()
            "ruby" -> endRuby()
            else -> Unit
        }
    }

    fun build(): MxhtmlDocument {
        endParagraph()
        while (containers.size > 1) closeBlockquote()
        return MxhtmlDocument(containers.single())
    }

    private fun closeBlockquote() {
        if (containers.size == 1) return
        endParagraph()
        val blocks = containers.removeLast()
        if (blocks.isNotEmpty()) containers.last() += MxhtmlBlock.Blockquote(blocks)
    }

    private fun endRuby() {
        val currentRuby = ruby ?: return
        ruby = null
        inlines += currentRuby.end()
    }

    private fun endParagraph() {
        endRuby()
        val hadLineBreak = inlines.any { it == MxhtmlInline.LineBreak }
        val paragraph = collapseWhitespace(inlines)
        inlines = mutableListOf()
        // A paragraph of only `<br>` still takes up its lines.
        if (paragraph.isNotEmpty() || hadLineBreak) {
            containers.last() += if (inPElement) MxhtmlBlock.Paragraph(paragraph) else MxhtmlBlock.InlineRun(paragraph)
        }
        inPElement = false
    }

    /**
     * Pairs the n-th base of a segment (each `rb`, or the text before an `rt`) with its n-th `rt`, as HTML does.
     * A base without an `rt` becomes plain text.
     */
    private class RubyBuilder {
        private val result = mutableListOf<MxhtmlInline>()
        private val bases = mutableListOf<Run>()
        private val annotations = mutableListOf<Run>()
        private var base: Run? = null
        private var rt: OpenRt? = null

        fun text(
            text: String,
            style: MxhtmlTextStyle,
            underlineDepth: Int,
        ) {
            rt?.let {
                // As in browsers, an `rt` is underlined only by a `<u>` opened inside it.
                it.append(text, style.copy(underline = underlineDepth > it.underlineDepthOutside))
                return
            }
            // Whitespace between `rt`s does not start a new base.
            if (base == null && annotations.isNotEmpty() && text.isBlank()) return
            if (base == null) startBase()
            base?.append(text, style)
        }

        /** Starts an `rb`; any `rt` already read ends the current segment. */
        fun startBase() {
            endAnnotation()
            endBase()
            if (annotations.isNotEmpty()) endSegment()
            base = Run()
        }

        fun endBase() {
            base?.takeIf { it.text.isNotBlank() }?.let { bases += it }
            base = null
        }

        fun startAnnotation(underlineDepth: Int) {
            endAnnotation()
            endBase()
            rt = OpenRt(underlineDepth)
        }

        fun endAnnotation() {
            rt?.let { annotations += it }
            rt = null
        }

        fun end(): List<MxhtmlInline> {
            endAnnotation()
            endBase()
            endSegment()
            return result
        }

        private fun endSegment() {
            bases.forEachIndexed { index, base ->
                val annotation = annotations.getOrNull(index)
                result +=
                    if (annotation == null) {
                        MxhtmlInline.Text(base.text.toString(), base.style)
                    } else {
                        MxhtmlInline.Ruby(base.collapsed(), annotation.collapsed(), base.style, annotation.style)
                    }
            }
            bases.clear()
            annotations.clear()
        }

        /** Text in the style its first non-blank part has. */
        private open class Run {
            val text = StringBuilder()
            var style = MxhtmlTextStyle()
                private set

            fun append(
                text: String,
                style: MxhtmlTextStyle,
            ) {
                if (this.text.isBlank()) this.style = style
                this.text.append(text)
            }

            fun collapsed() = HTML_WHITESPACE.replace(text, " ").trim(' ')
        }

        private class OpenRt(
            val underlineDepthOutside: Int,
        ) : Run()
    }
}

/** Unlike `\s`, it excludes the no-break space on every platform. */
private val HTML_WHITESPACE = Regex("[ \\t\\n\\r\\u000C]+")

/** Drops a trailing `<br>` and joins adjacent text of the same style. */
private fun collapseWhitespace(inlines: List<MxhtmlInline>): List<MxhtmlInline> {
    val result = mutableListOf<MxhtmlInline>()
    var dropLeadingSpace = true
    for (inline in inlines) {
        when (inline) {
            is MxhtmlInline.Text -> {
                val collapsed = HTML_WHITESPACE.replace(inline.text, " ")
                val text = if (dropLeadingSpace) collapsed.trimStart(' ') else collapsed
                if (text.isNotEmpty()) {
                    result.appendText(inline.copy(text = text))
                    dropLeadingSpace = text.endsWith(' ')
                }
            }

            MxhtmlInline.LineBreak -> {
                result.trimTrailingSpace()
                result += inline
                dropLeadingSpace = true
            }

            is MxhtmlInline.Ruby, is MxhtmlInline.Math -> {
                result += inline
                dropLeadingSpace = false
            }
        }
    }
    result.trimTrailingSpace()
    if (result.lastOrNull() == MxhtmlInline.LineBreak) result.removeAt(result.lastIndex)
    return result
}

private fun MutableList<MxhtmlInline>.appendText(text: MxhtmlInline.Text) {
    when (val last = lastOrNull()) {
        is MxhtmlInline.Text -> {
            if (last.style == text.style) this[lastIndex] = last.copy(text = last.text + text.text) else this += text
        }

        MxhtmlInline.LineBreak, is MxhtmlInline.Ruby, is MxhtmlInline.Math, null -> {
            this += text
        }
    }
}

private fun MutableList<MxhtmlInline>.trimTrailingSpace() {
    when (val last = lastOrNull()) {
        is MxhtmlInline.Text -> {
            val trimmed = last.text.trimEnd(' ')
            if (trimmed.isEmpty()) removeAt(lastIndex) else this[lastIndex] = last.copy(text = trimmed)
        }

        MxhtmlInline.LineBreak, is MxhtmlInline.Ruby, is MxhtmlInline.Math, null -> {}
    }
}
