package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class BiomeMapTest {
    @Test
    public void mountainNoiseCreatesMountainBiome() {
        assertEquals(BiomeMap.Biome.MOUNTAINS, BiomeMap.classify(0.72f, -0.3f, -0.2f, 35f));
    }

    @Test
    public void vegetationNoiseCreatesForestBiome() {
        assertEquals(BiomeMap.Biome.FOREST, BiomeMap.classify(-0.2f, 0.76f, 0.12f, 30f));
    }

    @Test
    public void waterRichLowlandCreatesSwampBiome() {
        assertEquals(BiomeMap.Biome.SWAMP, BiomeMap.classify(-0.5f, -0.1f, 0.82f, 35f));
    }

    @Test
    public void riverbanksAreNotMisclassifiedAsMountains() {
        assertEquals(BiomeMap.Biome.RIVERBANK, BiomeMap.classify(0.95f, 0.9f, 0.9f, 3f));
    }

    @Test
    public void resourcesRespectBiomeDistribution() {
        assertTrue(BiomeMap.supports(BiomeMap.Biome.FOREST, BiomeMap.Resource.WOOD));
        assertTrue(BiomeMap.supports(BiomeMap.Biome.FOREST, BiomeMap.Resource.BERRIES));
        assertTrue(BiomeMap.supports(BiomeMap.Biome.MOUNTAINS, BiomeMap.Resource.ORE));
        assertTrue(BiomeMap.supports(BiomeMap.Biome.PLAINS, BiomeMap.Resource.ORE));
        assertTrue(BiomeMap.supports(BiomeMap.Biome.DESERT, BiomeMap.Resource.ORE));
        assertTrue(BiomeMap.supports(BiomeMap.Biome.CANYON, BiomeMap.Resource.ORE));
        assertTrue(!BiomeMap.supports(BiomeMap.Biome.RIVERBANK, BiomeMap.Resource.ORE));
        assertTrue(!BiomeMap.supports(BiomeMap.Biome.SWAMP, BiomeMap.Resource.WOOD));
        assertTrue(!BiomeMap.supportsGroundCover(BiomeMap.Biome.DESERT));
        assertTrue(!BiomeMap.supportsFlowers(BiomeMap.Biome.DESERT));
    }
}
