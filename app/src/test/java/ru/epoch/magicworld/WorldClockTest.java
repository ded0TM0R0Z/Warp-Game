package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class WorldClockTest {
    @Test
    public void speedChangesAreContinuousAndPauseFreezesWorldTime() {
        WorldClock clock = new WorldClock(1_000L, 0f);
        assertEquals(0L, clock.getWorldTimeMs(1_000L));
        clock.setSpeed(2f, 1_000L);
        assertEquals(2_000L, clock.getWorldTimeMs(2_000L));
        clock.setSpeed(0f, 2_000L);
        assertEquals(2_000L, clock.getWorldTimeMs(7_000L));
        clock.setSpeed(0.5f, 7_000L);
        assertEquals(3_000L, clock.getWorldTimeMs(9_000L));
    }

    @Test
    public void speedCanReachOneHundredTimes() {
        WorldClock clock = new WorldClock(0L, 0f);
        clock.setSpeed(100f, 0L);
        assertEquals(100f, clock.getSpeed(), 0.001f);
    }

    @Test
    public void speedIsClampedToSupportedRange() {
        WorldClock clock = new WorldClock(0L, 0f);
        clock.setSpeed(400f, 0L);
        assertEquals(100f, clock.getSpeed(), 0.001f);
        clock.setSpeed(-2f, 0L);
        assertEquals(WorldClock.MIN_SPEED, clock.getSpeed(), 0.001f);
    }
}
