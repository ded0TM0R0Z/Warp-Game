package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TreeSpeciesTest {
    @Test
    public void forestCanGenerateAllFiveDistinctTreeSilhouettes() {
        boolean[] found = new boolean[5];
        for (int roll = 0; roll < 100; roll++) found[TreeSpecies.chooseIndex(BiomeMap.Biome.FOREST, roll)] = true;
        for (boolean speciesFound : found) assertTrue(speciesFound);
    }

    @Test
    public void openMeadowsUseTreesThatSuitAnOpenLandscape() {
        boolean[] found = new boolean[5];
        for (int roll = 0; roll < 100; roll++) found[TreeSpecies.chooseIndex(BiomeMap.Biome.PLAINS, roll)] = true;
        assertTrue(found[TreeSpecies.OAK]);
        assertTrue(found[TreeSpecies.BIRCH]);
        assertTrue(found[TreeSpecies.PINE]);
        assertEquals(false, found[TreeSpecies.SPRUCE]);
        assertEquals(false, found[TreeSpecies.WILLOW]);
    }

    @Test
    public void swampsAreDominatedByWillowsAndBirches() {
        int willows = 0, birches = 0;
        for (int roll = 0; roll < 100; roll++) {
            int species = TreeSpecies.chooseIndex(BiomeMap.Biome.SWAMP, roll);
            if (species == TreeSpecies.WILLOW) willows++;
            if (species == TreeSpecies.BIRCH) birches++;
        }
        assertTrue(willows > birches);
        assertTrue(willows > 50);
    }
}
