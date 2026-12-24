package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class WildlifeMovementRegressionTest {
    @Test public void animalsFaceTheDirectionTheyActuallyMove() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        float[] startX = new float[wildlife.count()];
        float[] startZ = new float[wildlife.count()];
        for (int i = 0; i < wildlife.count(); i++) {
            startX[i] = wildlife.x(i);
            startZ[i] = wildlife.z(i);
        }
        wildlife.update(1_000L);
        wildlife.update(1_034L);
        boolean foundMovingAnimal = false;
        for (int i = 0; i < wildlife.count(); i++) {
            float dx = wildlife.x(i) - startX[i];
            float dz = wildlife.z(i) - startZ[i];
            if (dx * dx + dz * dz < 0.0001f) continue;
            assertEquals((float)Math.atan2(dz, dx), wildlife.heading(i), 0.001f);
            foundMovingAnimal = true;
            break;
        }
        assertTrue("animals should continue moving after the fixed-step update", foundMovingAnimal);
    }

    @Test public void wildlifeFixedStepIsIndependentOfRenderCadence() {
        WildlifeSimulation thirtyFps = new WildlifeSimulation(MapGeography.SEED);
        WildlifeSimulation sixtyFps = new WildlifeSimulation(MapGeography.SEED);
        thirtyFps.update(1_000L);
        sixtyFps.update(1_000L);
        for (int frame = 1; frame <= 60; frame++) {
            thirtyFps.update(1_000L + frame * 33L);
        }
        for (int frame = 1; frame <= 120; frame++) {
            sixtyFps.update(1_000L + frame * 16L);
        }
        assertEquals(thirtyFps.count(), sixtyFps.count());
        for (int i = 0; i < Math.min(thirtyFps.count(), 12); i++) {
            assertTrue("animal speed should not depend materially on render frame rate",
                Math.abs(thirtyFps.x(i) - sixtyFps.x(i)) < 1.5f
                    && Math.abs(thirtyFps.z(i) - sixtyFps.z(i)) < 1.5f);
        }
    }
}
