package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

public class WildlifeSimulationTest {
    @Test
    public void initialWildlifePopulationIsExpanded() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        assertTrue("the world should begin with a substantial wildlife population",
            wildlife.count() >= 48);
    }

    @Test
    public void peacefulAnimalsSpawnInSuitableLandHabitats() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        assertTrue("the map should have a useful wildlife population", wildlife.count() >= 24);
        boolean[] speciesPresent = new boolean[4];

        for (int i = 0; i < wildlife.count(); i++) {
            assertTrue("animal spawned outside a safe habitat",
                WildlifeSimulation.isSafePosition(wildlife.x(i), wildlife.z(i)));
            assertTrue(wildlife.radius(i) >= 0.52f);
            assertTrue(wildlife.radius(i) <= 0.70f);
            assertTrue(wildlife.colorIndex(i) >= 0 && wildlife.colorIndex(i) < 4);
            assertTrue(wildlife.species(i) >= 0 && wildlife.species(i) < speciesPresent.length);
            speciesPresent[wildlife.species(i)] = true;
        }
        for (boolean present : speciesPresent) {
            assertTrue("the ecosystem should include all four species", present);
        }
    }

    @Test
    public void animalsRoamAndStayOutOfUnsafeTerrain() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        float[] startX = new float[wildlife.count()];
        float[] startZ = new float[wildlife.count()];
        for (int i = 0; i < wildlife.count(); i++) {
            startX[i] = wildlife.x(i);
            startZ[i] = wildlife.z(i);
        }

        wildlife.update(1_000L);
        for (long time = 1_180L; time <= 61_000L; time += 180L) {
            wildlife.update(time);
        }

        int moved = 0;
        for (int i = 0; i < startX.length && i < wildlife.count(); i++) {
            float dx = wildlife.x(i) - startX[i];
            float dz = wildlife.z(i) - startZ[i];
            if (dx * dx + dz * dz > 1f) moved++;
            assertTrue("animal entered water, desert, a cliff or the canyon",
                WildlifeSimulation.isSafePosition(wildlife.x(i), wildlife.z(i)));
        }
        assertTrue("animals should autonomously move around the world", moved > 0);

        float[] centerX = new float[8];
        float[] centerZ = new float[8];
        int[] groupSizes = new int[8];
        for (int i = 0; i < wildlife.count(); i++) {
            int herd = wildlife.herdId(i);
            centerX[herd] += wildlife.x(i);
            centerZ[herd] += wildlife.z(i);
            groupSizes[herd]++;
        }
        for (int herd = 0; herd < groupSizes.length; herd++) {
            if (groupSizes[herd] == 0) continue;
            centerX[herd] /= groupSizes[herd];
            centerZ[herd] /= groupSizes[herd];
        }
        for (int i = 0; i < wildlife.count(); i++) {
            int herd = wildlife.herdId(i);
            float dx = wildlife.x(i) - centerX[herd];
            float dz = wildlife.z(i) - centerZ[herd];
            assertTrue("herd members should not disperse far from their group",
                dx * dx + dz * dz < 55f * 55f);
        }
    }

    @Test
    public void longRunningHerdReproducesSafelyAndPreservesParentLinks() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        int initialPopulation = wildlife.count();
        wildlife.update(1_000L);
        for (long time = 1_180L; time <= 451_000L; time += 180L) {
            wildlife.update(time);
        }

        assertTrue("food-rich mature herds should reproduce over a long simulation",
            wildlife.count() > initialPopulation);
        assertTrue("reproduction must respect the population cap",
            wildlife.count() <= WildlifeSimulation.MAX_ANIMAL_COUNT);

        int offspring = 0;
        for (int i = 0; i < wildlife.count(); i++) {
            assertTrue("surviving animal must have positive health", wildlife.health(i) > 0f);
            assertTrue("food reserve must remain finite",
                !Float.isNaN(wildlife.foodReserve(i)) && !Float.isInfinite(wildlife.foodReserve(i)));
            assertTrue("coordinates must remain finite",
                !Float.isNaN(wildlife.x(i)) && !Float.isInfinite(wildlife.x(i))
                    && !Float.isNaN(wildlife.z(i)) && !Float.isInfinite(wildlife.z(i)));
            assertTrue("animals must remain in suitable habitat",
                WildlifeSimulation.isSafePosition(wildlife.x(i), wildlife.z(i)));

            if (wildlife.motherId(i) < 0L) continue;
            offspring++;
            assertTrue("newborn identity must be unique", wildlife.id(i) != wildlife.motherId(i));
            int motherIndex = -1;
            for (int candidate = 0; candidate < wildlife.count(); candidate++) {
                if (wildlife.id(candidate) == wildlife.motherId(i)) {
                    motherIndex = candidate;
                    break;
                }
            }
            if (motherIndex >= 0) {
                assertEquals("offspring must stay in the mother's herd",
                    wildlife.herdId(motherIndex), wildlife.herdId(i));
            } else {
                assertTrue("a hunted mother may die while lineage remains recorded",
                    wildlife.motherId(i) >= 0L);
            }
            assertTrue("offspring retain a smaller body scale", wildlife.radius(i) < 0.52f);
            boolean birthRecorded = false;
            for (WorldHistoryLog.Event event : wildlife.history().snapshot()) {
                if (event.type == WorldHistoryLog.Type.WILDLIFE_BIRTH
                    && event.subjectId == wildlife.id(i)
                    && event.relatedId == wildlife.motherId(i)) {
                    birthRecorded = true;
                    break;
                }
            }
            assertTrue("every newborn should be recorded in the world chronicle", birthRecorded);
        }
        assertTrue("successful births should preserve parent links", offspring > 0);
        assertTrue("wildlife simulation time should advance", wildlife.worldTimeSeconds() > 400L);
    }

    @Test
    public void wildlifeFleesFromNearbyThreatAndRecordsTheAlarm() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        float animalX = wildlife.x(0);
        float animalZ = wildlife.z(0);
        wildlife.addThreatZone(new WorldDangerZone(77L, animalX, animalZ, 4f));
        wildlife.update(1_000L);
        wildlife.update(1_180L);

        assertEquals(WildlifeSimulation.ALERT, wildlife.state(0));
        int alertedHerdMembers = 0;
        int threatenedHerd = wildlife.herdId(0);
        for (int i = 0; i < wildlife.count(); i++) {
            if (wildlife.herdId(i) == threatenedHerd
                && wildlife.state(i) == WildlifeSimulation.ALERT) alertedHerdMembers++;
        }
        assertTrue("nearby herd members should react to the same threat", alertedHerdMembers > 1);
        for (int i = 0; i < wildlife.count(); i++) {
            assertTrue("fleeing wildlife must still avoid unsafe terrain",
                WildlifeSimulation.isSafePosition(wildlife.x(i), wildlife.z(i)));
        }
        boolean alarmRecorded = false;
        for (WorldHistoryLog.Event event : wildlife.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.DANGER_AVOIDED
                && event.subjectId == wildlife.id(0) && event.relatedId == 77L) {
                alarmRecorded = true;
            }
        }
        assertTrue("wildlife should record a detected predator threat", alarmRecorded);
    }

    @Test
    public void inactivePredatorZoneDoesNotCreateWildlifeAlarm() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        WorldDangerZone threat = new WorldDangerZone(88L, wildlife.x(0), wildlife.z(0), 5f);
        threat.setActive(false);
        wildlife.addThreatZone(threat);
        wildlife.update(1_000L);
        wildlife.update(1_180L);

        for (WorldHistoryLog.Event event : wildlife.history().snapshot()) {
            assertTrue("inactive threats must not create alarm events",
                event.type != WorldHistoryLog.Type.DANGER_AVOIDED
                    || event.relatedId != 88L);
        }
    }

    @Test
    public void animalHerdsUseStableSocialGroups() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        boolean[] groups = new boolean[8];
        for (int i = 0; i < wildlife.count(); i++) {
            assertTrue(wildlife.herdId(i) >= 0 && wildlife.herdId(i) < groups.length);
            groups[wildlife.herdId(i)] = true;
        }
        int groupCount = 0;
        for (boolean exists : groups) if (exists) groupCount++;
        assertTrue("the map should contain several separate herds", groupCount >= 4);
    }
}
