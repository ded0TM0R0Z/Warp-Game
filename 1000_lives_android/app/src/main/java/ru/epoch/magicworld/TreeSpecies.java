package ru.epoch.magicworld;

/** Stable biome-aware mix of tree silhouettes used during world decoration. */
final class TreeSpecies {
    static final int SPRUCE = 0, OAK = 1, BIRCH = 2, WILLOW = 3, PINE = 4;
    private TreeSpecies() { }

    static float heightFor(int species, float variation) {
        float t = Math.max(0f, Math.min(1f, variation));
        switch (species) {
            // Spruce remains slightly taller than deciduous trees without dominating the scene.
            case SPRUCE: return 5.5f + 1.5f * t;
            case OAK: return 4.1f + 0.9f * t;
            case BIRCH: return 4.0f + 0.9f * t;
            case WILLOW: return 3.9f + 0.8f * t;
            case PINE: return 4.2f + 0.9f * t;
            default: return 4.1f + 0.9f * t;
        }
    }

    static int chooseIndex(BiomeMap.Biome biome, int roll) {
        int value = Math.floorMod(roll, 100);
        if (biome == BiomeMap.Biome.SWAMP) {
            if (value < 65) return WILLOW;
            if (value < 86) return BIRCH;
            if (value < 96) return OAK;
            return SPRUCE;
        }
        if (biome == BiomeMap.Biome.PLAINS) {
            if (value < 56) return OAK;
            if (value < 82) return BIRCH;
            return PINE;
        }
        if (value < 24) return SPRUCE;
        if (value < 46) return OAK;
        if (value < 66) return BIRCH;
        if (value < 81) return WILLOW;
        return PINE;
    }
}
