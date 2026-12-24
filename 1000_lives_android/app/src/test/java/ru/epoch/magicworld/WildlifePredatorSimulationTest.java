package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WildlifePredatorSimulationTest {
    @Test public void predatorPacksSpawnOnSafeTerrainAndRemainFinite() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        assertEquals(8, wildlife.predatorCount());
        int[] packSizes = new int[4];
        for (int i = 0; i < wildlife.predatorCount(); i++) {
            assertTrue(WildlifeSimulation.isSafePosition(
                wildlife.predatorX(i), wildlife.predatorZ(i)));
            assertTrue(wildlife.predatorRadius(i) >= 0.82f);
            assertTrue(wildlife.predatorRadius(i) <= 0.98f);
            assertTrue(wildlife.predatorHunger(i) >= 0f);
            assertTrue(wildlife.predatorHunger(i) <= 100f);
            packSizes[wildlife.predatorPackId(i)]++;
        }
        for (int size : packSizes) assertEquals(2, size);

        wildlife.update(1_000L);
        wildlife.update(1_180L);
        boolean hunting = false;
        for (int i = 0; i < wildlife.predatorCount(); i++) {
            if (wildlife.predatorIsHunting(i)) hunting = true;
        }
        assertTrue("hungry predators should acquire nearby prey targets", hunting);
        for (long time = 1_360L; time <= 61_000L; time += 180L) {
            wildlife.update(time);
        }
        for (int i = 0; i < wildlife.predatorCount(); i++) {
            assertTrue("predators must avoid unsafe terrain",
                WildlifeSimulation.isSafePosition(
                    wildlife.predatorX(i), wildlife.predatorZ(i)));
            assertFalse(Float.isNaN(wildlife.predatorX(i)));
            assertFalse(Float.isInfinite(wildlife.predatorZ(i)));
        }
    }

    @Test public void predatorPresenceTriggersPreyAlarmResponse() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        wildlife.update(1_000L);
        wildlife.update(1_180L);
        boolean alerted = false;
        for (int i = 0; i < wildlife.count(); i++) {
            if (wildlife.state(i) == WildlifeSimulation.ALERT) {
                alerted = true;
                break;
            }
        }
        assertTrue("prey should detect nearby moving predator threat zones", alerted);
    }

    @Test public void successfulHuntRemovesPreyAndRecordsPredation() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        long preyId = wildlife.id(0);
        long predatorId = wildlife.predatorId(0);
        assertTrue(wildlife.killByPredator(preyId, predatorId));
        assertFalse(wildlife.isPreyAlive(preyId));
        boolean predationRecorded = false;
        boolean preyDeathRecorded = false;
        for (WorldHistoryLog.Event event : wildlife.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.PREDATION
                && event.subjectId == predatorId && event.relatedId == preyId) {
                predationRecorded = true;
            }
            if (event.type == WorldHistoryLog.Type.WILDLIFE_DEATH
                && event.subjectId == preyId && event.relatedId == predatorId) {
                preyDeathRecorded = true;
            }
        }
        assertTrue("the food chain event should be recorded", predationRecorded);
        assertTrue("the prey death should identify its predator", preyDeathRecorded);
        assertFalse("a second predator cannot kill an already dead animal",
            wildlife.killByPredator(preyId, predatorId + 1L));
    }
}
