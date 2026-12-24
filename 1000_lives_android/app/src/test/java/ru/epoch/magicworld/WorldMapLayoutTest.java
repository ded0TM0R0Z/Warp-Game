package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertTrue;

public class WorldMapLayoutTest {
    @Test
    public void mapCoordinatesRoundTrip() {
        float x = WorldMapLayout.worldXFromPixel(420f);
        float z = WorldMapLayout.worldZFromPixel(310f);
        assertTrue(Math.abs(WorldMapLayout.pixelXFromWorld(x) - 420f) < 0.001f);
        assertTrue(Math.abs(WorldMapLayout.pixelYFromWorld(z) - 310f) < 0.001f);
    }

    @Test
    public void geographyHasMultipleWindingWaterwaysAndTwoLakes() {
        assertTrue(WorldMapLayout.waterLineCount() >= 3);
        assertTrue(WorldMapLayout.isWaterPixel(405f, 151f));
        assertTrue(WorldMapLayout.isWaterPixel(693f, 426f));
        assertTrue(WorldMapLayout.isWaterWorld(
            WorldMapLayout.worldXFromPixel(520f), WorldMapLayout.worldZFromPixel(365f)));
        assertTrue(!WorldMapLayout.isWaterWorld(
            WorldMapLayout.worldXFromPixel(520f), WorldMapLayout.worldZFromPixel(430f)));
    }

    @Test
    public void forestsRemainSeparatedPatches() {
        assertTrue(WorldMapLayout.forestPatchCount() >= 7);
        assertTrue(WorldMapLayout.isForestWorld(
            WorldMapLayout.worldXFromPixel(206f), WorldMapLayout.worldZFromPixel(36f)));
        assertTrue(WorldMapLayout.isForestWorld(
            WorldMapLayout.worldXFromPixel(950f), WorldMapLayout.worldZFromPixel(318f)));
        assertTrue(!WorldMapLayout.isForestWorld(0f, 0f));
    }

    @Test
    public void berryAndOreRegionsAreNotEverywhere() {
        assertTrue(WorldMapLayout.isBerryFieldWorld(
            WorldMapLayout.worldXFromPixel(447f), WorldMapLayout.worldZFromPixel(421f)));
        assertTrue(!WorldMapLayout.isBerryFieldWorld(0f, 0f));
        assertTrue(WorldMapLayout.isMountainWorld(
            WorldMapLayout.worldXFromPixel(900f), WorldMapLayout.worldZFromPixel(80f)));
        assertTrue(!WorldMapLayout.isMountainWorld(0f, 0f));
    }

    @Test
    public void waterAccessPointsAreOnBanksAndInsideMapBounds() {
        float[] x = new float[180];
        float[] z = new float[180];
        boolean[] valid = new boolean[180];
        int count = WorldMapLayout.fillWaterSpots(x, z, valid);
        assertTrue(count >= 30);
        for (int i = 0; i < count; i++) {
            assertTrue(valid[i]);
            assertTrue(WorldMapLayout.withinWorld(x[i], z[i]));
            assertTrue(!WorldMapLayout.isWaterWorld(x[i], z[i]));
        }
    }

    @Test
    public void mountainTerrainRisesClearlyAboveThePlains() {
        float mountain = WorldMapLayout.terrainHeight(
            WorldMapLayout.worldXFromPixel(814f), WorldMapLayout.worldZFromPixel(13f));
        float plain = WorldMapLayout.terrainHeight(
            WorldMapLayout.worldXFromPixel(500f), WorldMapLayout.worldZFromPixel(320f));
        assertTrue(mountain > plain + 12f);
    }

    @Test
    public void riverbedIsLowerThanItsDryBank() {
        float water = WorldMapLayout.terrainHeight(
            WorldMapLayout.worldXFromPixel(520f), WorldMapLayout.worldZFromPixel(365f));
        float bank = WorldMapLayout.terrainHeight(
            WorldMapLayout.worldXFromPixel(520f), WorldMapLayout.worldZFromPixel(380f));
        assertTrue(bank > water + 0.4f);
    }
}
