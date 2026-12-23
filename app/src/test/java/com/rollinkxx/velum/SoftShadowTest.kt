package com.rollinkxx.velum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoftShadowTest {

    @Test
    fun darkThemesUseVisibleSoftShadowForCardsAndButtons() {
        for (theme in listOf(AppTheme.OBSIDIAN, AppTheme.HARDWARE)) {
            assertEquals(24f, SoftShadow.spec(theme, ShadowKind.CARD).dx)
            assertEquals(25f, SoftShadow.spec(theme, ShadowKind.CARD).dy)
            assertEquals(18f, SoftShadow.spec(theme, ShadowKind.CARD).blur)
            assertEquals(38, SoftShadow.spec(theme, ShadowKind.CARD).alphaPercent)
            assertEquals(15f, SoftShadow.spec(theme, ShadowKind.BUTTON).dx)
            assertEquals(23f, SoftShadow.spec(theme, ShadowKind.BUTTON).dy)
            assertEquals(18f, SoftShadow.spec(theme, ShadowKind.BUTTON).blur)
            assertEquals(38, SoftShadow.spec(theme, ShadowKind.BUTTON).alphaPercent)
        }
    }

    @Test
    fun frontDepthPushesShadowTwoDpFurtherAndStronger() {
        val card = SoftShadow.spec(AppTheme.FRONT_DEPTH, ShadowKind.CARD)
        assertEquals(26f, card.dx)
        assertEquals(27f, card.dy)
        assertEquals(20f, card.blur)
        assertEquals(45, card.alphaPercent)
        val button = SoftShadow.spec(AppTheme.FRONT_DEPTH, ShadowKind.BUTTON)
        assertEquals(17f, button.dx)
        assertEquals(25f, button.dy)
        assertEquals(20f, button.blur)
        assertEquals(45, button.alphaPercent)
        val chip = SoftShadow.spec(AppTheme.FRONT_DEPTH, ShadowKind.CHIP)
        assertEquals(10f, chip.dx)
        assertEquals(14f, chip.dy)
        assertEquals(20f, chip.blur)
        assertEquals(45, chip.alphaPercent)
    }

    @Test
    fun chipsAndOrbStayCompact() {
        val chip = SoftShadow.spec(AppTheme.HARDWARE, ShadowKind.CHIP)
        assertEquals(8f, chip.dx)
        assertEquals(12f, chip.dy)
        assertEquals(12f, chip.blur)
        assertEquals(35, chip.alphaPercent)
        for (theme in AppTheme.entries) {
            val themeChip = SoftShadow.spec(theme, ShadowKind.THEME_CHIP)
            val orb = SoftShadow.spec(theme, ShadowKind.ORB)
            assertTrue("chip tema ${themeChip.dx}/${themeChip.dy}", themeChip.dx in 4f..6f)
            assertTrue(themeChip.dy in 6f..8f)
            assertEquals(8f, themeChip.blur)
            assertEquals(30, themeChip.alphaPercent)
            assertEquals(themeChip.dx, orb.dx)
            assertEquals(themeChip.dy, orb.dy)
        }
    }

    @Test
    fun shadowBoxStartsAtHardSideEdgeNotViewEdge() {
        val spec = SoftShadow.spec(AppTheme.HARDWARE, ShadowKind.CARD).scale(1f)
        val box = SoftShadow.box(10f, 20f, 370f, 520f, spec)
        assertEquals(357f, box.faceRight)
        assertEquals(507f, box.faceBottom)
        assertEquals(381f, box.shadowRight)
        assertEquals(532f, box.shadowBottom)
        assertEquals(34f, box.shadowLeft)
        assertEquals(45f, box.shadowTop)
        assertEquals(97, spec.alpha)
    }
}
