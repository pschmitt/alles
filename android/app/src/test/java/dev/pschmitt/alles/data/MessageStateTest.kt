package dev.pschmitt.alles.data

import dev.pschmitt.alles.data.db.MessageEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageStateTest {
    private fun message(pending: Boolean) = MessageEntity("m", "c", "user", "hi", 0, pending)

    @Test
    fun aMessageLeftBehindByAnEarlierRunIsUnsent() {
        assertTrue(message(pending = true).unsent(emptySet(), emptySet()))
    }

    @Test
    fun aMessageOnItsWayOrConfirmedIsNot() {
        assertFalse(message(pending = true).unsent(emptySet(), setOf("m")))
        assertFalse(message(pending = false).unsent(emptySet(), emptySet()))
    }

    @Test
    fun aFailureInThisRunCounts() {
        assertTrue(message(pending = false).unsent(setOf("m"), emptySet()))
    }
}
