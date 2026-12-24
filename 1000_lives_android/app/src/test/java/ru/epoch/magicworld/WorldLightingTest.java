package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

public class WorldLightingTest {
    @Test
    public void noonIsBrightAndMidnightIsDark() {
        assertTrue(WorldLighting.daylightAtPhase(0.25f) > 0.98f);
        assertTrue(WorldLighting.daylightAtPhase(0.75f) < 0.01f);
    }

    @Test
    public void skyAndAmbientLightChangeAcrossTheCycle() {
        float[] daySky = new float[3];
        float[] dayDirection = new float[3];
        float[] dayLight = new float[2];
        float[] nightSky = new float[3];
        float[] nightDirection = new float[3];
        float[] nightLight = new float[2];

        WorldLighting.update(WorldLighting.CYCLE_DURATION_MS / 4,
            daySky, dayDirection, dayLight);
        WorldLighting.update(WorldLighting.CYCLE_DURATION_MS * 3 / 4,
            nightSky, nightDirection, nightLight);

        assertTrue(daySky[0] > nightSky[0]);
        assertTrue(daySky[1] > nightSky[1]);
        assertTrue(dayLight[0] > nightLight[0]);
        assertTrue(dayLight[1] > nightLight[1]);
        assertTrue(dayDirection[1] >= 0.99f);
        assertTrue(nightDirection[1] < dayDirection[1]);
    }

    @Test
    public void cycleWrapsWithoutJumpingToAnInvalidRange() {
        float[] skyA = new float[3], directionA = new float[3], lightA = new float[2];
        float[] skyB = new float[3], directionB = new float[3], lightB = new float[2];

        WorldLighting.update(1000L, skyA, directionA, lightA);
        WorldLighting.update(1000L + WorldLighting.CYCLE_DURATION_MS,
            skyB, directionB, lightB);

        assertEquals(skyA[0], skyB[0], 0.0001f);
        assertEquals(skyA[1], skyB[1], 0.0001f);
        assertEquals(lightA[0], lightB[0], 0.0001f);
        assertEquals(lightA[1], lightB[1], 0.0001f);
    }
}
