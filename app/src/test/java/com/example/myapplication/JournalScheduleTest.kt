package com.example.myapplication

import com.example.myapplication.journal.JournalSchedule
import org.junit.Assert.*
import org.junit.Test

class JournalScheduleTest {
    @Test fun recordsAtTenSecondIntervalsFromConnection() {
        val schedule = JournalSchedule(100L)
        assertFalse(schedule.isDue(100L))
        assertFalse(schedule.isDue(10099L))
        assertTrue(schedule.isDue(10100L))
        assertFalse(schedule.isDue(10100L))
        assertFalse(schedule.isDue(20099L))
        assertTrue(schedule.isDue(20100L))
    }
    @Test fun lateTickDoesNotDriftOrCreateAFakeBacklog() {
        val schedule = JournalSchedule(0)
        assertTrue(schedule.isDue(35000))
        assertFalse(schedule.isDue(35001))
        assertFalse(schedule.isDue(39999))
        assertTrue(schedule.isDue(40000))
    }
    @Test fun eachNewConnectionHasItsOwnTimeline() {
        val first = JournalSchedule(0)
        assertTrue(first.isDue(10000))
        val second = JournalSchedule(13000)
        assertFalse(second.isDue(20000))
        assertTrue(second.isDue(23000))
    }
    @Test fun oneHourProduces360Rows() {
        val schedule = JournalSchedule(0)
        assertEquals(360, (0L..3600000L step 250L).count { schedule.isDue(it) })
    }
}
