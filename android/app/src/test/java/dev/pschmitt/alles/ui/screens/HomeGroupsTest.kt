package dev.pschmitt.alles.ui.screens

import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.HomeSectionKind
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGroupsTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private fun card(id: String) = HomeLayoutCard(HomeCardKind.Shortcut, id)

    private val group =
        HomeLayoutCard(
            HomeCardKind.Group,
            "group-3fa9c2d1",
            title = "Lights",
            cards = listOf(card("a"), card("b")),
        )

    private fun section(vararg cards: HomeLayoutCard) =
        HomeLayoutSection("s", HomeSectionKind.Cards, "", true, cards.toList())

    private val layout = listOf(section(card("x"), group, card("y")))

    private fun List<HomeLayoutSection>.keys() = single().cards.map { it.id }

    @Test
    fun groupCardRoundTrips() {
        val text = json.encodeToString(HomeLayoutCard.serializer(), group)
        assertTrue(text.contains("\"kind\":\"group\""))
        assertEquals(group, json.decodeFromString(HomeLayoutCard.serializer(), text))
    }

    @Test
    fun serverGroupJsonDecodesAndPlainCardsNeedNoCards() {
        val server =
            """{"kind":"group","id":"group-3fa9c2d1","visible":true,"title":"Lights",
            "icon":"mdi:folder","color":"sky","cols":2,"rows":1,
            "cards":[{"kind":"shortcut","id":"a","visible":true},
            {"kind":"bookmark","id":"b","visible":true}]}"""
        val decoded = json.decodeFromString(HomeLayoutCard.serializer(), server)
        assertEquals(HomeCardKind.Group, decoded.kind)
        assertEquals(listOf("a", "b"), decoded.cards.map { it.id })
        val plain =
            json.decodeFromString(
                HomeLayoutCard.serializer(),
                """{"kind":"shortcut","id":"a"}""",
            )
        assertTrue(plain.cards.isEmpty())
    }

    @Test
    fun idsLookLikeTheServers() {
        assertTrue(Regex("group-[0-9a-f]{8}").matches(newGroupId()))
    }

    @Test
    fun namesAndCounts() {
        assertEquals("Lights", group.groupName)
        assertEquals("Group", group.copy(title = "  ").groupName)
        assertEquals("Group", group.copy(title = null).groupName)
        assertEquals("Empty", groupCountLabel(0))
        assertEquals("1 tile", groupCountLabel(1))
        assertEquals("3 tiles", groupCountLabel(3))
    }

    @Test
    fun lookupFindsMembers() {
        assertEquals(listOf("x", group.id, "a", "b", "y"), layout.cardsDeep().map { it.id })
        val place = layout.findCard(card("b").key)!!
        assertEquals(group.id, place.group?.id)
        assertNull(layout.findCard(group.key)!!.group)
        assertNull(layout.findCard(card("zzz").key))
    }

    @Test
    fun ungroupAndRemoveKeepEveryMember() {
        assertEquals(listOf("x", "a", "b", "y"), layout.ungroup(group.key).keys())
        assertEquals(listOf("x", "a", "b", "y"), layout.removeFromHome(group).keys())
        assertEquals(listOf("x", group.id, "y"), layout.removeFromHome(card("a")).keys())
        val dropped = layout.withoutCard(card("a").key)
        assertEquals(listOf("b"), dropped.single().cards[1].cards.map { it.id })
    }

    @Test
    fun membersMoveOutIntoAndWithinAGroup() {
        val out = layout.moveOutOfGroup(group.key, card("a").key)
        assertEquals(listOf("x", group.id, "a", "y"), out.keys())
        assertEquals(listOf("b"), out.single().cards[1].cards.map { it.id })

        val into = layout.moveIntoGroup(group.key, card("y"))
        assertEquals(listOf("x", group.id), into.keys())
        assertEquals(listOf("a", "b", "y"), into.single().cards[1].cards.map { it.id })
        // Not on Home yet.
        val fresh = layout.moveIntoGroup(group.key, card("new"))
        assertEquals(listOf("a", "b", "new"), fresh.single().cards[1].cards.map { it.id })

        val down = layout.moveMember(group.key, card("a").key, 1)
        assertEquals(listOf("b", "a"), down.single().cards[1].cards.map { it.id })
        val edge = layout.moveMember(group.key, card("a").key, -1)
        assertEquals(listOf("a", "b"), edge.single().cards[1].cards.map { it.id })
    }

    @Test
    fun groupsNeverNest() {
        val other = group.copy(id = "group-00000000", cards = emptyList())
        val nested = layout.moveIntoGroup(group.key, other)
        assertEquals(layout, nested)
        assertFalse(nested.cardsDeep().any { it.id == other.id })
    }
}
