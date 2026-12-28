package com.mileflow.pro

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ShiftLogTest {

    private val rows = mutableMapOf<Long, MileageLogEntity>()
    private var failNext = false

    // Mirrors Room: id 0 gets a new id, an existing id is replaced.
    private val log = ShiftLog(PlatformTag.LYFT, startedAtMillis = 1_000L) { entity ->
        if (failNext) {
            failNext = false
            throw IOException("disk full")
        }
        val id = if (entity.id == 0L) rows.size + 1L else entity.id
        rows[id] = entity.copy(id = id)
        id
    }

    @Test
    fun checkpointsAtFirstLoggableDistanceThenEveryTenthMile() {
        assertFalse(log.checkpointDue(0.005))
        assertTrue(log.checkpointDue(0.02))
        assertFalse(log.checkpointDue(0.1))
        assertTrue(log.checkpointDue(0.13))
    }

    @Test
    fun repeatedSavesUpdateOneRow() = runBlocking {
        log.save(0.02)
        log.save(0.13)
        log.save(0.2)

        assertEquals(1, rows.size)
        assertEquals(0.2, rows.values.single().miles, 0.0001)
        assertEquals(1_000L, rows.values.single().timestamp)
    }

    @Test
    fun lateCheckpointDoesNotOverwriteFinalTotal() = runBlocking {
        log.save(0.5)
        log.save(0.4)

        assertEquals(0.5, rows.values.single().miles, 0.0001)
    }

    @Test
    fun saveCanBeRetriedAfterFailure() = runBlocking {
        failNext = true
        assertTrue(runCatching { log.save(0.3) }.isFailure)
        log.save(0.3)

        assertEquals(0.3, rows.values.single().miles, 0.0001)
    }
}
