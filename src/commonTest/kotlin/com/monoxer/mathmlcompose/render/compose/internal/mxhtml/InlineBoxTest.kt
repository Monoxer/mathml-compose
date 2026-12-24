package com.monoxer.mathmlcompose.render.compose.internal.mxhtml

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class InlineBoxTest {
    private fun box(
        ascent: Float,
        descent: Float,
    ) = InlineBox(width = 10f, ascent = ascent, descent = descent, draw = {})

    // A line 20 high with its baseline 14 below its top, reaching 6 above and 2 below with its boxes.
    private fun line(
        top: Float,
        ascent: Float = 6f,
        descent: Float = 2f,
        overhangAscent: Float = 0f,
    ) = LineExtent(
        top = top,
        baseline = top + 14f,
        bottom = top + 20f,
        ascent = ascent,
        descent = descent,
        overhangAscent = overhangAscent,
    )

    @Test
    fun shifts_keepLinesWhoseBoxesFit() {
        assertEquals(listOf(0f, 0f, 0f), listOf(line(0f), line(20f)).shifts())
    }

    @Test
    fun shifts_growOnlyTheLinesWhoseBoxesDoNotFit() {
        // 4 more above the baseline of the second line, and 3 more below it.
        val lines = listOf(line(0f), line(20f, ascent = 18f, descent = 9f), line(40f))

        assertEquals(listOf(0f, 4f, 7f, 7f), lines.shifts())
    }

    @Test
    fun shifts_growLinesOnlyForOverhangsThatDoNotFitBelowThePreviousLine() {
        // (overhang ascents of the first and the second line) to shifts. The first line has 4 room below its boxes.
        listOf(
            // 4 above the first line, which has no line before it.
            (18f to 0f) to listOf(4f, 4f, 4f),
            // 18 on the second line takes 14 from the line and 4 from below the first line.
            (0f to 18f) to listOf(0f, 0f, 0f),
            // 20 on the second line is 2 more than it and the first line have.
            (0f to 20f) to listOf(0f, 2f, 2f),
        ).forEach { (overhangAscents, expected) ->
            val (first, second) = overhangAscents
            val lines = listOf(line(0f, overhangAscent = first), line(20f, overhangAscent = second))

            assertEquals(expected, lines.shifts(), "$overhangAscents")
        }
    }

    @Test
    fun shifts_letAnOverhangOverlapTheTextBelowThePreviousLine() {
        // Ruby on both lines, whose bases reach the text's descent of 2. 19 on the second line takes 5 from the first.
        val lines = listOf(line(0f, overhangAscent = 18f), line(20f, overhangAscent = 19f))

        assertEquals(listOf(4f, 4f, 4f), lines.shifts(textDescent = 2f))
    }

    @Test
    fun fittedTo_scalesAWideBoxDownToTheWidth() {
        val fitted =
            InlineBox(width = 200f, ascent = 20f, descent = 40f, overhang = 10f, draw = {}).fittedTo(100f)

        assertEquals(
            listOf(100f, 10f, 20f, 5f),
            listOf(fitted.width, fitted.ascent, fitted.descent, fitted.overhang),
        )
    }

    @Test
    fun fittedTo_keepsABoxThatFits() {
        val box = box(ascent = 20f, descent = 40f)

        assertSame(box, box.fittedTo(100f))
    }
}
