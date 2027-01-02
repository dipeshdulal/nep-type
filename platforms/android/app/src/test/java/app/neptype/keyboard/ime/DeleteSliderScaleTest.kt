package app.neptype.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteSliderScaleTest {
    @Test
    fun noTravelAndShortTravelRemoveNothingUntilTheFirstStep() {
        assertEquals(0, DeleteSliderScale.words(0f))
        assertEquals(0, DeleteSliderScale.words(-4f))
        assertEquals(0, DeleteSliderScale.words(19.9f))
        assertEquals(1, DeleteSliderScale.words(20f))
    }

    @Test
    fun theFirstWordsKeepTheirSteadyFineStep() {
        for (n in 1..DeleteSliderScale.FINE_WORDS) {
            assertEquals(n * 20f, DeleteSliderScale.travelDp(n), 0.001f)
            assertEquals(n, DeleteSliderScale.words(n * 20f))
            assertEquals(n - 1, DeleteSliderScale.words(n * 20f - 0.01f))
        }
    }

    @Test
    fun travelAndWordCountAgreeForTicksAndDeletes() {
        for (n in 1..250) {
            val travel = DeleteSliderScale.travelDp(n)
            assertEquals("$n words at $travel dp", n, DeleteSliderScale.words(travel))
            assertEquals("just before $n words", n - 1, DeleteSliderScale.words(travel - 0.01f))
        }
    }

    @Test
    fun aFullKeyboardReachesManyWordsAndMoreTravelReachesHundreds() {
        // The Delete key's slide across a phone keyboard is about 330-340 dp.
        assertTrue(DeleteSliderScale.words(340f) >= 70)
        assertTrue(DeleteSliderScale.words(700f) >= 300)
    }

    @Test
    fun eachWordTakesLessTravelThanTheOneBefore() {
        var previous = Float.MAX_VALUE
        for (n in 2..120) {
            val step = DeleteSliderScale.travelDp(n) - DeleteSliderScale.travelDp(n - 1)
            assertTrue("step at $n words: $step", step <= previous + 0.001f)
            previous = step
        }
    }

    @Test
    fun rulerMarksKeepEvenGapsAtWordBoundaries() {
        val marks = DeleteSliderScale.tickWords(500)
        assertTrue(marks.size > 20)
        assertEquals(1, marks.first())
        for (i in 1 until marks.size) {
            val gap = DeleteSliderScale.travelDp(marks[i]) - DeleteSliderScale.travelDp(marks[i - 1])
            assertTrue("gap before ${marks[i]}: $gap", gap >= DeleteSliderScale.TICK_STEP_DP - 0.001f)
            // The next word after the previous mark would have been too close, so the gap cannot
            // grow beyond one word step past the target.
            assertTrue("gap before ${marks[i]}: $gap", gap <= DeleteSliderScale.TICK_STEP_DP + 8f)
        }
        for (i in 1 until marks.size) assertTrue(marks[i] > marks[i - 1])
    }
}
