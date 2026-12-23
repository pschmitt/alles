package dev.pschmitt.alles.data

import dev.pschmitt.alles.data.HaDirect.Outcome
import dev.pschmitt.alles.data.db.OutboxDao
import dev.pschmitt.alles.data.db.PendingAction
import dev.pschmitt.alles.net.ActionResult
import dev.pschmitt.alles.net.ApiException
import java.io.IOException
import java.net.UnknownHostException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxSenderTest {
    private class FakeOutbox : OutboxDao {
        val rows = MutableStateFlow<List<PendingAction>>(emptyList())

        fun row(id: String) = rows.value.firstOrNull { it.id == id }

        private fun edit(id: String, change: (PendingAction) -> PendingAction) =
            rows.update { list ->
                list.map { if (it.id == id) change(it) else it }
            }

        override fun observe(): Flow<List<PendingAction>> = rows

        override suspend fun all() = rows.value.filter { it.failedAt == null }

        override suspend fun add(action: PendingAction) = rows.update { it + action }

        override suspend fun remove(id: String) = rows.update { list ->
            list.filterNot { it.id == id }
        }

        override suspend fun failed(id: String, error: String?) =
            edit(id) { it.copy(attempts = it.attempts + 1, lastError = error) }

        override suspend fun setRoute(id: String, route: String?) =
            edit(id) { it.copy(route = route) }

        override suspend fun giveUp(id: String, error: String, at: Long) =
            edit(id) { it.copy(failedAt = at, lastError = error) }

        override suspend fun retry(id: String, newId: String, at: Long) =
            edit(id) { PendingAction(newId, it.kind, it.paramsJson, it.targetId, at) }

        override suspend fun clear() = rows.update { emptyList() }
    }

    private val outbox = FakeOutbox()
    private val toDirect = mutableListOf<String>()
    private val toServer = mutableListOf<String>()
    private val failures = mutableListOf<String>()
    private val now = 100_000_000L

    private fun toggle(id: String, age: Long = 0, route: String? = null) =
        PendingAction(id, Kinds.HOME_TOGGLE, "{}", id, now - age, route = route)

    private fun lock(id: String, age: Long = 0) =
        PendingAction(id, Kinds.ENTITY_CONTROL, "{}", id, now - age)

    private fun task(id: String) = PendingAction(id, Kinds.TASK_ADD, "{}", null, now)

    private fun run(
        vararg actions: PendingAction,
        server: (PendingAction) -> ActionResult = { ActionResult(it.id, "done") },
        direct: ((HaDirect.Call) -> Outcome)? = { Outcome.DONE },
    ): OutboxSender.Result = runBlocking {
        if (actions.isNotEmpty()) outbox.rows.value = actions.toList()
        val data = { id: String -> buildJsonObject { put("entity_id", id) } }
        OutboxSender(
                outbox,
                { now },
                callFor = {
                    when (it.kind) {
                        Kinds.HOME_TOGGLE -> HaDirect.Call("homeassistant", "toggle", data(it.id))
                        Kinds.ENTITY_CONTROL -> HaDirect.Call("lock", "lock", data(it.id))
                        else -> null
                    }
                },
                direct =
                    direct?.let { send ->
                        { call ->
                            toDirect +=
                                call.data.toString().substringAfter(":\"").substringBefore("\"")
                            send(call)
                        }
                    },
                server = {
                    toServer += it.id
                    server(it)
                },
                onFailed = { action, reason -> failures += "${action.id}: $reason" },
            )
            .run()
    }

    @Test
    fun homeActionsGoDirectlyAndTasksToAlles() {
        run(toggle("a"), task("b"))
        assertEquals(listOf("a"), toDirect)
        assertEquals(listOf("b"), toServer)
        assertTrue(outbox.rows.value.isEmpty())
    }

    @Test
    fun anOldActionIsLeftToAllesWhichExpiresIt() {
        run(
            toggle("old", age = OutboxSender.MAX_AGE_MS + 1),
            server = { ActionResult(it.id, "expired", "queued too long ago") },
        )
        assertTrue(toDirect.isEmpty())
        assertEquals(listOf("old: queued too long ago"), failures)
    }

    @Test
    fun aToggleWithoutAnAnswerIsNotSentAgain() {
        run(toggle("a"), direct = { Outcome.UNKNOWN })
        assertTrue(toServer.isEmpty())
        assertEquals(OutboxSender.UNCONFIRMED, outbox.row("a")?.lastError)
        run()
        assertEquals(listOf("a"), toDirect)
    }

    @Test
    fun aRepeatableCallWithoutAnAnswerGoesToAlles() {
        run(lock("a"), direct = { Outcome.UNKNOWN })
        assertEquals(listOf("a"), toServer)
        assertTrue(outbox.rows.value.isEmpty())
    }

    @Test
    fun anUnreachableHomeAssistantFallsBackToAlles() {
        run(toggle("a"), direct = { Outcome.NOT_RUN })
        assertEquals(listOf("a"), toServer)
        assertTrue(outbox.rows.value.isEmpty())
    }

    @Test
    fun aToggleCutOffInTheMiddleIsNotSentAgain() {
        run(toggle("a", route = PendingAction.ROUTE_DIRECT))
        run(toggle("b", route = PendingAction.ROUTE_DIRECT), direct = null)
        assertTrue(toDirect.isEmpty() && toServer.isEmpty())
        assertEquals(2, failures.size)
    }

    @Test
    fun onceAllesMayHaveRunItOnlyAllesIsAskedAgain() {
        run(toggle("a"), direct = { Outcome.NOT_RUN }, server = { throw IOException("reset") })
        assertEquals(PendingAction.ROUTE_SERVER, outbox.row("a")?.route)
        run()
        assertEquals(listOf("a"), toDirect)
        assertEquals(listOf("a", "a"), toServer)
    }

    @Test
    fun anActionAllesNeverGotMayGoDirectlyLater() {
        run(
            toggle("a"),
            direct = { Outcome.NOT_RUN },
            server = { throw UnknownHostException("alles") },
        )
        assertNull(outbox.row("a")?.route)
        run()
        assertEquals(listOf("a", "a"), toDirect)
        assertTrue(outbox.rows.value.isEmpty())
    }

    @Test
    fun aTaskWaitingForAllesDoesNotHoldUpTheHome() {
        val result = run(task("t"), toggle("a"), server = { throw ApiException(503, "down") })
        assertEquals(listOf("a"), toDirect)
        assertEquals(listOf("t"), outbox.rows.value.map { it.id })
        assertEquals(503, (result.error as ApiException).code)
    }

    @Test
    fun aRefusedActionIsKeptAndTheRestGoesOn() {
        run(
            task("bad"),
            task("good"),
            server = {
                if (it.id == "bad") throw ApiException(422, "no") else ActionResult(it.id, "done")
            },
        )
        assertEquals(listOf("bad"), outbox.rows.value.map { it.id })
        assertEquals("no", outbox.row("bad")?.lastError)
        assertEquals(listOf("bad", "good"), toServer)
    }

    @Test
    fun aSignedOutSessionStopsAndKeepsTheQueue() {
        val result = run(task("a"), task("b"), server = { throw ApiException(401, "") })
        assertEquals(listOf("a"), toServer)
        assertEquals(401, (result.error as ApiException).code)
        assertEquals(2, outbox.rows.value.size)
    }
}
