package com.monoxer.mathmlcompose.mxhtml

import com.monoxer.mathmlcompose.mathml.MathMLParser
import com.monoxer.mathmlcompose.mxhtml.MxhtmlBlock.Blockquote
import com.monoxer.mathmlcompose.mxhtml.MxhtmlBlock.HorizontalRule
import com.monoxer.mathmlcompose.mxhtml.MxhtmlBlock.InlineRun
import com.monoxer.mathmlcompose.mxhtml.MxhtmlBlock.Paragraph
import com.monoxer.mathmlcompose.mxhtml.MxhtmlInline.LineBreak
import com.monoxer.mathmlcompose.mxhtml.MxhtmlInline.Math
import com.monoxer.mathmlcompose.mxhtml.MxhtmlInline.Ruby
import com.monoxer.mathmlcompose.mxhtml.MxhtmlInline.Text
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MxhtmlParserTest {
    private val plain = MxhtmlTextStyle()
    private val bold = MxhtmlTextStyle(bold = true)
    private val underline = MxhtmlTextStyle(underline = true)

    private fun blocks(body: String) = MxhtmlParser.parse("<mxhtml>$body</mxhtml>")?.blocks

    private fun inlineRun(vararg inlines: MxhtmlInline) = InlineRun(inlines.toList())

    private fun paragraph(vararg inlines: MxhtmlInline) = Paragraph(inlines.toList())

    private fun text(
        text: String,
        style: MxhtmlTextStyle = plain,
    ) = Text(text, style)

    @Test
    fun parse_returnsNullUnlessTheTextIsMxhtml() {
        listOf(
            // Without the wrapper.
            "plain text",
            "<b>bold</b>",
            "<math><mi>x</mi></math>",
            "<mxhtml>unclosed",
            // With a tag outside the whitelist.
            "<mxhtml><i>x</i></mxhtml>",
            "<mxhtml><b>a</b><img src=\"x\"/></mxhtml>",
            "<mxhtml>a < b</mxhtml>",
            "<mxhtml><math><mi>x</mi><foo/></math></mxhtml>",
            "<mxhtml><B>a</B></mxhtml>",
        ).forEach { assertNull(MxhtmlParser.parse(it), it) }
    }

    @Test
    fun parse_splitsParagraphsAtPAndKeepsLineBreaks() {
        assertEquals(
            listOf(
                inlineRun(text("a"), LineBreak, text("b")),
                paragraph(text("c")),
                inlineRun(text("d")),
                paragraph(text("e")),
                HorizontalRule,
                inlineRun(text("f")),
            ),
            blocks("a<br>b<p>c</p>d<p>e<hr>f</p>"),
        )
    }

    @Test
    fun parse_nestsBoldAndUnderline() {
        assertEquals(
            listOf(
                inlineRun(
                    text("a", bold),
                    text("b", MxhtmlTextStyle(bold = true, underline = true)),
                    text("c", underline),
                    text("d"),
                ),
            ),
            blocks("<b>a<u>b</b>c</u>d"),
        )
    }

    @Test
    fun parse_collapsesWhitespaceAsHtml() {
        assertEquals(
            listOf(inlineRun(text("a b "), text("c", bold), LineBreak, text("d"))),
            blocks("  a \n\t b <b> c</b> <br>  d  "),
        )
    }

    @Test
    fun parse_keepsAnEmptyLineForAParagraphOfOnlyALineBreak() {
        assertEquals(
            listOf(paragraph(text("a")), inlineRun(), paragraph(text("b"))),
            blocks("<p>a</p><br><p>b</p>"),
        )
    }

    @Test
    fun parse_dropsATrailingLineBreakAndWhitespaceOnlyParagraphs() {
        assertEquals(listOf(paragraph(text("a"))), blocks("<p>a<br></p> <p> </p>"))
    }

    @Test
    fun parse_pairsEachRubyBaseWithItsAnnotation() {
        assertEquals(
            listOf(inlineRun(Ruby("漢", "かん", plain, plain), Ruby("字", "じ", plain, plain), text("を"))),
            blocks("<ruby>漢<rt>かん</rt>字<rt>じ</rt></ruby>を"),
        )
    }

    @Test
    fun parse_readsRubyBasesInRb() {
        assertEquals(
            listOf(inlineRun(Ruby("漢字", "かんじ", bold, bold))),
            blocks("<b><ruby><rb>漢字</rb><rt>かんじ</rt></ruby></b>"),
        )
    }

    @Test
    fun parse_pairsGroupedRubyBasesWithTheirAnnotationsInOrder() {
        listOf(
            "<ruby><rb>漢</rb><rb>字</rb><rt>かん</rt><rt>じ</rt></ruby>",
            "<ruby><rb>漢<rb>字<rt>かん<rt>じ</ruby>",
        ).forEach {
            assertEquals(listOf(inlineRun(Ruby("漢", "かん", plain, plain), Ruby("字", "じ", plain, plain))), blocks(it), it)
        }
    }

    @Test
    fun parse_showsAGroupedRubyBaseWithoutAnAnnotationAsText() {
        assertEquals(
            listOf(inlineRun(Ruby("漢", "かん", plain, plain), text("字"))),
            blocks("<ruby><rb>漢</rb><rb>字</rb><rt>かん</rt></ruby>"),
        )
    }

    @Test
    fun parse_showsRubyBaseWithoutAnnotationAsText() {
        assertEquals(listOf(inlineRun(text("漢字"))), blocks("<ruby>漢字</ruby>"))
    }

    @Test
    fun parse_placesMathInsideTheText() {
        val math = "<math><mfrac><mi>a</mi><mi>b</mi></mfrac></math>"

        assertEquals(
            listOf(inlineRun(text("x = "), Math(MathMLParser.parse(math)), text("."))),
            blocks("x = $math."),
        )
    }

    @Test
    fun parse_readsRulesAndNestedBlockquotes() {
        assertEquals(
            listOf(
                inlineRun(text("a")),
                HorizontalRule,
                Blockquote(listOf(inlineRun(text("b")), Blockquote(listOf(inlineRun(text("c")))))),
                inlineRun(text("d")),
            ),
            blocks("a<hr/><blockquote>b<blockquote>c</blockquote></blockquote>d"),
        )
    }

    @Test
    fun parse_decodesEntities() {
        assertEquals(
            listOf(inlineRun(text("<b> & \" ' 中 😀   &unknown; &#0;"))),
            blocks("&lt;b&gt; &amp; &quot; &apos; &#20013; &#x1F600; &nbsp; &unknown; &#0;"),
        )
    }

    @Test
    fun parse_treatsSpanMxhtmlAndStrayMathMLTagsAsPlainWrappers() {
        assertEquals(
            listOf(inlineRun(text("abc"))),
            blocks("<span style=\"color:red\">a</span><mi>b</mi><mxhtml>c</mxhtml>"),
        )
    }

    @Test
    fun parse_skipsCommentsAndIgnoresUnmatchedClosingTags() {
        assertEquals(listOf(inlineRun(text("a"), text("b", bold))), blocks("<!-- <i>note</i> --></b>a<b>b"))
    }

    @Test
    fun parse_ignoresAnUnmatchedBlockquoteClosingTag() {
        assertEquals(listOf(inlineRun(text("ab"))), blocks("a</blockquote>b"))
    }

    @Test
    fun parse_skipsAGreaterThanSignInAQuotedAttribute() {
        assertEquals(
            listOf(inlineRun(text("answer it"))),
            blocks("<span title=\"1 > 0\">answer</span> <span title = '2 > 1' lang=it's>it</span>"),
        )
    }

    @Test
    fun parse_underlinesARubyAnnotationOnlyFromInsideItsRt() {
        assertEquals(
            listOf(inlineRun(Ruby("漢", "かん", underline, plain), Ruby("字", "じ", plain, underline))),
            blocks("<u><ruby>漢<rt>かん</rt></ruby></u><ruby>字<rt><u>じ</u></rt></ruby>"),
        )
    }

    @Test
    fun parse_keepsTheStyleARubyBaseStartsIn() {
        assertEquals(
            listOf(inlineRun(Ruby("漢", "かん", bold, plain), Ruby("字", "じ", plain, bold))),
            blocks("<ruby><b>漢</b><rt>かん</rt>字<b><rt>じ</rt></b></ruby>"),
        )
    }
}
