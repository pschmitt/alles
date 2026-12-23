package dev.pschmitt.alles.net

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiExceptionTest {
    @Test
    fun onlyA401MeansSignedOut() {
        assertTrue(ApiException(401, "").unauthorized)
        assertFalse(ApiException(403, "").unauthorized)
    }

    @Test
    fun tellsTheServersRefusalFromAProxys() {
        val server = """{"error":"forbidden","message":"forbidden"}"""
        assertTrue(ApiException.from(403, server).refusedByServer)
        assertFalse(ApiException.from(403, "<html>Forbidden</html>").refusedByServer)
        assertFalse(ApiException.from(403, "").refusedByServer)
        assertFalse(ApiException.from(404, server).refusedByServer)
    }
}
