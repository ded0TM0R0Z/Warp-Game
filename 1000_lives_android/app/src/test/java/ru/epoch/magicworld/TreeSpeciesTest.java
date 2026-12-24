package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class TreeSpeciesTest {
    @Test
    public void spruceHeightMatchesTheReducedForestScale() {
        assertEquals(5.5f, TreeSpecies.heightFor(TreeSpecies.SPRUCE, 0f), 0.001f);
        assertEquals(7.0f, TreeSpecies.heightFor(TreeSpecies.SPRUCE, 1f), 0.001f);
        for (int species = TreeSpecies.OAK; species <= TreeSpecies.PINE; species++) {
            float low = TreeSpecies.heightFor(species, 0f);
            float high = TreeSpecies.heightFor(species, 1f);
            assertTrue(low >= 3.9f);
            assertTrue(high <= 5.2f);
            assertTrue(high > low);
        }
    }

    @Test
    public void heightVariationIsClampedToTheSupportedRange() {
        assertEquals(TreeSpecies.heightFor(TreeSpecies.SPRUCE, 0f),
            TreeSpecies.heightFor(TreeSpecies.SPRUCE, -10f), 0.001f);
        assertEquals(TreeSpecies.heightFor(TreeSpecies.OAK, 1f),
            TreeSpecies.heightFor(TreeSpecies.OAK, 10f), 0.001f);
    }

    @Test
    public void forestCanGenerateAllFiveDistinctTreeSilhouettes() {
        boolean[] found = new boolean[5];
        for (int roll = 0; roll < 100; roll++) {
            found[TreeSpecies.chooseIndex(BiomeMap.Biome.FOREST, roll)] = true;
        }
        for (boolean speciesFound : found) assertTrue(speciesFound);
    }

    @Test
    public void openMeadowsUseTreesThatSuitAnOpenLandscape() {
        boolean[] found = new boolean[5];
        for (int roll = 0; roll < 100; roll++) {
            found[TreeSpecies.chooseIndex(BiomeMap.Biome.PLAINS, roll)] = true;
        }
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
