package dev.pschmitt.alles.data

import dev.pschmitt.alles.data.db.PendingAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddedTextTest {
    @Test
    fun onlyAnAddedTaskHasText() {
        val add = PendingAction("a", Kinds.TASK_ADD, """{"text":"Buy milk"}""", null, 0)
        assertEquals("Buy milk", add.addedText)
        assertNull(add.copy(kind = Kinds.TASK_CLOSE).addedText)
        assertNull(add.copy(paramsJson = "broken").addedText)
    }
}
