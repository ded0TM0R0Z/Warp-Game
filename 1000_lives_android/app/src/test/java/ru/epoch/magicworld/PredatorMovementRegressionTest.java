package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class PredatorMovementRegressionTest {
    @Test public void predatorsMoveAndFaceTheirActualTravelDirection() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        assertTrue("the ecosystem should create predator packs", wildlife.predatorCount() > 0);
        float[] startX = new float[wildlife.predatorCount()];
        float[] startZ = new float[wildlife.predatorCount()];
        for (int i = 0; i < wildlife.predatorCount(); i++) {
            startX[i] = wildlife.predatorX(i);
            startZ[i] = wildlife.predatorZ(i);
        }
        wildlife.update(1_000L);
        wildlife.update(1_034L);
        boolean foundMovingPredator = false;
        for (int i = 0; i < wildlife.predatorCount(); i++) {
            float dx = wildlife.predatorX(i) - startX[i];
            float dz = wildlife.predatorZ(i) - startZ[i];
            if (dx * dx + dz * dz < 0.0001f) continue;
            assertEquals((float)Math.atan2(dz, dx), wildlife.predatorHeading(i), 0.001f);
            foundMovingPredator = true;
            break;
        }
        assertTrue("predators must not remain idle during patrol", foundMovingPredator);
    }
}
