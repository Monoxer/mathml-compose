package com.monoxer.mathmlcompose.render.compose.internal.mxhtml

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.monoxer.mathmlcompose.math.MathElement
import com.monoxer.mathmlcompose.mxhtml.MxhtmlInline
import com.monoxer.mathmlcompose.render.compose.internal.mathlayout.MathCanvasConfig
import com.monoxer.mathmlcompose.render.compose.internal.mathlayout.createLayout

/**
 * Math or ruby drawn inside a line of text, in px. [draw] has its origin at the left end of the baseline.
 *
 * [overhang] is how far the box reaches above [ascent] into the line's leading, as a ruby annotation does.
 */
internal class InlineBox(
    val width: Float,
    val ascent: Float,
    val descent: Float,
    val overhang: Float = 0f,
    val draw: DrawScope.() -> Unit,
)

/** Scales this box down to [maxWidth] if it is wider, since a line cannot break inside it. */
internal fun InlineBox.fittedTo(maxWidth: Float): InlineBox {
    if (width <= maxWidth) return this
    val factor = maxWidth / width
    val drawUnscaled = draw
    return InlineBox(
        width = maxWidth,
        ascent = ascent * factor,
        descent = descent * factor,
        overhang = overhang * factor,
    ) {
        scale(factor, pivot = Offset.Zero) { drawUnscaled() }
    }
}

/**
 * A laid-out line of text, and the most its boxes reach above and below its baseline, in px. [overhangAscent] is how
 * far their overhangs reach, which may also take the room below the previous line's baseline.
 */
internal class LineExtent(
    val top: Float,
    val baseline: Float,
    val bottom: Float,
    val ascent: Float,
    val descent: Float,
    val overhangAscent: Float = 0f,
)

/**
 * How far each line moves down as the lines grow around the boxes that do not fit in them, as CSS line boxes do. The
 * last item is how much all the lines grow.
 *
 * An overhang takes the room below the previous line's baseline as it takes the leading, but not where a box there
 * reaches deeper than the text, whose [textDescent] it may overlap.
 */
internal fun List<LineExtent>.shifts(textDescent: Float = 0f): List<Float> {
    var grown = 0f
    var roomBelowPrevious = 0f
    val shifts = ArrayList<Float>(size + 1)
    forEach { line ->
        val roomAbove = line.baseline - line.top
        val above = maxOf(0f, line.ascent - roomAbove, line.overhangAscent - roomAbove - roomBelowPrevious)
        val roomBelow = line.bottom - line.baseline
        val below = maxOf(0f, line.descent - roomBelow)
        shifts += grown + above
        grown += above + below
        roomBelowPrevious = roomBelow + below - maxOf(0f, line.descent - textDescent)
    }
    shifts += grown
    return shifts
}

internal fun TextMeasurer.mathBox(
    element: MathElement,
    config: MathCanvasConfig,
): InlineBox {
    val layout = createLayout(element)
    layout.measure(this, config)
    layout.computeLayout(0f, layout.measuredUpperHeight)
    return InlineBox(
        width = layout.measuredWidth,
        ascent = layout.measuredUpperHeight,
        descent = layout.measuredBottomHeight,
        draw = { with(layout) { draw(config) } },
    )
}

internal fun TextMeasurer.rubyBox(
    ruby: MxhtmlInline.Ruby,
    style: TextStyle,
    density: Density,
): InlineBox {
    val unboundedStyle = style.copy(lineHeight = TextUnit.Unspecified)
    val base = measure(ruby.base, unboundedStyle.merge(ruby.style.toSpanStyle()), maxLines = 1, softWrap = false)
    val annotationSize =
        with(density) { maxOf(style.fontSize.toPx() * RUBY_SIZE_RATIO, MIN_RUBY_SIZE.toPx()).toSp() }
    val annotation =
        measure(
            ruby.annotation,
            unboundedStyle.copy(fontSize = annotationSize).merge(ruby.annotationStyle.toSpanStyle()),
            maxLines = 1,
            softWrap = false,
        )
    val width = maxOf(base.size.width, annotation.size.width).toFloat()
    // On top of the base's em box, whose ascent and descent add up to 1em, rather than the font's ascent, which is far
    // above the glyphs of a Japanese font.
    val baseStyle = base.layoutInput.style
    val annotationBottom = with(density) { baseStyle.fontSize.toPx() } * base.firstBaseline / base.size.height
    return InlineBox(
        width = width,
        ascent = base.firstBaseline.toFloat(),
        descent = base.size.height - base.firstBaseline,
        overhang = maxOf(0f, annotationBottom + annotation.size.height - base.firstBaseline),
        draw = {
            drawText(
                annotation,
                topLeft = Offset((width - annotation.size.width) / 2, -annotationBottom - annotation.size.height),
            )
            drawText(base, topLeft = Offset((width - base.size.width) / 2, -base.firstBaseline))
        },
    )
}

// As `rt {font-size: max(0.5em, 10px);}`.
private const val RUBY_SIZE_RATIO = 0.5f
private val MIN_RUBY_SIZE = 10.dp
