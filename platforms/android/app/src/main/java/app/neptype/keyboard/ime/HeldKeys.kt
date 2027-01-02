package app.neptype.keyboard.ime

/**
 * What a held key offers, laid out as on Gboard so people switching from it keep their habits.
 * [choices] run along the top row, then the bottom row. [primary] is the choice chosen if the
 * finger lifts without sliding; it sits right above the key.
 */
data class HeldMenu(val choices: List<String>, val primary: Int) {
    /** Up to four choices fit in one row; more take two rows, as on Gboard. */
    val rows get() = if (choices.size > 4) 2 else 1
    val columns get() = (choices.size + rows - 1) / rows
}

object HeldKeys {
    /** The comma key's one choice: the keyboard settings. */
    const val SETTINGS = "settings"

    private const val TOP_ROW = "qwertyuiop"
    private const val ASCII_DIGITS = "0123456789"
    private const val NEPALI_DIGITS = "०१२३४५६७८९"

    /** The same digit in the other script: ३ for 3, and 3 for ३. Null for anything else. */
    fun otherScript(digit: String): String? {
        if (digit.length != 1) return null
        val ascii = ASCII_DIGITS.indexOf(digit[0])
        val nepali = NEPALI_DIGITS.indexOf(digit[0])
        return when {
            ascii >= 0 -> NEPALI_DIGITS[ascii].toString()
            nepali >= 0 -> ASCII_DIGITS[nepali].toString()
            else -> null
        }
    }

    /**
     * A held digit key offers the digit it [shows] in the other script, so ०–९ can be typed
     * in English and Nepali + EN, and 0–9 in the other modes, without changing the mode.
     * A [literal] field, which must stay 0–9, offers nothing.
     */
    fun digit(shows: String, literal: Boolean): HeldMenu? =
        if (literal) null else otherScript(shows)?.let { HeldMenu(listOf(it), 0) }

    /**
     * Whether a digit chosen from a held key is the one its key types now. That one goes through
     * the key, so the engine can still keep a code literal; the other script is written as chosen.
     */
    fun typedByKey(choice: String, digitKeys: String): Boolean {
        val digit = choice.singleOrNull()?.let { Character.digit(it, 10) } ?: return false
        return digit in digitKeys.indices && digitKeys[digit].toString() == choice
    }

    // Gboard's English choices. The digit, when there is one, sits under the finger.
    private val accents = mapOf(
        'e' to listOf("ē", "ê", "ë", "è", "#", "é"),
        'u' to listOf("ū", "û", "ü", "ù", "#", "ú"),
        'i' to listOf("ī", "î", "ï", "ì", "#", "í"),
        'o' to listOf("ō", "œ", "ø", "õ", "ô", "ö", "ò", "#", "ó"),
        'a' to listOf("æ", "ã", "å", "ā", "à", "á", "â", "ä"),
        's' to listOf("ß", "ś", "š"),
        'c' to listOf("ç", "ć", "č"),
        'n' to listOf("ñ", "ń"),
        'y' to listOf("#", "ÿ"),
        'z' to listOf("ž", "ź", "ż"),
        'l' to listOf("ł"),
    )

    /**
     * The choices for a held letter, or null when it has none.
     *
     * The number row and the digits on q to p never show together: with the row on screen
     * the digits are one tap away, so the letters keep only their accents.
     *
     * Accents come only with English typing. In the Nepali modes an accented Roman letter
     * has no Nepali spelling, so a held letter offers its digit in both scripts. The digit a
     * tap of that digit key types stays under the finger: the other one sits on the side with
     * room, right of q to t and left of y to p, so the box is never pushed along under the finger.
     */
    fun letter(letter: Char, upper: Boolean, numberRowShown: Boolean, english: Boolean, digits: String): HeldMenu? {
        val lower = letter.lowercaseChar()
        val column = TOP_ROW.indexOf(lower)
        val digit = if (column < 0 || numberRowShown) null else digits[(column + 1) % 10].toString()
        // ß has no one-letter capital in common use ("ß".uppercase() is "SS"), so it stays as it is.
        val marks = if (english) accents[lower].orEmpty().map { if (upper && it != "#" && it != "ß") it.uppercase() else it } else emptyList()
        val other = if (english) null else digit?.let(::otherScript)
        val choices = when {
            digit != null && other != null -> if (column < TOP_ROW.length / 2) listOf(digit, other) else listOf(other, digit)
            marks.isEmpty() -> listOfNotNull(digit)
            digit == null -> marks.filter { it != "#" }
            "#" in marks -> marks.map { if (it == "#") digit else it }
            else -> listOf(digit) + marks
        }
        if (choices.isEmpty()) return null
        val primary = if (digit != null) choices.indexOf(digit) else if (choices.size > 4) (choices.size + 1) / 2 else 0
        return HeldMenu(choices, primary)
    }

    /**
     * The full stop key's punctuation, as Gboard lays it out. In Nepali typing the key shows
     * the purnabiram, so the slot Gboard gives the comma holds the full stop instead.
     */
    fun stop(nepali: Boolean): HeldMenu {
        val top = listOf("&", "%", "+", "\"", "-", ":", "'", "@")
        val bottom = listOf(";", "/", "(", ")", "#", "!", if (nepali) "." else ",", "?")
        return HeldMenu(top + bottom, top.size + 6)
    }

    val comma = HeldMenu(listOf(SETTINGS), 0)
}

/**
 * Which Delete press may still start repeating. A press can wait up to 60ms behind a Space
 * cursor drag before it starts; a slide that begins in that time takes the press over, so its
 * late start must not repeat (and delete the selected words, then keep deleting after the lift).
 */
class DeletePresses {
    private var press = 0
    private var slid = -1
    /** Delete went down: the number of this press, to hand to [mayRepeat] when it starts. */
    fun down(): Int = ++press
    /** A slide took over the latest press. */
    fun slide() { slid = press }
    fun mayRepeat(press: Int) = press == this.press && press != slid
}

/** Sliding left from Delete selects whole words before the caret, as on Gboard. */
object DeleteSwipe {
    /** How much text before the caret a slide can reach, kept within what Undo can restore. */
    const val REACH = EditHistory.LIMIT

    /** How many words before the caret [words] can take: no more than are actually there. */
    fun available(before: String, words: Int): Int {
        if (words <= 0 || before.isEmpty()) return 0
        var i = before.length
        var count = 0
        while (count < words) {
            val from = i
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
            if (i == from) break
            count++
        }
        return count
    }

    /** How many characters before the caret [words] words take, with the spaces after each. */
    fun span(before: String, words: Int): Int {
        var i = before.length
        repeat(words) {
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
        }
        return before.length - i
    }

    /** The tail of the words a slide of [span] characters covers, for the chip above the keys. */
    fun preview(before: String, span: Int, limit: Int): String = when {
        span <= 0 || before.isEmpty() || limit <= 0 -> ""
        span > limit -> before.substring((before.length - limit).coerceAtLeast(0))
        else -> before.substring((before.length - span).coerceAtLeast(0))
    }
}
