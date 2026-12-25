package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class MapGeographyTest {
    @Test
    public void gridHeightInterpolationMatchesBothTerrainTriangles() {
        assertEquals(7.5f,
            MapGeography.interpolateGridCellHeight(0f, 10f, 20f, 30f, 0.25f, 0.25f),
            0.0001f);
        assertEquals(22.5f,
            MapGeography.interpolateGridCellHeight(0f, 10f, 20f, 30f, 0.75f, 0.75f),
            0.0001f);
        assertEquals(10f,
            MapGeography.interpolateGridCellHeight(0f, 10f, 20f, 30f, 1f, 0f),
            0.0001f);
        assertEquals(30f,
            MapGeography.interpolateGridCellHeight(0f, 10f, 20f, 30f, 1f, 1f),
            0.0001f);
    }

    @Test
    public void mapIsSquareAndKeepsACompactChunkGrid() {
        assertEquals(672f, MapGeography.MAP_WIDTH, 0.001f);
        assertEquals(MapGeography.MAP_WIDTH, MapGeography.MAP_DEPTH, 0.001f);
        assertEquals(8, MapGeography.CHUNKS_X);
        assertEquals(8, MapGeography.CHUNKS_Z);
        assertEquals(3f, MapGeography.MAP_WIDTH / MapGeography.GRID_CELLS_X, 0.001f);
        assertTrue(MapGeography.GRID_CELLS_X * MapGeography.GRID_CELLS_Z <= 51000);
    }

    @Test
    public void mainRiverDoesNotCrossItself() {
        assertEquals(0, countSelfIntersections(MapGeography.mainRiverCenterline()));
    }

    @Test
    public void tributaryDoesNotCrossItselfOrMainRiverBeforeItsMouth() {
        float[][] main = MapGeography.mainRiverCenterline();
        float[][] tributary = MapGeography.tributaryCenterline();
        assertEquals(0, countSelfIntersections(tributary));
        for (int i = 0; i < tributary.length - 1; i++) {
            assertTrue("tributary approaches the main river before its mouth",
                distanceToPolyline(tributary[i], main) > 1.8f);
        }
        float[] mouth = tributary[tributary.length - 1];
        assertTrue("tributary must meet the main river at its final point",
            distanceToPolyline(mouth, main) < 0.02f);
    }

    @Test
    public void riverProfilesDescendAndJoinAtTheSameHeight() {
        float previous = MapGeography.riverSurfaceHeight(0, 0f);
        for (int i = 1; i <= 100; i++) {
            float next = MapGeography.riverSurfaceHeight(0, i / 100f);
            assertTrue(next < previous);
            previous = next;
        }
        previous = MapGeography.riverSurfaceHeight(1, 0f);
        for (int i = 1; i <= 100; i++) {
            float next = MapGeography.riverSurfaceHeight(1, i / 100f);
            assertTrue(next < previous);
            previous = next;
        }
        assertEquals(MapGeography.riverSurfaceHeight(0, 0.6875f),
            MapGeography.riverSurfaceHeight(1, 1f), 0.0001f);
    }

    @Test
    public void riverbedFollowsTheWaterProfile() {
        float[][] river = MapGeography.mainRiverCenterline();
        for (int i = 12; i < river.length - 12; i += 12) {
            float expectedBed = MapGeography.riverSurfaceHeight(0,
                i / (float)(river.length - 1)) - MapGeography.RIVER_BED_DEPTH;
            assertEquals(expectedBed, MapGeography.terrainHeight(river[i][0], river[i][1]), 0.03f);
        }
    }

    @Test
    public void firstPersonWalkingHeightUsesWaterSurfacesInsteadOfRiverAndLakeBeds() {
        float[][] river = MapGeography.mainRiverCenterline();
        float[] riverPoint = river[river.length / 2];
        float riverSurface = MapGeography.riverSurfaceHeight(0,
            (river.length / 2f) / (river.length - 1f));
        assertEquals(riverSurface,
            MapGeography.walkingHeight(riverPoint[0], riverPoint[1]), 0.05f);

        float[][] lakes = MapGeography.lakes();
        for (int i = 0; i < lakes.length; i++) {
            assertEquals(MapGeography.lakeSurfaceHeight(i),
                MapGeography.walkingHeight(lakes[i][0], lakes[i][1]), 0.05f);
        }
    }

    @Test
    public void everyLakeHasAFlatSurfaceAndAnUnderwaterBasin() {
        float[][] lakes = MapGeography.lakes();
        for (int i = 0; i < lakes.length; i++) {
            float level = MapGeography.lakeSurfaceHeight(i);
            assertEquals(level - MapGeography.LAKE_BED_DEPTH,
                MapGeography.terrainHeight(lakes[i][0], lakes[i][1]), 0.03f);
            assertTrue(MapGeography.lakeBedHeight(i) < level);
        }
    }

    @Test
    public void lakeShorelineRisesSmoothlyAboveTheWaterline() {
        float[][] lakes = MapGeography.lakes();
        for (int i = 0; i < lakes.length; i++) {
            float level = MapGeography.lakeSurfaceHeight(i);
            float rx = lakes[i][2] * 0.94f;
            float rz = lakes[i][3] * 0.94f;
            float edge = MapGeography.terrainHeight(lakes[i][0] + rx + 0.2f, lakes[i][1]);
            float near = MapGeography.terrainHeight(lakes[i][0] + rx + 5f, lakes[i][1]);
            float far = MapGeography.terrainHeight(lakes[i][0] + rx + 20f, lakes[i][1]);
            assertTrue(edge > level + 0.3f);
            assertTrue(near > level + 0.15f);
            assertTrue(far > level - 0.5f);
        }
    }

    @Test
    public void lakesStayClearOfTheRiverNetwork() {
        for (float[] lake : MapGeography.lakes()) {
            float[] center = {lake[0], lake[1]};
            assertTrue(distanceToPolyline(center, MapGeography.mainRiverCenterline()) > lake[2] + 8f);
            assertTrue(distanceToPolyline(center, MapGeography.tributaryCenterline()) > lake[2] + 8f);
        }
    }

    @Test
    public void desertIsLargeEnoughAndHasNoGreenGroundCover() {
        int desert = 0;
        int samples = 0;
        for (int z = 0; z <= 96; z++) {
            for (int x = 0; x <= 96; x++) {
                float wx = -MapGeography.MAP_WIDTH * 0.5f
                    + MapGeography.MAP_WIDTH * x / 96f;
                float wz = -MapGeography.MAP_DEPTH * 0.5f
                    + MapGeography.MAP_DEPTH * z / 96f;
                if (MapGeography.biomeAt(wx, wz) == BiomeMap.Biome.DESERT) desert++;
                samples++;
            }
        }
        assertTrue("the desert must occupy a visible share of the expanded world",
            desert > samples / 16);
        assertTrue("the desert must remain a distinct region, not a whole continent",
            desert < samples / 4);
        assertEquals(BiomeMap.Biome.DESERT,
            MapGeography.biomeAt(-88f * MapGeography.WORLD_SCALE,
                -96f * MapGeography.WORLD_SCALE));
        assertTrue("desert must not generate grass",
            !BiomeMap.supportsGroundCover(BiomeMap.Biome.DESERT));
        assertTrue("desert must not generate flowers",
            !BiomeMap.supportsFlowers(BiomeMap.Biome.DESERT));
        assertTrue(BiomeMap.supportsGroundCover(BiomeMap.Biome.PLAINS));
        assertTrue(BiomeMap.supportsFlowers(BiomeMap.Biome.SWAMP));
    }

    @Test
    public void desertInfluenceFadesAcrossAWideNaturalTransitionBand() {
        float centerX = -88f * MapGeography.WORLD_SCALE;
        float centerZ = -96f * MapGeography.WORLD_SCALE;
        float radiusX = 86f * MapGeography.WORLD_SCALE;
        float center = MapGeography.desertInfluenceAt(centerX, centerZ);
        float innerEdge = MapGeography.desertInfluenceAt(centerX + radiusX * 0.78f, centerZ);
        float outerEdge = MapGeography.desertInfluenceAt(centerX + radiusX * 0.90f, centerZ);
        float outside = MapGeography.desertInfluenceAt(centerX + radiusX * 1.08f, centerZ);

        assertTrue(center > innerEdge);
        assertTrue(innerEdge > outerEdge);
        assertTrue(outerEdge > outside);
        assertTrue(outside >= 0f);
    }

    @Test
    public void fissureIsWideDeepAndHasAnOreBearingFloor() {
        float[] floor = MapGeography.riftPointAt(0f, 0f);
        float[] lip = MapGeography.riftPointAt(0f, MapGeography.riftHalfWidth() + 4f);
        float floorDepth = MapGeography.riftDepthAt(floor[0], floor[1]);
        float floorHeight = MapGeography.terrainHeight(floor[0], floor[1]);
        float lipHeight = MapGeography.terrainHeight(lip[0], lip[1]);
        assertTrue("the fissure should retain a strong, visible depression",
            floorDepth > 15f);
        assertTrue("the fissure should be narrower than the previous trench",
            MapGeography.riftHalfWidth() > 13f
                && MapGeography.riftHalfWidth() < 20f);
        assertTrue("the fissure floor should sit far below its rim",
            floorHeight < lipHeight - 12f);
        assertTrue("the fissure should remain long enough for several ore clusters",
            MapGeography.riftHalfLength() > 90f
                && MapGeography.riftHalfLength() < 120f);
        float[] beyond = MapGeography.riftPointAt(MapGeography.riftHalfLength() + 8f, 0f);
        assertEquals(0f, MapGeography.riftDepthAt(beyond[0], beyond[1]), 0.001f);
    }

    @Test
    public void lightningFissureHasSeveralSharpBends() {
        float a = MapGeography.riftOffsetAt(-46f * MapGeography.WORLD_SCALE);
        float b = MapGeography.riftOffsetAt(-32f * MapGeography.WORLD_SCALE);
        float c = MapGeography.riftOffsetAt(-18f * MapGeography.WORLD_SCALE);
        float d = MapGeography.riftOffsetAt(-4f * MapGeography.WORLD_SCALE);
        assertTrue(Math.abs(a - b) > 5f);
        assertTrue(Math.abs(b - c) > 5f);
        assertTrue(Math.abs(c - d) > 5f);
    }

    @Test
    public void fissureApproachAndExitFadeInSmoothRoundedRamps() {
        float halfLength = MapGeography.riftHalfLength();
        float fadeLength = MapGeography.riftEndFadeLength();
        float[] start = MapGeography.riftPointAt(-halfLength, 0f);
        float[] shallowStart = MapGeography.riftPointAt(-halfLength + fadeLength * 0.25f, 0f);
        float[] deepStart = MapGeography.riftPointAt(-halfLength + fadeLength * 0.75f, 0f);
        float[] shallowEnd = MapGeography.riftPointAt(halfLength - fadeLength * 0.25f, 0f);
        float[] end = MapGeography.riftPointAt(halfLength, 0f);

        assertEquals(0f, MapGeography.riftDepthAt(start[0], start[1]), 0.001f);
        assertEquals(0f, MapGeography.riftDepthAt(end[0], end[1]), 0.001f);
        float startShallowDepth = MapGeography.riftDepthAt(shallowStart[0], shallowStart[1]);
        float startDeepDepth = MapGeography.riftDepthAt(deepStart[0], deepStart[1]);
        float endShallowDepth = MapGeography.riftDepthAt(shallowEnd[0], shallowEnd[1]);
        assertTrue(startShallowDepth > 0.1f);
        assertTrue(startDeepDepth > startShallowDepth);
        assertTrue(endShallowDepth < startDeepDepth);
        assertTrue("end fades must cover a visible part of the fissure",
            fadeLength > halfLength * 0.25f);
    }

    @Test
    public void fissureBiomeAppearsButDoesNotDominateTheMap() {
        int canyon = 0;
        int samples = 0;
        for (int z = 0; z <= 96; z++) {
            for (int x = 0; x <= 96; x++) {
                float wx = -MapGeography.MAP_WIDTH * 0.5f
                    + MapGeography.MAP_WIDTH * x / 96f;
                float wz = -MapGeography.MAP_DEPTH * 0.5f
                    + MapGeography.MAP_DEPTH * z / 96f;
                if (MapGeography.biomeAt(wx, wz) == BiomeMap.Biome.CANYON) canyon++;
                samples++;
            }
        }
        assertTrue(canyon > 0);
        assertTrue(canyon < samples / 8);
    }



    @Test
    public void terrainHasVisibleReliefWithoutUnboundedSpikes() {
        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        for (int z = 0; z <= 48; z++) {
            for (int x = 0; x <= 48; x++) {
                float wx = -MapGeography.MAP_WIDTH * 0.5f + MapGeography.MAP_WIDTH * x / 48f;
                float wz = -MapGeography.MAP_DEPTH * 0.5f + MapGeography.MAP_DEPTH * z / 48f;
                float h = MapGeography.terrainHeight(wx, wz);
                min = Math.min(min, h);
                max = Math.max(max, h);
            }
        }
        assertTrue(max - min > 18f);
        assertTrue(max < 52f);
        assertTrue(min > -34f);
    }

    @Test
    public void squareWorldHasDenseForestsAndNoDominantEmptyBiome() {
        int forests = 0;
        int plains = 0;
        int swamps = 0;
        int mountains = 0;
        int samples = 0;
        for (int z = 0; z <= 64; z++) {
            for (int x = 0; x <= 64; x++) {
                float wx = -MapGeography.MAP_WIDTH * 0.5f + MapGeography.MAP_WIDTH * x / 64f;
                float wz = -MapGeography.MAP_DEPTH * 0.5f + MapGeography.MAP_DEPTH * z / 64f;
                BiomeMap.Biome biome = MapGeography.biomeAt(wx, wz);
                if (biome == BiomeMap.Biome.FOREST) forests++;
                if (biome == BiomeMap.Biome.PLAINS) plains++;
                if (biome == BiomeMap.Biome.SWAMP) swamps++;
                if (biome == BiomeMap.Biome.MOUNTAINS) mountains++;
                samples++;
            }
        }
        assertTrue("forests must occupy a substantial share of the square map", forests > samples / 6);
        assertTrue("there must still be open meadows", plains > samples / 14);
        assertTrue(swamps > 0);
        assertTrue(mountains > 0);
    }

    private static int countSelfIntersections(float[][] line) {
        int count = 0;
        for (int i = 0; i < line.length - 1; i++) {
            for (int j = i + 2; j < line.length - 1; j++) {
                if (segmentsProperlyIntersect(line[i], line[i + 1], line[j], line[j + 1])) count++;
            }
        }
        return count;
    }

    private static float distanceToPolyline(float[] point, float[][] line) {
        float best = Float.MAX_VALUE;
        for (int i = 0; i < line.length - 1; i++) {
            float ax = line[i][0], az = line[i][1];
            float dx = line[i + 1][0] - ax, dz = line[i + 1][1] - az;
            float length2 = dx * dx + dz * dz;
            float t = length2 <= 0.0001f ? 0f : Math.max(0f, Math.min(1f,
                ((point[0] - ax) * dx + (point[1] - az) * dz) / length2));
            float ex = point[0] - (ax + dx * t);
            float ez = point[1] - (az + dz * t);
            best = Math.min(best, (float)Math.sqrt(ex * ex + ez * ez));
        }
        return best;
    }

    private static boolean segmentsProperlyIntersect(float[] a, float[] b, float[] c, float[] d) {
        float o1 = cross(a, b, c);
        float o2 = cross(a, b, d);
        float o3 = cross(c, d, a);
        float o4 = cross(c, d, b);
        return o1 * o2 < -0.0001f && o3 * o4 < -0.0001f;
    }

    private static float cross(float[] a, float[] b, float[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }
}
