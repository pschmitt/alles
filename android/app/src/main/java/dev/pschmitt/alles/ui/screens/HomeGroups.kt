package dev.pschmitt.alles.ui.screens

import dev.pschmitt.alles.net.HomeCardKind
import dev.pschmitt.alles.net.HomeLayoutCard
import dev.pschmitt.alles.net.HomeLayoutSection
import dev.pschmitt.alles.net.HomeSectionKind
import dev.pschmitt.alles.net.TileSize
import java.util.UUID

/*
 * Group tiles: a folder of tiles on Home. A group card holds its members in `cards`, one level
 * deep (a group never holds a group), and every other card appears at most once in the whole
 * layout, members included. The helpers here keep those rules for every edit.
 */

internal val HomeLayoutCard.isGroup: Boolean
    get() = kind == HomeCardKind.Group

/** "group-" and eight random lowercase hex characters, as the server and the web make them. */
internal fun newGroupId(): String =
    "group-" + UUID.randomUUID().toString().replace("-", "").take(8).lowercase()

/** The group's own name, else "Group". */
internal val HomeLayoutCard.groupName: String
    get() = title?.trim().takeUnless { it.isNullOrEmpty() } ?: "Group"

/** "Empty", "1 tile" or "N tiles". */
internal fun groupCountLabel(count: Int): String =
    when (count) {
        0 -> "Empty"
        1 -> "1 tile"
        else -> "$count tiles"
    }

/** What is inside: a group's members, else nothing. */
internal val HomeLayoutCard.members: List<HomeLayoutCard>
    get() = if (isGroup) cards else emptyList()

/** Every card of the layout, a group's members after the group (one level deep). */
internal fun List<HomeLayoutSection>.cardsDeep(): List<HomeLayoutCard> = flatMap { it.cardsDeep() }

internal fun HomeLayoutSection.cardsDeep(): List<HomeLayoutCard> = cards.flatMap {
    listOf(it) + it.members
}

/** Where a card sits: its section, its group (null for a top-level card) and the card. */
internal data class CardPlace(
    val section: HomeLayoutSection,
    val group: HomeLayoutCard?,
    val card: HomeLayoutCard,
)

internal fun List<HomeLayoutSection>.findCard(key: String): CardPlace? {
    for (section in this) {
        for (card in section.cards) {
            if (card.key == key) return CardPlace(section, null, card)
            card.members
                .firstOrNull { it.key == key }
                ?.let {
                    return CardPlace(section, card, it)
                }
        }
    }
    return null
}

/** Takes the card out wherever it is, from a section or from a group. */
internal fun List<HomeLayoutSection>.withoutCard(key: String): List<HomeLayoutSection> =
    map { section ->
        section.copy(
            cards =
                section.cards
                    .filter { it.key != key }
                    .map { card ->
                        if (card.isGroup && card.cards.any { it.key == key })
                            card.copy(cards = card.cards.filter { it.key != key })
                        else card
                    }
        )
    }

/** Applies [transform] to the card with this key, in a section or in a group. */
internal fun List<HomeLayoutSection>.mapCard(
    key: String,
    transform: (HomeLayoutCard) -> HomeLayoutCard,
): List<HomeLayoutSection> = map { section ->
    section.copy(
        cards =
            section.cards.map { card ->
                if (card.key == key) transform(card)
                else if (card.isGroup && card.cards.any { it.key == key })
                    card.copy(cards = card.cards.map { if (it.key == key) transform(it) else it })
                else card
            }
    )
}

/** The group is replaced in its section by its members, in order. */
internal fun List<HomeLayoutSection>.ungroup(groupKey: String): List<HomeLayoutSection> =
    map { section ->
        if (section.cards.none { it.key == groupKey }) section
        else
            section.copy(
                cards =
                    section.cards.flatMap { card ->
                        if (card.key == groupKey) card.members else listOf(card)
                    }
            )
    }

/** Removing a card from Home: a group gives its members back to the section, losing none. */
internal fun List<HomeLayoutSection>.removeFromHome(card: HomeLayoutCard): List<HomeLayoutSection> =
    if (card.isGroup) ungroup(card.key) else withoutCard(card.key)

/** A member leaves the group for its section, right after the group. */
internal fun List<HomeLayoutSection>.moveOutOfGroup(
    groupKey: String,
    memberKey: String,
): List<HomeLayoutSection> = map { section ->
    val group = section.cards.firstOrNull { it.key == groupKey }
    val member = group?.cards?.firstOrNull { it.key == memberKey }
    if (group == null || member == null) section
    else
        section.copy(
            cards =
                section.cards.flatMap { card ->
                    if (card.key == groupKey)
                        listOf(card.copy(cards = card.cards.filter { it.key != memberKey }), member)
                    else listOf(card)
                }
        )
}

/** A card, from a section or not on Home yet, becomes the last member of the group. */
internal fun List<HomeLayoutSection>.moveIntoGroup(
    groupKey: String,
    card: HomeLayoutCard,
): List<HomeLayoutSection> {
    if (card.isGroup || card.key == groupKey) return this
    val moved = card.copy(visible = true)
    return withoutCard(card.key).map { section ->
        if (section.cards.none { it.key == groupKey }) section
        else
            section.copy(
                cards =
                    section.cards.map {
                        if (it.key == groupKey) it.copy(cards = it.cards + moved) else it
                    }
            )
    }
}

/** A member one place up (-1) or down (+1) in its group. */
internal fun List<HomeLayoutSection>.moveMember(
    groupKey: String,
    memberKey: String,
    delta: Int,
): List<HomeLayoutSection> =
    mapCard(groupKey) { group ->
        val at = group.cards.indexOfFirst { it.key == memberKey }
        val to = (at + delta).coerceIn(0, (group.cards.size - 1).coerceAtLeast(0))
        if (at < 0 || at == to) group
        else group.copy(cards = group.cards.toMutableList().apply { add(to, removeAt(at)) })
    }

/** Without these cards, wherever they are (a group's members too). */
internal fun List<HomeLayoutCard>.withoutKeys(keys: Set<String>): List<HomeLayoutCard> =
    filter { it.key !in keys }
        .map { if (it.isGroup) it.copy(cards = it.cards.filter { c -> c.key !in keys }) else it }

/** What kind of tile a card is, for the lists that offer it. */
internal fun HomeLayoutCard.kindNote(): String =
    when (kind) {
        HomeCardKind.Overview -> "Overview"
        HomeCardKind.Bookmark -> "Bookmark"
        HomeCardKind.Shortcut -> "Home Assistant"
        HomeCardKind.Person -> "Person"
        HomeCardKind.Highlight -> "Highlight"
        HomeCardKind.Sensor -> "Sensor"
        HomeCardKind.Group -> "Group"
    }

/**
 * A group as a section for its members' sizes, as on the web: its [HomeLayoutCard.memberSize] is
 * the section's size, so members size in the folder as tiles on Home (regular, 2×2, by default).
 */
internal val HomeLayoutCard.asSection: HomeLayoutSection
    get() =
        HomeLayoutSection(
            id = key,
            kind = HomeSectionKind.Cards,
            title = groupName,
            visible = true,
            cards = cards,
            size = memberSize ?: TileSize.Regular,
        )
