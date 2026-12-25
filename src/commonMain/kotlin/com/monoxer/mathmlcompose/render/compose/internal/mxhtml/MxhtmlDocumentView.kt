package com.monoxer.mathmlcompose.render.compose.internal.mxhtml

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.monoxer.mathmlcompose.mxhtml.MxhtmlBlock
import com.monoxer.mathmlcompose.mxhtml.MxhtmlDocument
import com.monoxer.mathmlcompose.mxhtml.MxhtmlInline
import com.monoxer.mathmlcompose.mxhtml.MxhtmlTextStyle
import com.monoxer.mathmlcompose.render.compose.MxhtmlColors
import com.monoxer.mathmlcompose.render.compose.internal.mathlayout.MathCanvasConfig
import kotlin.math.roundToInt

/** Draws a read-only [MxhtmlDocument], with math and ruby on the text baseline. */
@Composable
internal fun MxhtmlDocumentView(
    document: MxhtmlDocument,
    colors: MxhtmlColors,
    fontSize: TextUnit,
    color: Color,
    fontWeight: FontWeight?,
    mathFontFamily: FontFamily,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val mergedStyle =
        LocalTextStyle.current.merge(
            TextStyle(
                color = color,
                fontSize = fontSize,
                fontWeight = fontWeight,
                lineHeight = LINE_HEIGHT_EM.em,
                // As CSS, which keeps the half-leading above the first line and below the last.
                lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            ),
        )
    val style = mergedStyle.copy(color = mergedStyle.color.takeOrElse { LocalContentColor.current })
    val context =
        remember(style, density, textMeasurer, colors, mathFontFamily) {
            MxhtmlRenderContext(
                style = style,
                density = density,
                textMeasurer = textMeasurer,
                mathConfig =
                    MathCanvasConfig(
                        scale = density.density,
                        baseHeight = with(density) { style.fontSize.toPx() },
                        textColor = style.color,
                        colors = colors,
                        fontFamily = mathFontFamily,
                    ),
            )
        }
    MxhtmlBlocks(document.blocks, context, modifier)
}

private class MxhtmlRenderContext(
    val style: TextStyle,
    val density: Density,
    val textMeasurer: TextMeasurer,
    val mathConfig: MathCanvasConfig,
) {
    val em = with(density) { style.fontSize.toDp() }

    val textDescent =
        textMeasurer.measure("x", style.copy(lineHeight = TextUnit.Unspecified), maxLines = 1).let {
            it.size.height - it.firstBaseline
        }
}

@Composable
private fun MxhtmlBlocks(
    blocks: List<MxhtmlBlock>,
    context: MxhtmlRenderContext,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        blocks.forEachIndexed { index, block ->
            if (index > 0) Spacer(Modifier.height(context.em * maxOf(blocks[index - 1].marginEm, block.marginEm)))
            when (block) {
                is MxhtmlBlock.Paragraph -> {
                    MxhtmlParagraph(block.inlines, context)
                }

                is MxhtmlBlock.InlineRun -> {
                    MxhtmlParagraph(block.inlines, context)
                }

                is MxhtmlBlock.Blockquote -> {
                    MxhtmlBlocks(block.blocks, context, Modifier.padding(horizontal = BLOCKQUOTE_INDENT))
                }

                MxhtmlBlock.HorizontalRule -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(RULE_THICKNESS)
                            .background(context.style.color.copy(alpha = RULE_ALPHA)),
                    )
                }
            }
        }
    }
}

@Composable
private fun MxhtmlParagraph(
    inlines: List<MxhtmlInline>,
    context: MxhtmlRenderContext,
) {
    val content = remember(inlines, context) { inlines.toParagraphContent(context) }
    var paragraphLayout by remember { mutableStateOf<ParagraphLayout?>(null) }
    Layout(
        modifier =
            Modifier
                .semantics { text = content.text }
                .clipToBounds()
                .drawBehind { paragraphLayout?.let { draw(it) } },
    ) { _, constraints ->
        val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
        val measured = content.layout(context, maxWidth, constraints)
        paragraphLayout = measured
        val height = measured.text.size.height + measured.shifts.last().roundToInt()
        layout(measured.text.size.width, constraints.constrainHeight(height)) {}
    }
}

/** The text of a paragraph, where each box takes the place of its range of the text. */
private class ParagraphContent(
    val text: AnnotatedString,
    val boxes: List<AnnotatedString.Range<InlineBox>>,
)

private fun List<MxhtmlInline>.toParagraphContent(context: MxhtmlRenderContext): ParagraphContent {
    val boxes = mutableListOf<AnnotatedString.Range<InlineBox>>()
    val text =
        buildAnnotatedString {
            forEach { inline ->
                val start = length
                when (inline) {
                    is MxhtmlInline.Text -> {
                        withStyle(inline.style.toSpanStyle()) { append(inline.text) }
                    }

                    MxhtmlInline.LineBreak -> {
                        append('\n')
                    }

                    is MxhtmlInline.Ruby -> {
                        val box = context.textMeasurer.rubyBox(inline, context.style, context.density)
                        append(inline.base)
                        boxes += AnnotatedString.Range(box, start, length)
                    }

                    is MxhtmlInline.Math -> {
                        val box = context.textMeasurer.mathBox(inline.element, context.mathConfig)
                        append(REPLACEMENT_CHARACTER)
                        boxes += AnnotatedString.Range(box, start, length)
                    }
                }
            }
        }
    return ParagraphContent(text, boxes)
}

/** A paragraph laid out in [text], whose line `i` is drawn [shifts]`[i]` lower to grow around its [boxes]. */
private class ParagraphLayout(
    val text: TextLayoutResult,
    val boxes: List<PlacedBox>,
    val shifts: List<Float>,
) {
    /** The lines by how far they move down. Lines only move further down, so each group is a run of lines. */
    val linesByShift = (0 until text.lineCount).groupBy { shifts[it] }
}

private class PlacedBox(
    val box: InlineBox,
    val line: Int,
    val left: Float,
)

private fun ParagraphContent.layout(
    context: MxhtmlRenderContext,
    maxWidth: Float,
    constraints: Constraints,
): ParagraphLayout {
    val fitted = boxes.map { AnnotatedString.Range(it.item.fittedTo(maxWidth), it.start, it.end) }
    // Each box only takes its width in the text, and is drawn on the baseline apart from it.
    val placeholders =
        fitted.map {
            val placeholder =
                with(context.density) {
                    Placeholder(it.item.width.toSp(), PLACEHOLDER_HEIGHT, PlaceholderVerticalAlign.AboveBaseline)
                }
            AnnotatedString.Range(placeholder, it.start, it.end)
        }
    val text =
        context.textMeasurer.measure(
            text,
            context.style,
            constraints = Constraints(maxWidth = constraints.maxWidth),
            placeholders = placeholders,
        )
    val placed =
        fitted.zip(text.placeholderRects).mapNotNull { (range, rect) ->
            rect?.let { PlacedBox(range.item, text.getLineForOffset(range.start), it.left) }
        }
    val lines =
        (0 until text.lineCount).map { line ->
            val boxes = placed.filter { it.line == line }
            LineExtent(
                top = text.getLineTop(line),
                baseline = text.getLineBaseline(line),
                bottom = text.getLineBottom(line),
                ascent = boxes.maxOfOrNull { it.box.ascent } ?: 0f,
                descent = boxes.maxOfOrNull { it.box.descent } ?: 0f,
                overhangAscent = boxes.maxOfOrNull { it.box.ascent + it.box.overhang } ?: 0f,
            )
        }
    return ParagraphLayout(text, placed, lines.shifts(context.textDescent))
}

private fun DrawScope.draw(layout: ParagraphLayout) {
    val text = layout.text
    layout.linesByShift.forEach { (shift, lines) ->
        translate(top = shift) {
            clipRect(top = text.getLineTop(lines.first()), bottom = text.getLineBottom(lines.last())) { drawText(text) }
        }
    }
    layout.boxes.forEach {
        translate(left = it.left, top = text.getLineBaseline(it.line) + layout.shifts[it.line]) { it.box.draw(this) }
    }
}

/** Browsers' default vertical margin, in em. Adjacent margins collapse into the larger one. */
private val MxhtmlBlock.marginEm: Float
    get() =
        when (this) {
            is MxhtmlBlock.Paragraph -> 1f
            is MxhtmlBlock.InlineRun -> 0f
            is MxhtmlBlock.Blockquote -> 1f
            MxhtmlBlock.HorizontalRule -> RULE_MARGIN_EM
        }

internal fun MxhtmlTextStyle.toSpanStyle() =
    SpanStyle(
        fontWeight = if (bold) FontWeight.Bold else null,
        textDecoration = if (underline) TextDecoration.Underline else null,
    )

// As a blockquote's default `40px` inline margins.
private val BLOCKQUOTE_INDENT = 40.dp
private val RULE_THICKNESS = 1.dp
private const val RULE_ALPHA = 0.3f
private const val RULE_MARGIN_EM = 0.5f

private const val LINE_HEIGHT_EM = 1.7f

// Lower than any font's ascent, so that it does not change the line's height.
private val PLACEHOLDER_HEIGHT = 0.5.em

// As the default alternate text of inline content.
private const val REPLACEMENT_CHARACTER = '\uFFFD'
