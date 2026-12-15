package io.github.sproor.sleeptimer.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutRulesTest {

    private fun assertLayout(expected: DialLayout, widthDp: Float, heightDp: Float, label: String) {
        assertEquals("$label ${widthDp}×$heightDp", expected, LayoutRules.chooseLayout(widthDp, heightDp))
    }

    @Test
    fun phones() {
        assertLayout(DialLayout.Vertical, 411f, 891f, "phone portrait")
        assertLayout(DialLayout.Horizontal, 891f, 411f, "phone landscape")
        assertLayout(DialLayout.Vertical, 320f, 568f, "small phone portrait")
        assertLayout(DialLayout.Horizontal, 568f, 320f, "small phone landscape")
    }

    @Test
    fun tablets() {
        assertLayout(DialLayout.Vertical, 800f, 1280f, "tablet portrait")
        assertLayout(DialLayout.Horizontal, 1280f, 800f, "tablet landscape")
    }

    @Test
    fun foldables() {
        assertLayout(DialLayout.Vertical, 673f, 841f, "foldable unfolded portrait")
        assertLayout(DialLayout.Horizontal, 841f, 673f, "foldable unfolded landscape")
    }

    @Test
    fun dialSizeStaysWithinBounds() {
        val cases = listOf(
            100f to 100f,
            320f to 300f,
            411f to 500f,
            800f to 1280f,
            2000f to 2000f,
        )
        for ((width, height) in cases) {
            val size = LayoutRules.dialSize(width, height)
            assertTrue("dialSize($width, $height) = $size", size in 200f..560f)
        }
        assertEquals("90% of the shorter side", 369.9f, LayoutRules.dialSize(411f, 600f), 0.01f)
    }
}
