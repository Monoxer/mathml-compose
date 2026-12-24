package com.monoxer.mathmlcompose.render.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.monoxer.mathmlcompose.math.MathElement
import com.monoxer.mathmlcompose.mathml.MathMLParser
import com.monoxer.mathmlcompose.mxhtml.MxhtmlDocument
import com.monoxer.mathmlcompose.mxhtml.MxhtmlParser
import com.monoxer.mathmlcompose.mxhtml.splitMxhtmlSegments
import com.monoxer.mathmlcompose.render.compose.internal.mxhtml.MxhtmlDocumentView
import com.monoxer.mathmlcompose.render.compose.preview.PreviewDefaults
import org.jetbrains.compose.ui.tooling.preview.Preview

/**
 * Renders Monoxer formula node text, which may be:
 * - Rich text: `<mxhtml>…</mxhtml>` with `p`, `br`, `b`, `u`, `ruby`, `hr`, `blockquote`, `span` and inline `<math>`
 * - Pure MathML: `<math>...</math>`
 * - Text mixed with MathML, each segment on its own line
 * - Plain text
 */
@Composable
fun MxhtmlView(
    text: String,
    colors: MxhtmlColors,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 18.sp,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    mathFontFamily: FontFamily = FontFamily.Default,
) {
    when (val content = remember(text) { parseContent(text) }) {
        is MxhtmlContent.RichText -> {
            MxhtmlDocumentView(
                document = content.document,
                colors = colors,
                fontSize = fontSize,
                color = color,
                fontWeight = fontWeight,
                mathFontFamily = mathFontFamily,
                modifier = modifier,
            )
        }

        is MxhtmlContent.Math -> {
            MathCanvas(
                element = content.element,
                colors = colors,
                modifier = modifier.horizontalScroll(rememberScrollState()),
                fontSize = fontSize,
                color = color,
                fontFamily = mathFontFamily,
            )
        }

        is MxhtmlContent.Mixed -> {
            Column(modifier = modifier.fillMaxWidth()) {
                content.parts.forEach { part ->
                    when (part) {
                        is MxhtmlContent.Math -> {
                            MathCanvas(
                                element = part.element,
                                colors = colors,
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                fontSize = fontSize,
                                color = color,
                                fontFamily = mathFontFamily,
                            )
                        }

                        is MxhtmlContent.Plain -> {
                            Text(text = part.text, fontSize = fontSize, color = color, fontWeight = fontWeight)
                        }
                    }
                }
            }
        }

        is MxhtmlContent.Plain -> {
            Text(
                text = content.text,
                fontSize = fontSize,
                color = color,
                fontWeight = fontWeight,
                modifier = modifier,
            )
        }
    }
}

private sealed interface MxhtmlContent {
    class RichText(
        val document: MxhtmlDocument,
    ) : MxhtmlContent

    class Math(
        val element: MathElement,
    ) : MxhtmlContent,
        MixedPart

    /** Text and math, each on its own line. */
    class Mixed(
        val parts: List<MixedPart>,
    ) : MxhtmlContent

    class Plain(
        val text: String,
    ) : MxhtmlContent,
        MixedPart

    sealed interface MixedPart
}

private fun parseContent(text: String): MxhtmlContent {
    MxhtmlParser.parse(text)?.let { return MxhtmlContent.RichText(it) }
    val trimmed = text.trim()
    return when {
        trimmed.startsWith("<math") -> MxhtmlContent.Math(MathMLParser.parse(trimmed))
        trimmed.contains("<math") -> MxhtmlContent.Mixed(parseMixedParts(trimmed))
        else -> MxhtmlContent.Plain(trimmed)
    }
}

private fun parseMixedParts(trimmed: String): List<MxhtmlContent.MixedPart> {
    val inner =
        if (trimmed.startsWith("<mxhtml>")) {
            trimmed.removePrefix("<mxhtml>").removeSuffix("</mxhtml>")
        } else {
            trimmed
        }
    return splitMxhtmlSegments(inner).mapNotNull { segment ->
        when {
            segment.startsWith("<math") -> MxhtmlContent.Math(MathMLParser.parse(segment))
            segment.isNotBlank() -> MxhtmlContent.Plain(segment.trim())
            else -> null
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun MxhtmlViewPlainTextPreview() {
    MxhtmlView(text = "二次方程式 ax²+bx+c=0 の解を求めよ。", colors = PreviewDefaults.colors)
}

@Preview(showBackground = true)
@Composable
private fun MxhtmlViewPureMathPreview() {
    MxhtmlView(
        text =
            "<math><mfrac><mrow><mo>-</mo><mi>b</mi><mo>&#177;</mo>" +
                "<msqrt><mrow><msup><mi>b</mi><mn>2</mn></msup><mo>-</mo><mn>4</mn><mi>a</mi><mi>c</mi></mrow>" +
                "</msqrt></mrow><mrow><mn>2</mn><mi>a</mi></mrow></mfrac></math>",
        colors = PreviewDefaults.colors,
    )
}

@Preview(showBackground = true)
@Composable
private fun MxhtmlViewMixedPreview() {
    MxhtmlView(
        text =
            "解の公式は <math><mi>x</mi><mo>=</mo>" +
                "<mfrac><mrow><mo>-</mo><mi>b</mi></mrow><mrow><mn>2</mn><mi>a</mi></mrow></mfrac></math> です。",
        colors = PreviewDefaults.colors,
    )
}

@Preview(showBackground = true)
@Composable
private fun MxhtmlViewRichTextPreview() {
    MxhtmlView(
        text =
            "<mxhtml><p><b>問1</b> 次の<u>下線部</u>の<ruby>漢字<rt>かんじ</rt></ruby>を読め。</p>" +
                "<p>解の公式は <math><mi>x</mi><mo>=</mo><mfrac><mrow><mo>-</mo><mi>b</mi></mrow>" +
                "<mrow><mn>2</mn><mi>a</mi></mrow></mfrac></math> です。<br>次の行</p>" +
                "<hr><blockquote>引用文</blockquote></mxhtml>",
        colors = PreviewDefaults.colors,
    )
}
