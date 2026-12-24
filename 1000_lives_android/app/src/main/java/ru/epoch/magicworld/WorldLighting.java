package ru.epoch.magicworld;

/** Smooth, deterministic day/night cycle shared by the map renderer. */
final class WorldLighting {
    static final long CYCLE_DURATION_MS = 240_000L;
    static final float INITIAL_PHASE = 0.26f;

    private WorldLighting() { }

    static void update(long elapsedMs, float[] skyRgb, float[] sunDirection,
                       float[] lightLevels) {
        if (skyRgb == null || skyRgb.length < 3
            || sunDirection == null || sunDirection.length < 3
            || lightLevels == null || lightLevels.length < 2) {
            throw new IllegalArgumentException("Lighting output arrays are too small");
        }

        long wrapped = Math.floorMod(elapsedMs, CYCLE_DURATION_MS);
        float phase = wrapped / (float)CYCLE_DURATION_MS;
        float angle = (float)(phase * Math.PI * 2.0);
        float elevation = (float)Math.sin(angle);
        float daylight = daylightAtPhase(phase);
        float twilight = 1f - smoothstep(0.02f, 0.28f, Math.abs(elevation));

        float nightR = 0.018f, nightG = 0.030f, nightB = 0.070f;
        float dayR = 0.49f, dayG = 0.68f, dayB = 0.80f;
        float duskR = 0.62f, duskG = 0.36f, duskB = 0.27f;
        float duskMix = twilight * 0.76f;

        skyRgb[0] = lerp(lerp(nightR, dayR, daylight), duskR, duskMix);
        skyRgb[1] = lerp(lerp(nightG, dayG, daylight), duskG, duskMix);
        skyRgb[2] = lerp(lerp(nightB, dayB, daylight), duskB, duskMix);

        sunDirection[0] = (float)Math.cos(angle) * 0.52f;
        sunDirection[1] = Math.max(0.10f, elevation);
        sunDirection[2] = (float)Math.sin(angle) * 0.52f;

        lightLevels[0] = 0.23f + 0.37f * daylight;
        lightLevels[1] = 0.025f + 0.36f * daylight;
    }

    static float daylightAtPhase(float phase) {
        float normalized = phase - (float)Math.floor(phase);
        float elevation = (float)Math.sin(normalized * (float)(Math.PI * 2.0));
        return smoothstep(-0.10f, 0.34f, elevation);
    }

    private static float smoothstep(float edge0, float edge1, float value) {
        float t = Math.max(0f, Math.min(1f, (value - edge0) / (edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
