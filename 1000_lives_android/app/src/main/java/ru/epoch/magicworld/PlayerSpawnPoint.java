package ru.epoch.magicworld;

/** Shared deterministic spawn location for all player characters. */
public final class PlayerSpawnPoint {
    private static final float BASE_X = -5f * MapGeography.WORLD_SCALE;
    private static final float BASE_Z = 145f * MapGeography.WORLD_SCALE;
    private static final float[] FOREST_POINT = findForestPoint();

    public static final float X = FOREST_POINT[0];
    public static final float Z = FOREST_POINT[1];

    private PlayerSpawnPoint() { }

    private static float[] findForestPoint() {
        if (MapGeography.biomeAt(BASE_X, BASE_Z) == BiomeMap.Biome.FOREST) {
            return new float[]{BASE_X, BASE_Z};
        }
        for (int ring = 1; ring <= 32; ring++) {
            float radius = ring * 2.5f;
            for (int step = 0; step < 32; step++) {
                float angle = (float)(Math.PI * 2.0 * step / 32.0);
                float x = BASE_X + (float)Math.cos(angle) * radius;
                float z = BASE_Z + (float)Math.sin(angle) * radius;
                if (MapGeography.biomeAt(x, z) == BiomeMap.Biome.FOREST) {
                    return new float[]{x, z};
                }
            }
        }
        return new float[]{BASE_X, BASE_Z};
    }
}
