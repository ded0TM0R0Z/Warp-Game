package ru.epoch.magicworld;

/** Smooth day/night lighting with an asymmetric 10-minute day and 5-minute night. */
final class WorldLighting {
    static final long DAY_DURATION_MS = 600_000L;
    static final long NIGHT_DURATION_MS = 300_000L;
    static final long CYCLE_DURATION_MS = DAY_DURATION_MS + NIGHT_DURATION_MS;
    static final float DAY_PHASE_END = DAY_DURATION_MS / (float)CYCLE_DURATION_MS;
    static final float INITIAL_PHASE = 0.22f;

    private WorldLighting() { }

    static void update(long worldTimeMs, float[] skyRgb, float[] sunDirection,
                       float[] lightLevels) {
        if (skyRgb == null || skyRgb.length < 3 || sunDirection == null
            || sunDirection.length < 3 || lightLevels == null || lightLevels.length < 2) {
            throw new IllegalArgumentException("Lighting output arrays are too small");
        }

        long wrapped = Math.floorMod(worldTimeMs, CYCLE_DURATION_MS);
        float phase = wrapped / (float)CYCLE_DURATION_MS;
        float angle = sunAngleAtPhase(phase);
        float elevation = (float)Math.sin(angle);
        float daylight = daylightAtPhase(phase);
        float twilight = 1f - smoothstep(0.025f, 0.31f, Math.abs(elevation));

        float nightR = 0.012f, nightG = 0.020f, nightB = 0.052f;
        float dayR = 0.49f, dayG = 0.68f, dayB = 0.80f;
        float duskR = 0.62f, duskG = 0.36f, duskB = 0.27f;
        float duskMix = twilight * 0.76f;
        skyRgb[0] = lerp(lerp(nightR, dayR, daylight), duskR, duskMix);
        skyRgb[1] = lerp(lerp(nightG, dayG, daylight), duskG, duskMix);
        skyRgb[2] = lerp(lerp(nightB, dayB, daylight), duskB, duskMix);

        // Keep the sun below the horizon at night and normalize its direction for the shader.
        float directionX = (float)Math.cos(angle) * 0.52f;
        float directionY = elevation;
        float directionZ = (float)Math.sin(angle) * 0.52f;
        float length = (float)Math.sqrt(directionX * directionX
            + directionY * directionY + directionZ * directionZ);
        sunDirection[0] = directionX / length;
        sunDirection[1] = directionY / length;
        sunDirection[2] = directionZ / length;

        // Night keeps a restrained ambient fill; direct sunlight fades almost completely.
        lightLevels[0] = 0.14f + 0.41f * daylight;
        lightLevels[1] = 0.005f + 0.415f * daylight;
    }

    static float daylightAtPhase(float phase) {
        float normalized = phase - (float)Math.floor(phase);
        float elevation = (float)Math.sin(sunAngleAtPhase(normalized));
        return smoothstep(-0.10f, 0.34f, elevation);
    }

    static float sunAngleAtPhase(float phase) {
        float normalized = phase - (float)Math.floor(phase);
        if (normalized < DAY_PHASE_END) {
            return (normalized / DAY_PHASE_END) * (float)Math.PI;
        }
        float nightProgress = (normalized - DAY_PHASE_END) / (1f - DAY_PHASE_END);
        return (float)Math.PI + nightProgress * (float)Math.PI;
    }

    private static float smoothstep(float edge0, float edge1, float value) {
        float t = Math.max(0f, Math.min(1f, (value - edge0) / (edge1 - edge0)));
        return t * t * (3f - 2f * t);
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
}
