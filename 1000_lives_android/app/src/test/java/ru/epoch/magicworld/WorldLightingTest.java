package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

public class WorldLightingTest {
    @Test
    public void dayAndNightHaveTheRequestedDurations() {
        assertEquals(600_000L, WorldLighting.DAY_DURATION_MS);
        assertEquals(300_000L, WorldLighting.NIGHT_DURATION_MS);
        assertEquals(900_000L, WorldLighting.CYCLE_DURATION_MS);
    }

    @Test
    public void noonIsBrightAndMidnightIsDark() {
        assertTrue(WorldLighting.daylightAtPhase(1f / 3f) > 0.98f);
        assertTrue(WorldLighting.daylightAtPhase(5f / 6f) < 0.01f);
    }

    @Test
    public void skyAndAmbientLightChangeAcrossTheCycle() {
        float[] daySky = new float[3], dayDirection = new float[3], dayLight = new float[2];
        float[] nightSky = new float[3], nightDirection = new float[3], nightLight = new float[2];
        WorldLighting.update(WorldLighting.DAY_DURATION_MS / 2, daySky, dayDirection, dayLight);
        WorldLighting.update(WorldLighting.DAY_DURATION_MS + WorldLighting.NIGHT_DURATION_MS / 2,
            nightSky, nightDirection, nightLight);
        assertTrue(daySky[0] > nightSky[0]);
        assertTrue(daySky[1] > nightSky[1]);
        assertTrue(dayLight[0] > nightLight[0]);
        assertTrue(dayLight[1] > nightLight[1]);
        assertTrue(dayDirection[1] > 0.85f);
        assertTrue(nightDirection[1] < -0.85f);
    }

    @Test
    public void sunDirectionIsNormalizedThroughoutTheCycle() {
        float[] sky = new float[3], direction = new float[3], light = new float[2];
        for (int step = 0; step < 36; step++) {
            long time = WorldLighting.CYCLE_DURATION_MS * step / 36L;
            WorldLighting.update(time, sky, direction, light);
            float length = (float)Math.sqrt(direction[0] * direction[0]
                + direction[1] * direction[1] + direction[2] * direction[2]);
            assertEquals(1f, length, 0.0001f);
            assertTrue(light[0] >= 0.14f && light[0] <= 0.55f);
            assertTrue(light[1] >= 0.005f && light[1] <= 0.42f);
        }
    }

    @Test
    public void cycleWrapsWithoutJumpingToAnInvalidRange() {
        float[] skyA = new float[3], directionA = new float[3], lightA = new float[2];
        float[] skyB = new float[3], directionB = new float[3], lightB = new float[2];
        WorldLighting.update(1000L, skyA, directionA, lightA);
        WorldLighting.update(1000L + WorldLighting.CYCLE_DURATION_MS, skyB, directionB, lightB);
        assertEquals(skyA[0], skyB[0], 0.0001f);
        assertEquals(skyA[1], skyB[1], 0.0001f);
        assertEquals(lightA[0], lightB[0], 0.0001f);
        assertEquals(lightA[1], lightB[1], 0.0001f);
    }

    @Test
    public void updateRejectsInvalidOutputBuffers() {
        try {
            WorldLighting.update(0L, new float[2], new float[3], new float[2]);
            fail("Expected invalid sky buffer to be rejected");
        } catch (IllegalArgumentException expected) {
            // Expected.
        }
    }
}
