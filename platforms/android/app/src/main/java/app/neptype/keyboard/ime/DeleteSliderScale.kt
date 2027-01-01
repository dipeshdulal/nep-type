package app.neptype.keyboard.ime

import kotlin.math.floor
import kotlin.math.sqrt

/**
 * Turns how far the Delete slide has travelled into how many words before the caret it removes.
 *
 * A plain ruler (one word per [FINE_STEP_DP] forever) only reaches fifteen or so words across a
 * phone keyboard. The first [FINE_WORDS] words keep that steady step, so a short delete stays
 * precise; after that the words come faster as the finger goes further, like a zooming timeline.
 * Across one keyboard the slide covers seventy words, and dragging on reaches hundreds. Dragging
 * back gives words back with the same rule, so nothing is lost.
 *
 * All distances are in dp. The view converts pixels, and tests hold the curve so a change cannot
 * make a short slide coarse or a long one impossible.
 */
object DeleteSliderScale {
    /** Words that keep the steady step, for precise short deletes. */
    const val FINE_WORDS = 4
    /** Leftward travel, in dp, that removes one of the first [FINE_WORDS] words. */
    const val FINE_STEP_DP = 20f

    /** Fine travel used up before the curve starts: four words at 20 dp. */
    private const val FINE_TRAVEL_DP = FINE_WORDS * FINE_STEP_DP
    /** Past the fine words, every word costs this much travel before the quadratic term adds more. */
    private const val LINEAR_STEP_DP = 16f
    private const val QUADRATIC_SCALE_DP = 36f

    /**
     * Words removed after travelling [travelDp] left of where Delete went down.
     * Travel before the first word is zero words; travel past the end of the text is the caller's cap.
     */
    fun words(travelDp: Float): Int {
        if (!(travelDp > 0f)) return 0
        if (travelDp < FINE_TRAVEL_DP) return floor(travelDp / FINE_STEP_DP).toInt()
        val extra = travelDp - FINE_TRAVEL_DP
        val words = FINE_WORDS + extra / LINEAR_STEP_DP + (extra / QUADRATIC_SCALE_DP) * (extra / QUADRATIC_SCALE_DP)
        // The tiny nudge keeps a tick that sits exactly on a word boundary from rounding down.
        return floor(words + 1e-4f).toInt()
    }

    /**
     * Travel in dp at which the slide first removes [words] words: the inverse of [words], used to
     * place the ruler's marks so each mark is exactly where its word goes.
     */
    fun travelDp(words: Int): Float {
        if (words <= 0) return 0f
        if (words <= FINE_WORDS) return words * FINE_STEP_DP
        // Solve 4 + x/16 + (x/36)^2 = words for x, then add the fine travel.
        val scale = QUADRATIC_SCALE_DP * QUADRATIC_SCALE_DP
        val extra = (-1f / LINEAR_STEP_DP + sqrt(1f / (LINEAR_STEP_DP * LINEAR_STEP_DP) + 4f * (words - FINE_WORDS) / scale)) * scale / 2f
        return FINE_TRAVEL_DP + extra
    }
}
