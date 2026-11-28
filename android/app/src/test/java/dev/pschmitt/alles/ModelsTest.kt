package dev.pschmitt.alles

import dev.pschmitt.alles.net.Snapshot
import dev.pschmitt.alles.net.canWrite
import dev.pschmitt.alles.net.readOnly
import dev.pschmitt.alles.net.tabInfo
import dev.pschmitt.alles.ui.components.ago
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun decodesServerSnapshot() {
        val snapshot =
            json.decodeFromString<Snapshot>(
                """
                {"user":{"username":"alice","displayName":"Alice","connectors":{"homeAssistant":true,"todoist":true,"hermes":true}},
                 "briefing":{"greeting":"Morning, Alice.","dateLabel":"Saturday, 28 November","summary":"Cloudy.","summarySource":"facts",
                   "weather":{"condition":"cloudy","temperature":4.5,"unit":"°C"},"tasksToday":3,"tasksOverdue":1,
                   "nextTask":{"id":"1","content":"Call the plumber","time":"10:30"},"people":[{"name":"Bob","home":false}],"highlights":[]},
                 "shortcuts":[{"id":"good-night","title":"Good night","icon":"moon","color":"coral","pinned":true,"users":[],
                   "action":{"kind":"script","entity_id":"script.good_night"},"state":null}],
                 "tasks":[{"id":"1","content":"Call the plumber","description":"","priority":4,"due":{"date":"2026-11-28T10:30:00","string":"today 10:30","isRecurring":false},"labels":[],"projectId":"p"}],
                 "health":{"homeAssistant":"ok","todoist":"ok","hermes":true},"futureField":1}
                """
            )
        assertEquals("Alice", snapshot.user.displayName)
        assertEquals("10:30", snapshot.briefing.nextTask?.time)
        assertTrue(snapshot.shortcuts.single().pinned)
        assertEquals(4, snapshot.tasks.single().priority)
    }

    @Test
    fun oldSnapshotsGiveEveryConnectedTabWriteAccess() {
        val snapshot =
            json.decodeFromString<Snapshot>(
                """
                {"user":{"username":"alice","displayName":"Alice","connectors":{"todoist":true}},
                 "briefing":{"greeting":"Hi","dateLabel":"Today","summary":""}}
                """
            )
        assertTrue(snapshot.canWrite("tasks"))
        assertNull(snapshot.tabInfo("home"))
        assertNull(snapshot.tabInfo("tv"))
    }

    @Test
    fun readsTabAccessFromTheServer() {
        val snapshot =
            json.decodeFromString<Snapshot>(
                """
                {"user":{"username":"alice","displayName":"Alice","connectors":{"media":true}},
                 "briefing":{"greeting":"Hi","dateLabel":"Today","summary":""},
                 "tabs":[{"id":"tv","access":"read","hidden":true}]}
                """
            )
        assertTrue(snapshot.readOnly("tv"))
        assertTrue(!snapshot.canWrite("tv"))
        assertEquals(true, snapshot.tabInfo("tv")?.hidden)
    }

    @Test
    fun formatsAges() {
        val now = System.currentTimeMillis()
        assertEquals("just now", ago(now))
        assertEquals("5 min ago", ago(now - 5 * 60_000))
        assertEquals("never", ago(null))
    }
}
