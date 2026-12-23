package dev.pschmitt.alles.data

import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HaDirectTest {
    private val toggle =
        HaDirect.Call(
            "homeassistant",
            "toggle",
            buildJsonObject { put("entity_id", "cover.garage") },
        )

    /** Sends the toggle to a server that reads the request and answers with [reply]. */
    private fun send(reply: String?): Pair<HaDirect.Outcome, Int> {
        val requests = AtomicInteger()
        ServerSocket(0).use { server ->
            thread(isDaemon = true) {
                runCatching {
                    while (true) server.accept().use { answer(it, reply, requests) }
                }
            }
            val outcome = runBlocking {
                HaDirect.send("http://127.0.0.1:${server.localPort}", "token", toggle)
            }
            return outcome to requests.get()
        }
    }

    private fun answer(socket: Socket, reply: String?, requests: AtomicInteger) {
        val reader = socket.getInputStream().bufferedReader()
        var length = 0
        while (true) {
            val line = reader.readLine() ?: return
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true))
                length = line.substringAfter(":").trim().toInt()
        }
        repeat(length) { reader.read() }
        requests.incrementAndGet()
        if (reply != null) socket.getOutputStream().write(reply.toByteArray())
    }

    private fun status(code: Int) =
        "HTTP/1.1 $code X\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"

    @Test fun aSuccessIsDone() = assertEquals(HaDirect.Outcome.DONE to 1, send(status(200)))

    @Test
    fun aRefusalDidNotRun() {
        assertEquals(HaDirect.Outcome.NOT_RUN to 1, send(status(401)))
        assertEquals(HaDirect.Outcome.NOT_RUN to 1, send(status(502)))
    }

    @Test
    fun aLostAnswerMayHaveRunAndIsNotSentAgain() =
        assertEquals(HaDirect.Outcome.UNKNOWN to 1, send(null))

    @Test
    fun anAnswerThatSettlesNothingMayHaveRun() {
        for (code in listOf(400, 500, 504)) assertEquals(
            HaDirect.Outcome.UNKNOWN to 1,
            send(status(code)),
        )
    }

    @Test
    fun repeatableServicesMatchTheServers() {
        val server = File("../../src/connectors/home_assistant.rs").readText()
        val list = server.substringAfter("REPEATABLE_SERVICES: &[&str] = &[").substringBefore("];")
        val names = Regex("\"([a-z_.]+)\"").findAll(list).map { it.groupValues[1] }.toSet()
        assertEquals(names, HaDirect.repeatableServices)
    }

    @Test
    fun anUnreachableServerDidNotRun() {
        val port = ServerSocket(0).use { it.localPort }
        val outcome = runBlocking { HaDirect.send("http://127.0.0.1:$port", "token", toggle) }
        assertEquals(HaDirect.Outcome.NOT_RUN, outcome)
    }

    @Test
    fun onlyAbsoluteCallsAreRepeatable() {
        fun call(domain: String, service: String, key: String = "entity_id") =
            HaDirect.Call(domain, service, buildJsonObject { put(key, "x") })
        assertTrue(call("lock", "lock").repeatable)
        assertTrue(call("light", "turn_on", "brightness_pct").repeatable)
        assertFalse(call("light", "turn_on", "brightness_step").repeatable)
        assertFalse(call("script", "turn_on").repeatable)
        assertFalse(call("button", "press").repeatable)
        assertFalse(toggle.repeatable)
    }
}
