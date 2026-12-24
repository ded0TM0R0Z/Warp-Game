package ru.epoch.magicworld;

/** Shared 2:1 world geography and height field. All world systems use these coordinates. */
final class WorldMapLayout {
    static final float PIXEL_WIDTH = 1024f;
    static final float PIXEL_HEIGHT = 576f;
    static final float WORLD_HALF_X = 256f;
    static final float WORLD_HALF_Z = 144f;

    static final float[][][] RIVER_LINES = {
        {{-8f,78f},{60f,99f},{132f,119f},{205f,134f},{279f,140f},{343f,133f},{388f,124f},{414f,151f},{442f,188f},{477f,239f},{520f,300f}},
        {{1032f,58f},{970f,98f},{917f,141f},{858f,181f},{805f,207f},{755f,226f},{708f,249f},{670f,282f},{634f,309f},{594f,329f},{555f,348f},{520f,365f},{478f,391f},{437f,417f},{390f,447f},{345f,476f},{294f,502f},{244f,526f},{190f,546f},{130f,562f},{62f,580f}},
        {{520f,365f},{559f,385f},{602f,405f},{647f,426f},{690f,450f},{735f,470f},{781f,491f},{826f,516f},{872f,540f},{924f,560f},{982f,577f},{1032f,594f}}
    };
    static final float[][] LAKES = {{405f,151f,83f,39f},{693f,426f,84f,55f}};
    static final float[][] FOREST_PATCHES = {
        {206f,36f,138f,58f},{626f,28f,112f,48f},{354f,238f,96f,64f},{54f,310f,88f,70f},
        {739f,164f,82f,59f},{950f,318f,112f,78f},{423f,482f,80f,58f},{866f,548f,116f,58f}
    };
    static final float[][] BERRY_PATCHES = {
        {224f,91f,50f,25f},{335f,71f,30f,20f},{674f,91f,46f,25f},{758f,111f,29f,20f},
        {862f,231f,46f,25f},{940f,286f,44f,28f},{447f,421f,40f,25f},{384f,487f,38f,27f},
        {697f,536f,48f,26f},{893f,518f,48f,25f},{988f,374f,34f,30f}
    };
    static final float[][] SWAMP_PATCHES = {{781f,486f,62f,34f},{314f,177f,40f,22f}};
    static final float[][][] MOUNTAIN_POLYGONS = {
        {{700f,-8f},{1028f,-8f},{1028f,236f},{978f,252f},{936f,230f},{886f,204f},{842f,178f},{806f,140f},{768f,104f},{735f,60f}},
        {{-12f,448f},{40f,432f},{86f,466f},{130f,487f},{182f,514f},{232f,548f},{284f,584f},{-12f,584f}}
    };
    // x, y, sigma-x, sigma-y, peak height in world units.
    private static final float[][] MOUNTAIN_PEAKS = {
        {752f,32f,48f,55f,18f},{814f,13f,52f,58f,25f},
        {879f,33f,48f,57f,23f},{941f,74f,55f,66f,25f},
        {993f,137f,57f,70f,19f},
        {18f,502f,47f,66f,17f},{72f,526f,50f,61f,25f},
        {130f,555f,62f,59f,22f},{190f,574f,60f,47f,16f}
    };

    private WorldMapLayout() { }

    static float worldXFromPixel(float px) {
        return (px / PIXEL_WIDTH - 0.5f) * WORLD_HALF_X * 2f;
    }
    static float worldZFromPixel(float py) {
        return (py / PIXEL_HEIGHT - 0.5f) * WORLD_HALF_Z * 2f;
    }
    static float pixelXFromWorld(float x) {
        return (x / (WORLD_HALF_X * 2f) + 0.5f) * PIXEL_WIDTH;
    }
    static float pixelYFromWorld(float z) {
        return (z / (WORLD_HALF_Z * 2f) + 0.5f) * PIXEL_HEIGHT;
    }
    static boolean withinWorld(float x, float z) {
        return x >= -WORLD_HALF_X && x <= WORLD_HALF_X && z >= -WORLD_HALF_Z && z <= WORLD_HALF_Z;
    }
    static boolean isWaterWorld(float x, float z) {
        return isWaterPixel(pixelXFromWorld(x), pixelYFromWorld(z));
    }
    static boolean isWaterPixel(float x, float y) {
        for (float[][] line : RIVER_LINES) {
            for (int i = 0; i < line.length - 1; i++) {
                if (distanceToSegment(x, y, line[i][0], line[i][1],
                    line[i + 1][0], line[i + 1][1]) <= 9.5f) return true;
            }
        }
        for (float[] lake : LAKES) {
            float dx = (x - lake[0]) / (lake[2] * 0.94f);
            float dy = (y - lake[1]) / (lake[3] * 0.94f);
            if (dx * dx + dy * dy <= 1f) return true;
        }
        return false;
    }

    static boolean isForestWorld(float x, float z) {
        return insideIrregularEllipses(pixelXFromWorld(x), pixelYFromWorld(z), FOREST_PATCHES, 0.095f, 2.1f);
    }
    static boolean isBerryFieldWorld(float x, float z) {
        return insideIrregularEllipses(pixelXFromWorld(x), pixelYFromWorld(z), BERRY_PATCHES, 0.065f, 4.3f);
    }
    static boolean isMountainWorld(float x, float z) {
        float px = pixelXFromWorld(x), py = pixelYFromWorld(z);
        for (float[][] polygon : MOUNTAIN_POLYGONS) if (insidePolygon(px, py, polygon)) return true;
        return false;
    }
    static BiomeMap.Biome biomeAtWorld(float x, float z) {
        float px = pixelXFromWorld(x), py = pixelYFromWorld(z);
        float waterDistance = distanceToWaterPixel(px, py) * 0.5f;
        if (isWaterPixel(px, py) || waterDistance < 8f) return BiomeMap.Biome.RIVERBANK;
        if (isMountainWorld(x, z)) return BiomeMap.Biome.MOUNTAINS;
        if (insideAnyEllipse(px, py, SWAMP_PATCHES)) return BiomeMap.Biome.SWAMP;
        if (isForestWorld(x, z)) return BiomeMap.Biome.FOREST;
        return BiomeMap.Biome.PLAINS;
    }

    /** Continuous elevation: rolling lowlands, steep ridgelines, foothills and carved river valleys. */
    static float terrainHeight(float x, float z) {
        float px = pixelXFromWorld(x);
        float py = pixelYFromWorld(z);
        if (isWaterPixel(px, py)) return -1.18f;

        float rolling = 0.56f * (float)Math.sin(px * 0.018f + py * 0.013f)
            + 0.39f * (float)Math.cos(py * 0.024f - px * 0.016f)
            + 0.27f * (float)Math.sin(px * 0.052f + py * 0.041f);
        float lowHills = 1.65f * gaussian(px, py, 532f, 249f, 112f, 72f)
            + 1.35f * gaussian(px, py, 306f, 318f, 90f, 58f)
            + 1.55f * gaussian(px, py, 638f, 520f, 126f, 51f);
        float fineRelief = 0.16f * (float)Math.sin(px * 0.083f + py * 0.061f)
            + 0.12f * (float)Math.cos(py * 0.097f - px * 0.074f);

        float mountain = 0f;
        for (float[] peak : MOUNTAIN_PEAKS) {
            float dx = (px - peak[0]) / peak[2];
            float dy = (py - peak[1]) / peak[3];
            float d = dx * dx + dy * dy;
            mountain = Math.max(mountain, peak[4] * (float)Math.exp(-0.5f * d));
        }

        float northFoothill = 3.0f * gaussian(px, py, 885f, 92f, 245f, 190f);
        float southFoothill = 2.5f * gaussian(px, py, 112f, 535f, 220f, 125f);
        float mountainMask = Math.min(1f, mountain / 8f);
        float roughness = mountainMask * (
            0.85f * (float)Math.sin(px * 0.135f + py * 0.079f)
            + 0.55f * (float)Math.sin(px * 0.071f - py * 0.163f));

        float waterDistance = distanceToWaterPixel(px, py) * 0.5f;
        float valleyCut = 1.7f * (float)Math.exp(-waterDistance / 4.2f);
        return rolling + lowHills + fineRelief + mountain + northFoothill + southFoothill + roughness - valleyCut;
    }

    private static float gaussian(float x, float y, float cx, float cy, float rx, float ry) {
        float dx = (x - cx) / rx;
        float dy = (y - cy) / ry;
        return (float)Math.exp(-0.5f * (dx * dx + dy * dy));
    }

    static float distanceToWaterPixel(float x, float y) {
        float best = Float.MAX_VALUE;
        for (float[][] line : RIVER_LINES) {
            for (int i = 0; i < line.length - 1; i++) {
                best = Math.min(best, distanceToSegment(x, y, line[i][0], line[i][1],
                    line[i + 1][0], line[i + 1][1]));
            }
        }
        for (float[] lake : LAKES) {
            float nx = (x - lake[0]) / lake[2];
            float ny = (y - lake[1]) / lake[3];
            float normalized = (float)Math.sqrt(nx * nx + ny * ny);
            float edgeDistance = Math.max(0f, normalized - 1f) * Math.min(lake[2], lake[3]);
            best = Math.min(best, edgeDistance);
        }
        return best;
    }

    static int fillWaterSpots(float[] outX, float[] outZ, boolean[] valid) {
        int count = 0;
        for (float[][] line : RIVER_LINES) {
            for (int i = 0; i < line.length - 1 && count < outX.length; i++) {
                float dx = line[i + 1][0] - line[i][0];
                float dy = line[i + 1][1] - line[i][1];
                float length = Math.max(1f, (float)Math.sqrt(dx * dx + dy * dy));
                int steps = Math.max(1, (int)Math.ceil(length / 58f));
                float nx = -dy / length, ny = dx / length;
                for (int s = 1; s < steps && count < outX.length; s++) {
                    float t = s / (float)steps;
                    float px = line[i][0] + dx * t;
                    float py = line[i][1] + dy * t;
                    for (int side : new int[] {-1, 1}) {
                        if (count >= outX.length) break;
                        count = addWaterSpot(outX, outZ, valid, count,
                            px + nx * 22f * side, py + ny * 22f * side);
                    }
                }
            }
        }
        for (float[] lake : LAKES) {
            for (int i = 0; i < 16 && count < outX.length; i++) {
                double angle = Math.PI * 2.0 * i / 16.0;
                count = addWaterSpot(outX, outZ, valid, count,
                    lake[0] + (float)Math.cos(angle) * (lake[2] + 20f),
                    lake[1] + (float)Math.sin(angle) * (lake[3] + 20f));
            }
        }
        return count;
    }

    static int waterLineCount() { return RIVER_LINES.length; }
    static int forestPatchCount() { return FOREST_PATCHES.length; }
    static float maximumMountainPeak() {
        float max = 0f;
        for (float[] p : MOUNTAIN_PEAKS) max = Math.max(max, p[4]);
        return max;
    }

    private static int addWaterSpot(float[] x, float[] z, boolean[] valid, int count,
                                    float px, float py) {
        if (px < 3f || px > PIXEL_WIDTH - 3f || py < 3f || py > PIXEL_HEIGHT - 3f
            || isWaterPixel(px, py)) return count;
        x[count] = worldXFromPixel(px);
        z[count] = worldZFromPixel(py);
        valid[count] = true;
        return count + 1;
    }

    private static boolean insideIrregularEllipses(float x, float y, float[][] ellipses,
                                                   float amplitude, float phaseOffset) {
        for (int i = 0; i < ellipses.length; i++) {
            float[] e = ellipses[i];
            float dx = (x - e[0]) / e[2], dy = (y - e[1]) / e[3];
            float angle = (float)Math.atan2(dy, dx);
            float wobble = 1f + amplitude * (
                0.56f * (float)Math.sin(angle * 3f + phaseOffset + i * 0.7f)
                + 0.29f * (float)Math.sin(angle * 5f - phaseOffset * 0.8f)
                + 0.15f * (float)Math.sin(angle * 8f + i * 1.4f));
            if (dx * dx + dy * dy <= wobble * wobble) return true;
        }
        return false;
    }

    private static boolean insideAnyEllipse(float x, float y, float[][] ellipses) {
        for (float[] e : ellipses) {
            float dx = (x - e[0]) / e[2], dy = (y - e[1]) / e[3];
            if (dx * dx + dy * dy <= 1f) return true;
        }
        return false;
    }
    private static boolean insidePolygon(float x, float y, float[][] points) {
        boolean inside = false;
        for (int i = 0, j = points.length - 1; i < points.length; j = i++) {
            float xi = points[i][0], yi = points[i][1], xj = points[j][0], yj = points[j][1];
            boolean crosses = ((yi > y) != (yj > y))
                && (x < (xj - xi) * (y - yi) / ((yj - yi) == 0f ? 0.0001f : (yj - yi)) + xi);
            if (crosses) inside = !inside;
        }
        return inside;
    }
    private static float distanceToSegment(float px, float py, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay;
        float length2 = dx * dx + dy * dy;
        float t = length2 <= 0.0001f ? 0f : Math.max(0f, Math.min(1f,
            ((px - ax) * dx + (py - ay) * dy) / length2));
        float sx = ax + dx * t, sy = ay + dy * t;
        float ex = px - sx, ey = py - sy;
        return (float)Math.sqrt(ex * ex + ey * ey);
    }
}
