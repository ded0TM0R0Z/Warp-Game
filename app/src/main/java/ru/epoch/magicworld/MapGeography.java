package ru.epoch.magicworld;

import java.util.Arrays;

/** Deterministic map geography with continuous terrain, river profiles and lake basins. */
final class MapGeography {
    static final float MAP_WIDTH = 672f;
    static final float MAP_DEPTH = 672f;

    static final int GRID_CELLS_X = 224;
    static final int GRID_CELLS_Z = 224;
    static final int CHUNK_CELLS_X = 28;
    static final int CHUNK_CELLS_Z = 28;
    static final int CHUNKS_X = GRID_CELLS_X / CHUNK_CELLS_X;
    static final int CHUNKS_Z = GRID_CELLS_Z / CHUNK_CELLS_Z;

    static final int SEED = 20261224;
    static final float WORLD_SCALE = MAP_WIDTH / 384f;
    static final float MAIN_RIVER_HALF_WIDTH = 3.7f;
    static final float TRIBUTARY_HALF_WIDTH = 2.25f;
    static final float WATER_SURFACE_HEIGHT = -1.55f;
    static final float RIVER_BED_DEPTH = 1.65f;
    static final float LAKE_BED_DEPTH = 2.0f;
    private static final float RIVER_VALLEY_RADIUS = 36f;
    private static final float LAKE_SHORE_WIDTH = 24f;
    private static final float[][] DESERT_PATCHES = scaledFeatures(new float[][] {
        {-88f, -96f, 86f, 66f}
    });

    // A shorter, narrower fissure with a broken lightning-like centerline.
    private static final float RIFT_CENTER_X = -92f * WORLD_SCALE;
    private static final float RIFT_CENTER_Z = 132f * WORLD_SCALE;
    private static final float RIFT_HALF_LENGTH = 60f * WORLD_SCALE;
    private static final float RIFT_HALF_WIDTH = 9.2f * WORLD_SCALE;
    private static final float RIFT_FLOOR_HALF_WIDTH = 4.2f * WORLD_SCALE;
    private static final float RIFT_DEPTH = 17.5f;
    private static final float RIFT_END_FADE = 21f * WORLD_SCALE;
    private static final float RIFT_COS = 0.913f;
    private static final float RIFT_SIN = -0.408f;

    // Local (along, sideways) points form a series of sharp bends rather than a straight trench.
    private static final float[][] RIFT_CENTERLINE = scaledFeatures(new float[][] {
        {-60f, -0.5f},
        {-46f, 4.1f},
        {-32f, -4.5f},
        {-18f, 4.8f},
        {-4f, -5.0f},
        {10f, 4.4f},
        {25f, -4.2f},
        {41f, 3.5f},
        {60f, -0.8f}
    });

    private static final float JOIN_T = 0.6875f;
    private static final float[][] MAIN_CONTROL = {
        {-192f * WORLD_SCALE, -62f * WORLD_SCALE},
        {-100f * WORLD_SCALE, -122f * WORLD_SCALE},
        {88f * WORLD_SCALE, 62f * WORLD_SCALE},
        {192f * WORLD_SCALE, 42f * WORLD_SCALE}
    };
    private static final float[][] TRIBUTARY_CONTROL = new float[4][2];

    // x, z, radius-x, radius-z, water height. Each lake has a level surface of its own.
    private static final float[][] LAKES = scaledFeatures(new float[][] {
        {-130f, 52f, 25f, 18f, 8.0f},
        {137f, 76f, 22f, 17f, 5.5f}
    });

    // Overlapping irregular forest regions prevent empty bands across the square map.
    private static final float[][] FOREST_PATCHES = scaledFeatures(new float[][] {
        {-152f, -22f, 48f, 41f},
        {-100f, 65f, 46f, 34f},
        {-25f, 82f, 48f, 29f},
        {106f, 78f, 52f, 34f},
        {167f, 18f, 27f, 34f},
        {-170f, 76f, 25f, 29f},
        {-28f, -83f, 49f, 31f},
        {65f, -62f, 39f, 34f},
        {0f, -4f, 43f, 30f},
        {140f, -100f, 31f, 28f},
        {-118f, -100f, 31f, 24f},
        {177f, 100f, 27f, 25f},
        {-180f, -180f, 42f, 38f},
        {-70f, -185f, 42f, 34f},
        {55f, -185f, 45f, 36f},
        {175f, -175f, 42f, 36f},
        {-205f, -60f, 38f, 34f},
        {205f, -55f, 38f, 34f},
        {-180f, 165f, 40f, 37f},
        {-70f, 175f, 42f, 34f},
        {60f, 180f, 46f, 37f},
        {185f, 180f, 42f, 35f},
        {-5f, 145f, 37f, 30f}
    });

    private static final float[][] SWAMP_PATCHES = scaledFeatures(new float[][] {
        {115f, -18f, 24f, 17f},
        {-165f, 25f, 20f, 15f},
        {18f, -45f, 18f, 15f},
        {-120f, 170f, 22f, 17f},
        {130f, -180f, 20f, 16f}
    });

    // x, z, radius-x, radius-z, peak height.
    private static final float[][] MOUNTAIN_PEAKS = scaledFeatures(new float[][] {
        {145f, -70f, 38f, 34f, 31f},
        {-155f, 75f, 39f, 30f, 26f},
        {30f, 88f, 31f, 20f, 18f},
        {-55f, -10f, 31f, 35f, 22f},
        {112f, 10f, 29f, 32f, 18f},
        {175f, 100f, 27f, 26f, 16f},
        {-145f, -190f, 42f, 37f, 24f},
        {45f, -205f, 36f, 32f, 20f},
        {-40f, 190f, 43f, 35f, 25f},
        {200f, 195f, 40f, 33f, 22f}
    });

    private static final float[][] MAIN_RIVER = buildCurve(MAIN_CONTROL, 160);
    private static final float[][] TRIBUTARY_RIVER;

    static {
        float[] mouth = bezier(MAIN_CONTROL, JOIN_T);
        TRIBUTARY_CONTROL[0] = new float[] {185f * WORLD_SCALE, -100f * WORLD_SCALE};
        TRIBUTARY_CONTROL[1] = new float[] {150f * WORLD_SCALE, -86f * WORLD_SCALE};
        TRIBUTARY_CONTROL[2] = new float[] {98f * WORLD_SCALE, -28f * WORLD_SCALE};
        TRIBUTARY_CONTROL[3] = mouth;
        TRIBUTARY_RIVER = buildCurve(TRIBUTARY_CONTROL, 64);
    }

    private MapGeography() { }

    static float[][] mainRiverCenterline() { return copy(MAIN_RIVER); }
    static float[][] tributaryCenterline() { return copy(TRIBUTARY_RIVER); }
    static float[][] lakes() { return copy(LAKES); }
    static int riverCount() { return 2; }

    static float lakeSurfaceHeight(int lakeIndex) {
        return LAKES[lakeIndex][4];
    }

    static float lakeBedHeight(int lakeIndex) {
        return lakeSurfaceHeight(lakeIndex) - LAKE_BED_DEPTH;
    }

    static float riverHalfWidth(int riverIndex) {
        return riverIndex == 0 ? MAIN_RIVER_HALF_WIDTH : TRIBUTARY_HALF_WIDTH;
    }

    static float riverSurfaceHeight(int riverIndex, float t) {
        float progress = clamp(t, 0f, 1f);
        if (riverIndex == 0) return 6.5f - 11.5f * progress;
        float mouthHeight = 6.5f - 11.5f * JOIN_T;
        return mouthHeight + 6.0f * (1f - progress);
    }

    static float distanceToRiver(float x, float z) {
        long main = projectToPolyline(x, z, MAIN_RIVER);
        long tributary = projectToPolyline(x, z, TRIBUTARY_RIVER);
        return Math.min(projectedDistance(main), projectedDistance(tributary));
    }

    static float distanceToWater(float x, float z) {
        long main = projectToPolyline(x, z, MAIN_RIVER);
        long tributary = projectToPolyline(x, z, TRIBUTARY_RIVER);
        float best = Math.min(
            Math.max(0f, projectedDistance(main) - MAIN_RIVER_HALF_WIDTH),
            Math.max(0f, projectedDistance(tributary) - TRIBUTARY_HALF_WIDTH)
        );
        for (int i = 0; i < LAKES.length; i++) {
            best = Math.min(best, Math.max(0f, lakeEdgeDistance(x, z, i)));
        }
        return best;
    }

    static boolean isWater(float x, float z) {
        long main = projectToPolyline(x, z, MAIN_RIVER);
        if (projectedDistance(main) <= MAIN_RIVER_HALF_WIDTH) return true;
        long tributary = projectToPolyline(x, z, TRIBUTARY_RIVER);
        if (projectedDistance(tributary) <= TRIBUTARY_HALF_WIDTH) return true;
        for (int i = 0; i < LAKES.length; i++) {
            if (lakeEdgeDistance(x, z, i) <= 0f) return true;
        }
        return false;
    }

    static boolean isForest(float x, float z) {
        return insideIrregularPatches(x, z, FOREST_PATCHES, 0.105f, 2.1f);
    }

    static boolean isSwamp(float x, float z) {
        return insideIrregularPatches(x, z, SWAMP_PATCHES, 0.13f, 3.4f);
    }

    static boolean isDesert(float x, float z) {
        return desertInfluence(x, z) > 0.22f;
    }

    static float desertInfluenceAt(float x, float z) {
        return desertInfluence(x, z);
    }

    static float riftDepthAt(float x, float z) {
        float dx = x - RIFT_CENTER_X;
        float dz = z - RIFT_CENTER_Z;
        float along = dx * RIFT_COS + dz * RIFT_SIN;
        float across = -dx * RIFT_SIN + dz * RIFT_COS;

        float bestSquared = Float.MAX_VALUE;
        float bestAlong = 0f;
        for (int i = 0; i < RIFT_CENTERLINE.length - 1; i++) {
            float[] a = RIFT_CENTERLINE[i];
            float[] b = RIFT_CENTERLINE[i + 1];
            float sx = b[0] - a[0];
            float sz = b[1] - a[1];
            float lengthSquared = sx * sx + sz * sz;
            float t = lengthSquared <= 0.0001f ? 0f : clamp(
                ((along - a[0]) * sx + (across - a[1]) * sz) / lengthSquared, 0f, 1f);
            float px = a[0] + sx * t;
            float pz = a[1] + sz * t;
            float ex = along - px;
            float ez = across - pz;
            float squared = ex * ex + ez * ez;
            if (squared < bestSquared) {
                bestSquared = squared;
                bestAlong = lerp(a[0], b[0], t);
            }
        }

        float alongStart = RIFT_CENTERLINE[0][0];
        float alongEnd = RIFT_CENTERLINE[RIFT_CENTERLINE.length - 1][0];
        float startFade = smoother(clamp(
            (bestAlong - alongStart) / RIFT_END_FADE, 0f, 1f));
        float endFade = smoother(clamp(
            (alongEnd - bestAlong) / RIFT_END_FADE, 0f, 1f));
        float endFadeCombined = Math.min(startFade, endFade);

        float endWidthFade = 0.08f + 0.92f * endFadeCombined;
        float widthVariation = 0.94f
            + 0.045f * (float)Math.sin(bestAlong / (17f * WORLD_SCALE));
        float outerWidth = RIFT_HALF_WIDTH * widthVariation * endWidthFade;
        float floorWidth = RIFT_FLOOR_HALF_WIDTH
            * (0.92f + 0.06f * (float)Math.cos(bestAlong / (13f * WORLD_SCALE)))
            * endWidthFade;
        float distance = (float)Math.sqrt(bestSquared);
        float slopeT = clamp(
            (distance - floorWidth) / Math.max(1f, outerWidth - floorWidth), 0f, 1f);
        float crossSection = 1f - smooth(slopeT);
        return RIFT_DEPTH * crossSection * endFadeCombined;
    }

    static float riftOffsetAt(float along) {
        for (int i = 0; i < RIFT_CENTERLINE.length - 1; i++) {
            float[] a = RIFT_CENTERLINE[i];
            float[] b = RIFT_CENTERLINE[i + 1];
            if (along <= b[0]) {
                float t = clamp((along - a[0]) / Math.max(0.001f, b[0] - a[0]), 0f, 1f);
                return lerp(a[1], b[1], t);
            }
        }
        return RIFT_CENTERLINE[RIFT_CENTERLINE.length - 1][1];
    }

    static float[] riftPointAt(float along, float across) {
        float[] a = RIFT_CENTERLINE[0];
        float[] b = RIFT_CENTERLINE[RIFT_CENTERLINE.length - 1];
        int segment = RIFT_CENTERLINE.length - 2;
        for (int i = 0; i < RIFT_CENTERLINE.length - 1; i++) {
            if (along <= RIFT_CENTERLINE[i + 1][0]) {
                segment = i;
                break;
            }
        }
        a = RIFT_CENTERLINE[segment];
        b = RIFT_CENTERLINE[segment + 1];
        float t = clamp((along - a[0]) / Math.max(0.001f, b[0] - a[0]), 0f, 1f);
        float localZ = lerp(a[1], b[1], t);
        float sx = b[0] - a[0];
        float sz = b[1] - a[1];
        float length = Math.max(0.001f, (float)Math.sqrt(sx * sx + sz * sz));
        float normalX = -sz / length;
        float normalZ = sx / length;
        float localX = along + normalX * across;
        localZ += normalZ * across;

        return new float[] {
            RIFT_CENTER_X + localX * RIFT_COS - localZ * RIFT_SIN,
            RIFT_CENTER_Z + localX * RIFT_SIN + localZ * RIFT_COS
        };
    }

    static float riftHalfLength() { return RIFT_HALF_LENGTH; }
    static float riftHalfWidth() { return RIFT_HALF_WIDTH; }
    static float riftFloorHalfWidth() { return RIFT_FLOOR_HALF_WIDTH; }
    static float riftEndFadeLength() { return RIFT_END_FADE; }
    static float riftDepth() { return RIFT_DEPTH; }

    static BiomeMap.Biome biomeAt(float x, float z) {
        return biomeAt(x, z, true);
    }

    static BiomeMap.Biome biomeWithoutDesertAt(float x, float z) {
        return biomeAt(x, z, false);
    }

    private static BiomeMap.Biome biomeAt(float x, float z, boolean includeDesert) {
        long main = projectToPolyline(x, z, MAIN_RIVER);
        long tributary = projectToPolyline(x, z, TRIBUTARY_RIVER);
        float waterDistance = Math.min(
            Math.max(0f, projectedDistance(main) - MAIN_RIVER_HALF_WIDTH),
            Math.max(0f, projectedDistance(tributary) - TRIBUTARY_HALF_WIDTH)
        );
        for (int i = 0; i < LAKES.length; i++) {
            waterDistance = Math.min(waterDistance,
                Math.max(0f, lakeEdgeDistance(x, z, i)));
        }
        if (waterDistance < 8.5f) return BiomeMap.Biome.RIVERBANK;
        if (riftDepthAt(x, z) > 0.75f) return BiomeMap.Biome.CANYON;
        if (mountainHeight(x, z) > 10.0f) return BiomeMap.Biome.MOUNTAINS;
        if (includeDesert && isDesert(x, z)) return BiomeMap.Biome.DESERT;
        if (isSwamp(x, z)) return BiomeMap.Biome.SWAMP;
        if (isForest(x, z)) return BiomeMap.Biome.FOREST;
        return BiomeMap.Biome.PLAINS;
    }

    /**
     * Riverbeds follow their longitudinal water profiles. Lakes have individual flat
     * water levels and a smooth surrounding bowl and shoreline cut into the same terrain.
     */
    static float terrainHeight(float x, float z) {
        long main = projectToPolyline(x, z, MAIN_RIVER);
        long tributary = projectToPolyline(x, z, TRIBUTARY_RIVER);
        float mainDistance = projectedDistance(main);
        float tributaryDistance = projectedDistance(tributary);

        if (mainDistance <= MAIN_RIVER_HALF_WIDTH) {
            return riverSurfaceHeight(0, projectedT(main)) - RIVER_BED_DEPTH;
        }
        if (tributaryDistance <= TRIBUTARY_HALF_WIDTH) {
            return riverSurfaceHeight(1, projectedT(tributary)) - RIVER_BED_DEPTH;
        }

        for (int i = 0; i < LAKES.length; i++) {
            if (lakeEdgeDistance(x, z, i) <= 0f) return lakeBedHeight(i);
        }

        float height = baseTerrainHeight(x, z);
        float nearestDistance;
        float riverLevel;
        float riverWidth;
        if (mainDistance <= tributaryDistance) {
            nearestDistance = mainDistance;
            riverLevel = riverSurfaceHeight(0, projectedT(main));
            riverWidth = MAIN_RIVER_HALF_WIDTH;
        } else {
            nearestDistance = tributaryDistance;
            riverLevel = riverSurfaceHeight(1, projectedT(tributary));
            riverWidth = TRIBUTARY_HALF_WIDTH;
        }

        if (nearestDistance < RIVER_VALLEY_RADIUS) {
            float span = Math.max(0.01f, RIVER_VALLEY_RADIUS - riverWidth);
            float alongBank = clamp((nearestDistance - riverWidth) / span, 0f, 1f);
            float influence = 1f - smooth(alongBank);
            float bankTarget = riverLevel + 2.35f
                + Math.max(0f, nearestDistance - riverWidth) * 0.34f;
            float minimumBank = riverLevel + 0.9f;
            if (height > bankTarget) height = lerp(height, bankTarget, influence);
            if (height < minimumBank) height = lerp(height, minimumBank, influence);
        }

        for (int i = 0; i < LAKES.length; i++) {
            float edgeDistance = lakeEdgeDistance(x, z, i);
            if (edgeDistance >= 0f && edgeDistance < LAKE_SHORE_WIDTH) {
                float influence = 1f - smooth(edgeDistance / LAKE_SHORE_WIDTH);
                float lakeLevel = lakeSurfaceHeight(i);
                float shoreTarget = lakeLevel + 1.2f + edgeDistance * 0.26f;
                height = lerp(height, shoreTarget, influence);
                height = Math.max(height, lakeLevel + 0.35f * influence);
            }
        }
        return clamp(height - riftDepthAt(x, z), -34f, 48f);
    }

    /** Height used by a walking first-person camera: terrain on land and water surface in channels/lakes. */
    static float walkingHeight(float x, float z) {
        long main = projectToPolyline(x, z, MAIN_RIVER);
        long tributary = projectToPolyline(x, z, TRIBUTARY_RIVER);
        if (projectedDistance(main) <= MAIN_RIVER_HALF_WIDTH) {
            return riverSurfaceHeight(0, projectedT(main));
        }
        if (projectedDistance(tributary) <= TRIBUTARY_HALF_WIDTH) {
            return riverSurfaceHeight(1, projectedT(tributary));
        }
        for (int i = 0; i < LAKES.length; i++) {
            if (lakeEdgeDistance(x, z, i) <= 0f) return lakeSurfaceHeight(i);
        }
        return terrainHeight(x, z);
    }

    /** Signed distance to the waterline ellipse; negative values are underwater. */
    private static float lakeEdgeDistance(float x, float z, int lakeIndex) {
        float[] lake = LAKES[lakeIndex];
        float rx = lake[2] * 0.94f;
        float rz = lake[3] * 0.94f;
        float nx = (x - lake[0]) / rx;
        float nz = (z - lake[1]) / rz;
        float normalized = (float)Math.sqrt(nx * nx + nz * nz);
        return (normalized - 1f) * Math.min(rx, rz);
    }

    private static float baseTerrainHeight(float x, float z) {
        float scale = 1f / WORLD_SCALE;
        float rolling = 2.35f * valueNoise(x * 0.014f * scale, z * 0.016f * scale)
            + 1.05f * valueNoise(x * 0.038f * scale + 13.2f, z * 0.043f * scale - 7.4f)
            + 0.32f * valueNoise(x * 0.11f * scale - 8.7f, z * 0.12f * scale + 4.2f);
        float hills = 5.6f * gaussian(x, z, -58f * WORLD_SCALE, -69f * WORLD_SCALE,
                48f * WORLD_SCALE, 30f * WORLD_SCALE)
            + 5.0f * gaussian(x, z, -10f * WORLD_SCALE, 80f * WORLD_SCALE,
                58f * WORLD_SCALE, 27f * WORLD_SCALE)
            + 3.8f * gaussian(x, z, 42f * WORLD_SCALE, -82f * WORLD_SCALE,
                38f * WORLD_SCALE, 23f * WORLD_SCALE)
            + 3.2f * gaussian(x, z, -178f * WORLD_SCALE, -72f * WORLD_SCALE,
                40f * WORLD_SCALE, 30f * WORLD_SCALE);
        float lakeBasin = 0f;
        for (float[] lake : LAKES) {
            float dx = (x - lake[0]) / lake[2];
            float dz = (z - lake[1]) / lake[3];
            lakeBasin = Math.max(lakeBasin,
                3.6f * (float)Math.exp(-0.5f * (dx * dx + dz * dz)));
        }
        float desert = desertInfluence(x, z);
        float dunes = 1.10f * (float)Math.sin(x * 0.028f
            + (float)Math.sin(z * 0.019f))
            + 0.72f * (float)Math.cos(z * 0.038f - x * 0.015f);
        return rolling + hills + mountainHeight(x, z) - lakeBasin + dunes * desert;
    }

    private static float desertInfluence(float x, float z) {
        float influence = 0f;
        for (float[] patch : DESERT_PATCHES) {
            float dx = (x - patch[0]) / patch[2];
            float dz = (z - patch[1]) / patch[3];
            float normalized = (float)Math.sqrt(dx * dx + dz * dz);
            float angle = (float)Math.atan2(dz, dx);
            float edge = 1f + 0.065f * (float)Math.sin(angle * 4f + 0.8f)
                + 0.035f * (float)Math.sin(angle * 7f - 1.4f);
            float t = clamp((edge - normalized) / 0.48f, 0f, 1f);
            influence = Math.max(influence, smooth(t));
        }
        return influence;
    }

    private static float mountainHeight(float x, float z) {
        float result = 0f;
        for (float[] peak : MOUNTAIN_PEAKS) {
            float dx = (x - peak[0]) / peak[2];
            float dz = (z - peak[1]) / peak[3];
            result = Math.max(result,
                peak[4] * (float)Math.exp(-0.5f * (dx * dx + dz * dz)));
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
        return lerp(lerp(a, b, tx), lerp(c, d, tx), tz);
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

    private static float smoother(float t) {
        float value = clamp(t, 0f, 1f);
        return value * value * value * (value * (value * 6f - 15f) + 10f);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float gaussian(float x, float z, float cx, float cz, float rx, float rz) {
        float dx = (x - cx) / rx;
        float dz = (z - cz) / rz;
        return (float)Math.exp(-0.5f * (dx * dx + dz * dz));
    }

    private static float[][] scaledFeatures(float[][] values) {
        float[][] result = copy(values);
        for (float[] feature : result) {
            for (int i = 0; i < Math.min(4, feature.length); i++) {
                feature[i] *= WORLD_SCALE;
            }
        }
        return result;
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

    /**
     * Height interpolation matching TerrainMapView's two triangles per grid cell.
     * h00=(x0,z0), h10=(x1,z0), h01=(x0,z1), h11=(x1,z1).
     */
    static float interpolateGridCellHeight(float h00, float h10, float h01, float h11,
                                           float tx, float tz) {
        tx = Math.max(0f, Math.min(1f, tx));
        tz = Math.max(0f, Math.min(1f, tz));
        if (tx + tz <= 1f) {
            return h00 * (1f - tx - tz) + h10 * tx + h01 * tz;
        }
        return h10 * (1f - tz) + h01 * (1f - tx) + h11 * (tx + tz - 1f);
    }

    private static float[][] buildCurve(float[][] control, int segments) {
        float[][] result = new float[segments + 1][2];
        for (int i = 0; i <= segments; i++) {
            float[] point = bezier(control, i / (float)segments);
            result[i][0] = point[0];
            result[i][1] = point[1];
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

    private static long projectToPolyline(float x, float z, float[][] line) {
        float bestSquared = Float.MAX_VALUE;
        float bestT = 0f;
        for (int i = 0; i < line.length - 1; i++) {
            float ax = line[i][0], az = line[i][1];
            float bx = line[i + 1][0], bz = line[i + 1][1];
            float minX = Math.min(ax, bx), maxX = Math.max(ax, bx);
            float minZ = Math.min(az, bz), maxZ = Math.max(az, bz);
            float outsideX = x < minX ? minX - x : (x > maxX ? x - maxX : 0f);
            float outsideZ = z < minZ ? minZ - z : (z > maxZ ? z - maxZ : 0f);
            if (outsideX * outsideX + outsideZ * outsideZ >= bestSquared) continue;

            float dx = bx - ax;
            float dz = bz - az;
            float lengthSquared = dx * dx + dz * dz;
            float local = lengthSquared <= 0.0001f ? 0f : clamp(
                ((x - ax) * dx + (z - az) * dz) / lengthSquared, 0f, 1f);
            float ex = x - (ax + dx * local);
            float ez = z - (az + dz * local);
            float squared = ex * ex + ez * ez;
            if (squared < bestSquared) {
                bestSquared = squared;
                bestT = (i + local) / (line.length - 1f);
            }
        }
        int distanceBits = Float.floatToIntBits((float)Math.sqrt(bestSquared));
        int progressBits = Float.floatToIntBits(bestT);
        return ((long)distanceBits << 32) | (progressBits & 0xffffffffL);
    }

    private static float projectedDistance(long packed) {
        return Float.intBitsToFloat((int)(packed >>> 32));
    }

    private static float projectedT(long packed) {
        return Float.intBitsToFloat((int)packed);
    }

    private static float[][] copy(float[][] values) {
        float[][] result = new float[values.length][];
        for (int i = 0; i < values.length; i++) {
            result[i] = Arrays.copyOf(values[i], values[i].length);
        }
        return result;
    }
}
