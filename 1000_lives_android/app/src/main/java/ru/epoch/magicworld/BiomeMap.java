package ru.epoch.magicworld;

/** Deterministic biome rules shared by terrain, vegetation and resource placement. */
final class BiomeMap {
    enum Biome { RIVERBANK, PLAINS, FOREST, MOUNTAINS, SWAMP, DESERT, CANYON }
    enum Resource { WOOD, BERRIES, ORE }

    private BiomeMap() { }

    static Biome classify(float mountainNoise, float vegetationNoise,
                          float moistureNoise, float riverDistance) {
        if (riverDistance < 7f) return Biome.RIVERBANK;
        if (mountainNoise > 0.34f) return Biome.MOUNTAINS;
        if (moistureNoise > 0.52f && vegetationNoise < 0.12f) return Biome.SWAMP;
        if (vegetationNoise > 0.20f && moistureNoise > -0.78f) return Biome.FOREST;
        return Biome.PLAINS;
    }

    static boolean supports(Biome biome, Resource resource) {
        if (biome == null || resource == null) return false;
        switch (resource) {
            case WOOD:
                return biome == Biome.FOREST;
            case BERRIES:
                return biome == Biome.FOREST || biome == Biome.SWAMP;
            case ORE:
                return biome != Biome.RIVERBANK;
            default:
                return false;
        }
    }

    static boolean supportsGroundCover(Biome biome) {
        return biome == Biome.PLAINS || biome == Biome.SWAMP;
    }

    static boolean supportsFlowers(Biome biome) {
        return biome == Biome.PLAINS || biome == Biome.SWAMP;
    }

    static float mountainStrength(float mountainNoise) {
        float t = clamp01((mountainNoise - 0.08f) / 0.78f);
        return t * t * (3f - 2f * t);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
