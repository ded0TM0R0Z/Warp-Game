package ru.epoch.magicworld;

/** Stable biome-aware mix of tree silhouettes used during world decoration. */
final class TreeSpecies {
    static final int SPRUCE = 0, OAK = 1, BIRCH = 2, WILLOW = 3, PINE = 4;
    private TreeSpecies() { }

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
