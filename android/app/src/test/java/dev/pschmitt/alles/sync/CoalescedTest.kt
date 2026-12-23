package dev.pschmitt.alles.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoalescedTest {
    @Test
    fun aBurstRunsAtOnceAndOnceMoreAfterTheGap() = runTest {
        var runs = 0
        val refresh = Coalesced(backgroundScope, 5_000) { runs++ }
        refresh.trigger()
        runCurrent()
        assertEquals(1, runs)
        repeat(20) { refresh.trigger() }
        runCurrent()
        assertEquals(1, runs)
        advanceTimeBy(5_001)
        assertEquals(2, runs)
        advanceTimeBy(20_000)
        assertEquals(2, runs)
    }
}
