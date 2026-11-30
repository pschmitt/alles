package dev.pschmitt.alles.ui.screens

import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.HomeSectionKind
import dev.pschmitt.alles.net.TileSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TileSpanTest {
    private val section =
        HomeLayoutSection("s", HomeSectionKind.Cards, "", visible = true, cards = emptyList())
    private val card = HomeLayoutCard(HomeCardKind.Overview, "weather")

    @Test
    fun presetsMapToSpans() {
        assertEquals(TileSpan(2, 2), card.spanIn(section))
        assertEquals(TileSpan(1, 1), card.copy(size = TileSize.Mini).spanIn(section))
        assertEquals(
            TileSpan(4, 1),
            card.copy(size = TileSize.Compact, wide = true).spanIn(section),
        )
    }

    @Test
    fun freeSpansWinAndKeepANearestPresetForOlderApps() {
        val tall = card.withSpan(TileSpan(2, 3), section)
        assertEquals(TileSpan(2, 3), tall.spanIn(section))
        assertNull(tall.size) // Regular, as the section.
        assertFalse(tall.wide)
        assertEquals(TileSize.Regular, tall.displaySizeIn(section))
        val strip = card.withSpan(TileSpan(4, 1), section)
        assertEquals(TileSize.Compact, strip.size)
        assertTrue(strip.wide)
        assertTrue(strip.isWide)
        val narrow = card.withSpan(TileSpan(1, 3), section)
        assertEquals(TileSize.Mini, narrow.displaySizeIn(section))
        assertEquals(TileSize.Regular, narrow.size ?: TileSize.Regular)
    }

    @Test
    fun placementFitsTallTiles() {
        val cells =
            placeTiles(listOf(TileSpan(2, 3), TileSpan(2, 1), TileSpan(2, 1), TileSpan(4, 1)))
        assertEquals(0 to 0, cells[0].row to cells[0].column)
        assertEquals(0 to 2, cells[1].row to cells[1].column)
        assertEquals(1 to 2, cells[2].row to cells[2].column)
        assertEquals(3 to 0, cells[3].row to cells[3].column)
    }
}
