package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class PlayerSpawnPointTest {
    @Test public void sharedPlayerSpawnIsInsideForestBiome() {
        assertEquals(BiomeMap.Biome.FOREST, MapGeography.biomeAt(PlayerSpawnPoint.X, PlayerSpawnPoint.Z));
    }
}
