package ru.epoch.magicworld;

import java.util.Arrays;

/**
 * Deterministic, simulation-free geography for the map-only prototype.
 * Coordinates are world units; X spans west/east and Z spans north/south.
 */
final class MapGeography {
    static final float MAP_WIDTH = 384f;
    static final float MAP_DEPTH = 216f;

    static final int GRID_CELLS_X = 128;
    static final int GRID_CELLS_Z = 72;
    static final int CHUNK_CELLS_X = 16;
    static final int CHUNK_CELLS_Z = 12;
    static final int CHUNKS_X = GRID_CELLS_X / CHUNK_CELLS_X;
    static final int CHUNKS_Z = GRID_CELLS_Z / CHUNK_CELLS_Z;

    static final int SEED = 20261224;
    static final float MAIN_RIVER_HALF_WIDTH = 3.7f;
    static final float TRIBUTARY_HALF_WIDTH = 2.25f;
    static final float WATER_SURFACE_HEIGHT = -1.55f;

    private static final float JOIN_T = 0.6875f;
    private static final float[][] MAIN_CONTROL = {
        {-192f, -62f}, {-100f, -122f}, {88f, 62f}, {192f, 42f}
    };
    private static final float[][] TRIBUTARY_CONTROL = new float[4][2];

    private static final float[][] LAKES = {
        {-130f, 52f, 18f, 12f},
        {137f, 76f, 15f, 12f}
    };

    // x, z, radius-x, radius-z. Boundaries are organically perturbed.
    private static final float[][] FOREST_PATCHES = {
        {-152f, -22f, 38f, 32f},
        {-100f, 65f, 36f, 25f},
        {-25f, 82f, 38f, 20f},
        {106f, 78f, 40f, 22f},
        {167f, 18f, 18f, 23f},
        {-170f, 76f, 15f, 20f},
        {-28f, -83f, 37f, 18f}
    };

    private static final float[][] SWAMP_PATCHES = {
        {115f, -18f, 20f, 13f},
        {-165f, 25f, 16f, 12f}
    };

    // x, z, radius-x, radius-z, peak height.
    private static final float[][] MOUNTAIN_PEAKS = {
        {145f, -70f, 34f, 32f, 17f},
        {-155f, 75f, 35f, 26f, 13f},
        {30f, 88f, 26f, 14f, 7f}
    };

    private static final float[][] MAIN_RIVER = buildCurve(MAIN_CONTROL, 128);
    private static final float[][] TRIBUTARY_RIVER;

    static {
        float[] mouth = bezier(MAIN_CONTROL, JOIN_T);
        TRIBUTARY_CONTROL[0] = new float[] {185f, -100f};
        TRIBUTARY_CONTROL[1] = new float[] {150f, -86f};
        TRIBUTARY_CONTROL[2] = new float[] {98f, -28f};
        TRIBUTARY_CONTROL[3] = mouth;
        TRIBUTARY_RIVER = buildCurve(TRIBUTARY_CONTROL, 48);
    }

    private MapGeography() { }

    static float[][] mainRiverCenterline() {
        return copy(MAIN_RIVER);
    }

    static float[][] tributaryCenterline() {
        return copy(TRIBUTARY_RIVER);
    }

    static float[][] lakes() {
        return copy(LAKES);
    }

    static int riverCount() {
        return 2;
    }

    static float riverHalfWidth(int riverIndex) {
        return riverIndex == 0 ? MAIN_RIVER_HALF_WIDTH : TRIBUTARY_HALF_WIDTH;
    }

    static float distanceToRiver(float x, float z) {
        float point[] = {x, z};
        return Math.min(distanceToPolyline(point, MAIN_RIVER),
            distanceToPolyline(point, TRIBUTARY_RIVER));
    }

    static float distanceToWater(float x, float z) {
        float best = distanceToRiver(x, z);
        for (float[] lake : LAKES) {
            float nx = (x - lake[0]) / lake[2];
            float nz = (z - lake[1]) / lake[3];
            float normalized = (float)Math.sqrt(nx * nx + nz * nz);
            float edge = Math.max(0f, normalized - 1f) * Math.min(lake[2], lake[3]);
            best = Math.min(best, edge);
        }
        return best;
    }

    static boolean isWater(float x, float z) {
        float mainDistance = distanceToPolyline(new float[] {x, z}, MAIN_RIVER);
        if (mainDistance <= MAIN_RIVER_HALF_WIDTH) return true;
        float tributaryDistance = distanceToPolyline(new float[] {x, z}, TRIBUTARY_RIVER);
        if (tributaryDistance <= TRIBUTARY_HALF_WIDTH) return true;
        for (float[] lake : LAKES) {
            float nx = (x - lake[0]) / (lake[2] * 0.94f);
            float nz = (z - lake[1]) / (lake[3] * 0.94f);
            if (nx * nx + nz * nz <= 1f) return true;
        }
        return false;
    }

    static boolean isForest(float x, float z) {
        return insideIrregularPatches(x, z, FOREST_PATCHES, 0.095f, 2.1f);
    }

    static boolean isSwamp(float x, float z) {
        return insideIrregularPatches(x, z, SWAMP_PATCHES, 0.13f, 3.4f);
    }

    static BiomeMap.Biome biomeAt(float x, float z) {
        float waterDistance = distanceToWater(x, z);
        if (isWater(x, z) || waterDistance < 8.5f) return BiomeMap.Biome.RIVERBANK;
        if (mountainHeight(x, z) > 8.0f) return BiomeMap.Biome.MOUNTAINS;
        if (isSwamp(x, z)) return BiomeMap.Biome.SWAMP;
        if (isForest(x, z)) return BiomeMap.Biome.FOREST;
        return BiomeMap.Biome.PLAINS;
    }

    /** Smooth terrain with broad hills, two rocky uplands and carved river valleys. */
    static float terrainHeight(float x, float z) {
        if (isWater(x, z)) return -3.15f;

        float rolling = 1.35f * valueNoise(x * 0.018f, z * 0.021f)
            + 0.62f * valueNoise(x * 0.047f + 13.2f, z * 0.052f - 7.4f);
        float hills = 4.0f * gaussian(x, z, -58f, -69f, 46f, 26f)
            + 3.8f * gaussian(x, z, -10f, 80f, 54f, 22f)
            + 2.4f * gaussian(x, z, 42f, -82f, 34f, 18f);
        float valley = 2.15f * (float)Math.exp(-distanceToRiver(x, z) / 7.5f);
        float lakeBasin = 0f;
        for (float[] lake : LAKES) {
            float dx = (x - lake[0]) / lake[2];
            float dz = (z - lake[1]) / lake[3];
            lakeBasin = Math.max(lakeBasin, 2.25f * (float)Math.exp(-0.5f * (dx * dx + dz * dz)));
        }
        float h = rolling + hills + mountainHeight(x, z) - valley - lakeBasin;
        return Math.max(-6.5f, Math.min(24f, h));
    }

    private static float mountainHeight(float x, float z) {
        float result = 0f;
        for (float[] peak : MOUNTAIN_PEAKS) {
            float dx = (x - peak[0]) / peak[2];
            float dz = (z - peak[1]) / peak[3];
            result = Math.max(result, peak[4] * (float)Math.exp(-0.5f * (dx * dx + dz * dz)));
        }
        return result;
    }

    private static float valueNoise(float x, float z) {
        int x0 = floor(x), z0 = floor(z);
        float tx = smooth(x - x0), tz = smooth(z - z0);
        float a = hash(x0, z0);
        float b = hash(x0 + 1, z0);
        float c = hash(x0, z0 + 1);
        float d = hash(x0 + 1, z0 + 1);
        float top = lerp(a, b, tx);
        float bottom = lerp(c, d, tx);
        return lerp(top, bottom, tz);
    }

    private static float hash(int x, int z) {
        int n = x * 374761393 + z * 668265263 + SEED * 1442695041;
        n = (n ^ (n >>> 13)) * 1274126177;
        n ^= n >>> 16;
        return ((n & 0x7fffffff) / 1073741824f) - 1f;
    }

    private static int floor(float value) {
        int i = (int)value;
        return value < i ? i - 1 : i;
    }

    private static float smooth(float t) {
        return t * t * (3f - 2f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float gaussian(float x, float z, float cx, float cz, float rx, float rz) {
        float dx = (x - cx) / rx;
        float dz = (z - cz) / rz;
        return (float)Math.exp(-0.5f * (dx * dx + dz * dz));
    }

    private static boolean insideIrregularPatches(float x, float z, float[][] patches,
                                                   float amplitude, float phaseOffset) {
        for (int i = 0; i < patches.length; i++) {
            float[] patch = patches[i];
            float dx = (x - patch[0]) / patch[2];
            float dz = (z - patch[1]) / patch[3];
            float angle = (float)Math.atan2(dz, dx);
            float wobble = 1f + amplitude * (
                0.56f * (float)Math.sin(angle * 3f + phaseOffset + i * 0.7f)
                + 0.29f * (float)Math.sin(angle * 5f - phaseOffset * 0.8f)
                + 0.15f * (float)Math.sin(angle * 8f + i * 1.4f));
            if (dx * dx + dz * dz <= wobble * wobble) return true;
        }
        return false;
    }

    private static float[][] buildCurve(float[][] control, int segments) {
        float[][] result = new float[segments + 1][2];
        for (int i = 0; i <= segments; i++) {
            float[] p = bezier(control, i / (float)segments);
            result[i][0] = p[0];
            result[i][1] = p[1];
        }
        return result;
    }

    private static float[] bezier(float[][] p, float t) {
        float u = 1f - t;
        float a = u * u * u;
        float b = 3f * u * u * t;
        float c = 3f * u * t * t;
        float d = t * t * t;
        return new float[] {
            a * p[0][0] + b * p[1][0] + c * p[2][0] + d * p[3][0],
            a * p[0][1] + b * p[1][1] + c * p[2][1] + d * p[3][1]
        };
    }

    private static float distanceToPolyline(float[] point, float[][] line) {
        float bestSquared = Float.MAX_VALUE;
        for (int i = 0; i < line.length - 1; i++) {
            float ax = line[i][0], az = line[i][1];
            float dx = line[i + 1][0] - ax;
            float dz = line[i + 1][1] - az;
            float lengthSquared = dx * dx + dz * dz;
            float t = lengthSquared <= 0.0001f ? 0f : Math.max(0f, Math.min(1f,
                ((point[0] - ax) * dx + (point[1] - az) * dz) / lengthSquared));
            float ex = point[0] - (ax + dx * t);
            float ez = point[1] - (az + dz * t);
            bestSquared = Math.min(bestSquared, ex * ex + ez * ez);
        }
        return (float)Math.sqrt(bestSquared);
    }

    private static float[][] copy(float[][] values) {
        float[][] result = new float[values.length][];
        for (int i = 0; i < values.length; i++) result[i] = Arrays.copyOf(values[i], values[i].length);
        return result;
    }
}
