package com.gathin.tvhome;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.Test;

/** The watch timer's plan: which limit ends first, and its steps. Plain JVM, no clock. */
public class WatchTimerTest {
    private static final long MIN = 60_000L;

    private static Calendar clock() {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta"));
        c.clear();
        return c;
    }

    private static long at(int hour, int minute) {
        Calendar c = clock();
        c.set(2026, Calendar.DECEMBER, 18, hour, minute, 0);
        return c.getTimeInMillis();
    }

    @Test public void nothingSetNothingEnds() {
        WatchTimer.Plan plan = WatchTimer.plan(at(19, 0), 0, 0, 0, 0, false, 21 * 60, 5 * 60, 0, clock());
        assertFalse(plan.active());
        assertNull(WatchTimer.nextStage(at(19, 0), plan.deadline, 5 * MIN));
    }

    @Test public void theEarliestLimitWins() {
        long now = at(19, 0);
        // A 60-minute timer, 30 minutes of a 2-hour day left, bedtime at 21.00: the day ends first.
        WatchTimer.Plan plan = WatchTimer.plan(now, now + 60 * MIN, 120, 90 * MIN, 0, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(WatchTimer.REASON_DAILY, plan.reason);
        assertEquals(now + 30 * MIN, plan.deadline);
        // Fifteen minutes more for the day: now the sitting's timer is first.
        plan = WatchTimer.plan(now, now + 40 * MIN, 120, 90 * MIN, 15 * MIN, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(WatchTimer.REASON_SESSION, plan.reason);
    }

    @Test public void bedtimeAppliesAtOnceInsideItsHoursAndAcrossMidnight() {
        assertTrue(WatchTimer.inWindow(23 * 60, 21 * 60, 5 * 60));
        assertTrue(WatchTimer.inWindow(2 * 60, 21 * 60, 5 * 60));
        assertFalse(WatchTimer.inWindow(12 * 60, 21 * 60, 5 * 60));
        long late = at(22, 10);
        WatchTimer.Plan plan = WatchTimer.plan(late, 0, 0, 0, 0, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(WatchTimer.REASON_BEDTIME, plan.reason);
        assertEquals(late, plan.deadline);
        // Put off by a parent: until then.
        plan = WatchTimer.plan(late, 0, 0, 0, 0, true, 21 * 60, 5 * 60, late + 15 * MIN, clock());
        assertEquals(late + 15 * MIN, plan.deadline);
        // Before it: at its start, today.
        plan = WatchTimer.plan(at(20, 0), 0, 0, 0, 0, true, 21 * 60, 5 * 60, 0, clock());
        assertEquals(at(21, 0), plan.deadline);
    }

    @Test public void warningThenCountdownThenOff() {
        long now = at(19, 0);
        long end = now + 20 * MIN;
        assertArrayEquals(new long[]{WatchTimer.STAGE_WARN, end - 5 * MIN}, WatchTimer.nextStage(now, end, 5 * MIN));
        assertArrayEquals(new long[]{WatchTimer.STAGE_COUNTDOWN, end - 30_000L},
                WatchTimer.nextStage(end - 5 * MIN, end, 5 * MIN));
        assertArrayEquals(new long[]{WatchTimer.STAGE_OFF, end}, WatchTimer.nextStage(end - 30_000L, end, 5 * MIN));
        // A limit already used up when the TV is turned on: off now, after the countdown card.
        assertArrayEquals(new long[]{WatchTimer.STAGE_OFF, now}, WatchTimer.nextStage(now, now, 5 * MIN));
    }

    @Test public void countdownTextAndClock() {
        assertEquals("42:10", WatchTimerSettings.countdown(42 * MIN + 10_000L));
        assertEquals("1:05:09", WatchTimerSettings.countdown(65 * MIN + 9_000L));
        assertEquals("21.00", WatchTimerActivity.clock(21 * 60));
        assertEquals("05.30", WatchTimerActivity.clock(5 * 60 + 30));
    }
}
