package app.neptype.keyboard.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeldKeysTest {
    private val ascii = "0123456789"
    private val nepali = "०१२३४५६७८९"

    @Test
    fun heldTopRowLettersOfferTheirDigitInBothScripts() {
        assertEquals(HeldMenu(listOf("1", "१"), 0), HeldKeys.letter('q', false, numberRowShown = false, english = false, digits = ascii))
        assertEquals(HeldMenu(listOf("१", "1"), 0), HeldKeys.letter('q', false, numberRowShown = false, english = false, digits = nepali))
        // At the right edge the box opens to the left, so the other script comes first.
        assertEquals(HeldMenu(listOf("९", "9"), 1), HeldKeys.letter('o', false, numberRowShown = false, english = false, digits = ascii))
        assertEquals(HeldMenu(listOf("०", "0"), 1), HeldKeys.letter('p', false, numberRowShown = false, english = false, digits = ascii))
        assertEquals(HeldMenu(listOf("0", "०"), 1), HeldKeys.letter('p', false, numberRowShown = false, english = false, digits = nepali))
    }

    @Test
    fun theDigitUnderTheFingerIsTheOneTheLetterTypedBefore() {
        for (digits in listOf(ascii, nepali)) for ((column, letter) in "qwertyuiop".withIndex()) {
            val menu = HeldKeys.letter(letter, false, numberRowShown = false, english = false, digits = digits)!!
            assertEquals("$letter in $digits", digits[(column + 1) % 10].toString(), menu.choices[menu.primary])
            assertEquals("$letter in $digits", 2, menu.choices.size)
        }
    }

    @Test
    fun aHeldDigitKeyOffersTheOtherScript() {
        assertEquals(HeldMenu(listOf("३"), 0), HeldKeys.digit("3", literal = false))
        assertEquals(HeldMenu(listOf("3"), 0), HeldKeys.digit("३", literal = false))
        assertEquals(HeldMenu(listOf("०"), 0), HeldKeys.digit("0", literal = false))
        // Fields that must stay 0–9.
        for (digit in ascii) assertNull(HeldKeys.digit(digit.toString(), literal = true))
        assertNull(HeldKeys.digit("@", literal = false))
    }

    @Test
    fun onlyTheDigitItsKeyTypesGoesThroughTheKey() {
        assertTrue(HeldKeys.typedByKey("3", ascii))
        assertTrue(HeldKeys.typedByKey("३", nepali))
        assertFalse("written as chosen in Nepali + EN", HeldKeys.typedByKey("३", ascii))
        assertFalse("written as chosen in All Nepali", HeldKeys.typedByKey("3", nepali))
        assertFalse(HeldKeys.typedByKey("é", ascii))
    }

    @Test
    fun digitsNeverShowOnTwoRows() {
        for (letter in "qwertyuiop") for (english in listOf(true, false)) {
            val menu = HeldKeys.letter(letter, false, numberRowShown = true, english = english, digits = ascii)
            assertFalse("$letter, english $english", menu?.choices.orEmpty().any { it[0].isDigit() })
        }
        assertNull(HeldKeys.letter('q', false, numberRowShown = true, english = true, digits = ascii))
    }

    @Test
    fun englishAddsGboardAccentsWithTheDigitUnderTheFinger() {
        val e = HeldKeys.letter('e', false, numberRowShown = false, english = true, digits = ascii)!!
        assertEquals(listOf("ē", "ê", "ë", "è", "3", "é"), e.choices)
        assertEquals("3", e.choices[e.primary])
        assertEquals(2, e.rows)
        val a = HeldKeys.letter('a', false, numberRowShown = false, english = true, digits = ascii)!!
        assertEquals("à", a.choices[a.primary])
        assertEquals("É", HeldKeys.letter('e', true, numberRowShown = false, english = true, digits = ascii)!!.choices.last())
        // Shift does not turn ß into SS: every choice is one character.
        val s = HeldKeys.letter('s', true, numberRowShown = false, english = true, digits = ascii)!!
        assertTrue(s.choices.toString(), "ß" in s.choices && s.choices.all { it.length == 1 })
    }

    @Test
    fun nepaliTypingOffersNoAccents() {
        assertEquals(listOf("3", "३"), HeldKeys.letter('e', false, numberRowShown = false, english = false, digits = ascii)!!.choices)
        assertNull(HeldKeys.letter('a', false, numberRowShown = false, english = false, digits = ascii))
    }

    @Test
    fun theFullStopMenuKeepsAFullStopInNepali() {
        val english = HeldKeys.stop(nepali = false)
        assertEquals(",", english.choices[english.primary])
        val nepali = HeldKeys.stop(nepali = true)
        assertEquals(".", nepali.choices[nepali.primary])
        assertTrue("," !in nepali.choices)
        assertEquals(16, nepali.choices.size)
    }

    @Test
    fun slidingFromDeleteSelectsWholeWords() {
        val text = "hello world again"
        assertEquals(0, DeleteSwipe.span(text, 0))
        assertEquals("again".length, DeleteSwipe.span(text, 1))
        assertEquals("world again".length, DeleteSwipe.span(text, 2))
        assertEquals(text.length, DeleteSwipe.span(text, 5))
        assertEquals("नमस्ते ".length, DeleteSwipe.span("म नमस्ते ", 1))
    }

    @Test
    fun aSlideStopsAtTheWordsInTheText() {
        assertEquals(0, DeleteSwipe.available("", 5))
        assertEquals(1, DeleteSwipe.available("hello world again", 1))
        assertEquals(3, DeleteSwipe.available("hello world again", 5))
        assertEquals(2, DeleteSwipe.available("म नमस्ते ", 5))
        assertEquals(1, DeleteSwipe.available("   ", 5))
        assertEquals(0, DeleteSwipe.available("hello", 0))
    }

    @Test
    fun aSlideOfTheSnapshotReachCanBeUndone() {
        assertTrue(DeleteSwipe.REACH <= EditHistory.LIMIT)
        val field = "a".repeat(DeleteSwipe.REACH)
        val history = EditHistory()
        history.start(FieldText(field, true))
        history.prepare(deletes = true)
        history.insert("")
        history.remove(DeleteSwipe.REACH)
        history.close()
        assertTrue(history.canUndo)
        assertEquals(EditHistory.Change("", field), history.plan(true, FieldText("", true)))
    }

    @Test
    fun theDeleteChipShowsTheTailOfWhatTheSlideCovers() {
        val text = "hello world again"
        assertEquals("", DeleteSwipe.preview(text, 0, 160))
        assertEquals("again", DeleteSwipe.preview(text, 5, 160))
        assertEquals("world again", DeleteSwipe.preview(text, 11, 160))
        assertEquals("ld again", DeleteSwipe.preview(text, 11, 8))
    }

    @Test
    fun aSlideRightAfterACursorDragStopsTheWaitingRepeat() {
        val presses = DeletePresses()
        val held = presses.down()
        assertTrue("an ordinary press repeats", presses.mayRepeat(held))
        val slid = presses.down() // its start waits behind a cursor drag
        presses.slide()           // the slide begins before the wait ends
        assertFalse("the late start must not repeat", presses.mayRepeat(slid))
        val next = presses.down()
        assertTrue("the next press repeats again", presses.mayRepeat(next))
        assertFalse("an older press never starts late", presses.mayRepeat(slid))
    }
}
