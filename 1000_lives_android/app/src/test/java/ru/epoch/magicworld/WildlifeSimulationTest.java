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
        for (int i = 0; i < wildlife.count(); i++) {
            float dx = wildlife.x(i) - startX[i];
            float dz = wildlife.z(i) - startZ[i];
            if (dx * dx + dz * dz > 1f) moved++;
            assertTrue("animal entered water, desert, a cliff or the canyon",
                WildlifeSimulation.isSafePosition(wildlife.x(i), wildlife.z(i)));
        }
        assertTrue("animals should autonomously move around the world", moved > 0);
    }

    @Test
    public void wellFedMatureHerdsCanProduceOffspring() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        int initialPopulation = wildlife.count();
        wildlife.update(1_000L);
        for (long time = 1_180L; time <= 901_000L; time += 180L) {
            wildlife.update(time);
        }
        assertTrue("food-rich mature herds should reproduce over a long simulation",
            wildlife.count() > initialPopulation);
        assertTrue("reproduction must respect the population cap",
            wildlife.count() <= WildlifeSimulation.MAX_ANIMAL_COUNT);
    }

    @Test
    public void newbornsKeepTheirHerdAndMotherLink() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        wildlife.update(1_000L);
        for (long time = 1_180L; time <= 901_000L; time += 180L) {
            wildlife.update(time);
        }

        int newborns = 0;
        for (int i = 0; i < wildlife.count(); i++) {
            if (wildlife.motherId(i) < 0L) continue;
            newborns++;
            assertTrue("newborn identity must be unique", wildlife.id(i) != wildlife.motherId(i));
            int motherIndex = -1;
            for (int candidate = 0; candidate < wildlife.count(); candidate++) {
                if (wildlife.id(candidate) == wildlife.motherId(i)) {
                    motherIndex = candidate;
                    break;
                }
            }
            assertTrue("living mother should remain addressable", motherIndex >= 0);
            assertEquals("offspring must stay in the mother's herd",
                wildlife.herdId(motherIndex), wildlife.herdId(i));
            assertTrue("offspring retain a smaller body scale", wildlife.radius(i) < 0.52f);
        }
        assertTrue("successful births should preserve parent links", newborns > 0);
    }

    @Test
    public void longRunningWildlifeRemainsFiniteAndWithinPopulationCap() {
        WildlifeSimulation wildlife = new WildlifeSimulation(MapGeography.SEED);
        wildlife.update(1_000L);
        for (long time = 1_180L; time <= 901_000L; time += 180L) {
            wildlife.update(time);
        }

        assertTrue("wildlife population must stay within its fixed memory budget",
            wildlife.count() <= WildlifeSimulation.MAX_ANIMAL_COUNT);
        for (int i = 0; i < wildlife.count(); i++) {
            assertTrue("surviving animal must have positive health", wildlife.health(i) > 0f);
            assertTrue("surviving animal must have finite food reserve",
                !Float.isNaN(wildlife.foodReserve(i)) && !Float.isInfinite(wildlife.foodReserve(i)));
            assertTrue("surviving animal must have finite coordinates",
                !Float.isNaN(wildlife.x(i)) && !Float.isInfinite(wildlife.x(i))
                    && !Float.isNaN(wildlife.z(i)) && !Float.isInfinite(wildlife.z(i)));
            assertTrue("survivors must remain in suitable habitat",
                WildlifeSimulation.isSafePosition(wildlife.x(i), wildlife.z(i)));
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
