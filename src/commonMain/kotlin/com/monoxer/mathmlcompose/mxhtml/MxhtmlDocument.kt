package com.monoxer.mathmlcompose.mxhtml

import com.monoxer.mathmlcompose.math.MathElement

/** A read-only `<mxhtml>` document: [blocks] are laid out top to bottom. */
internal data class MxhtmlDocument(
    val blocks: List<MxhtmlBlock>,
)

internal sealed interface MxhtmlBlock {
    /** A `<p>`. */
    data class Paragraph(
        val inlines: List<MxhtmlInline>,
    ) : MxhtmlBlock

    /** Inline content outside a `<p>`, between other blocks. */
    data class InlineRun(
        val inlines: List<MxhtmlInline>,
    ) : MxhtmlBlock

    data class Blockquote(
        val blocks: List<MxhtmlBlock>,
    ) : MxhtmlBlock

    data object HorizontalRule : MxhtmlBlock
}

internal data class MxhtmlTextStyle(
    val bold: Boolean = false,
    val underline: Boolean = false,
)

internal sealed interface MxhtmlInline {
    data class Text(
        val text: String,
        val style: MxhtmlTextStyle,
    ) : MxhtmlInline

    data object LineBreak : MxhtmlInline

    /** [base] with [annotation] drawn small above it, from `<ruby>` and `<rt>`. */
    data class Ruby(
        val base: String,
        val annotation: String,
        val style: MxhtmlTextStyle,
        val annotationStyle: MxhtmlTextStyle,
    ) : MxhtmlInline

    data class Math(
        val element: MathElement,
    ) : MxhtmlInline
}
