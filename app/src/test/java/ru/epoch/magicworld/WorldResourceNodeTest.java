package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WorldResourceNodeTest {
    @Test public void renewableResourceRegrowsAfterHarvestAndStopsAtCapacity() {
        WorldResourceNode node = new WorldResourceNode(
            1L, WorldResourceNode.Type.FOOD, 0f, 0f, 10f, 0.5f);
        assertTrue(node.isRenewable());
        assertTrue(node.reserve(7L));
        assertEquals(10f, node.harvest(7L, 10f), 0.0001f);
        assertTrue(node.isDepleted());
        assertEquals(2f, node.regenerate(4f), 0.0001f);
        assertEquals(2f, node.amount(), 0.0001f);
        assertFalse(node.isDepleted());
        assertEquals(8f, node.regenerate(30f), 0.0001f);
        assertEquals(10f, node.amount(), 0.0001f);
        assertEquals(0f, node.regenerate(10f), 0.0001f);
    }

    @Test public void exhaustedNaturalNodeCanRecoverTowardItsCapacity() {
        WorldResourceNode node = new WorldResourceNode(
            4L, WorldResourceNode.Type.FOOD, 0f, 0f, 0f, 12f, 0.5f);
        assertTrue(node.isDepleted());
        assertEquals(2f, node.regenerate(4f), 0.0001f);
        assertEquals(2f, node.amount(), 0.0001f);
        assertEquals(10f, node.regenerate(30f), 0.0001f);
        assertEquals(12f, node.amount(), 0.0001f);
    }

    @Test public void legacyResourceNodesRemainNonRenewable() {
        WorldResourceNode node = new WorldResourceNode(
            2L, WorldResourceNode.Type.ORE, 0f, 0f, 4f);
        assertFalse(node.isRenewable());
        assertEquals(0f, node.regenerate(100f), 0.0001f);
        assertEquals(4f, node.amount(), 0.0001f);
    }

    @Test public void failedInventoryPickupCanRestoreHarvestedResource() {
        WorldResourceNode node = new WorldResourceNode(
            5L, WorldResourceNode.Type.WOOD, 0f, 0f, 4f);
        assertTrue(node.reserve(9L));
        assertEquals(1f, node.harvest(9L, 1f), 0.0001f);
        node.release(9L);
        assertEquals(1f, node.restoreHarvested(1f), 0.0001f);
        assertEquals(4f, node.amount(), 0.0001f);
    }

    @Test public void invalidRegenerationInputCannotCreateResources() {
        WorldResourceNode node = new WorldResourceNode(
            3L, WorldResourceNode.Type.WATER, 0f, 0f, 5f, Float.POSITIVE_INFINITY);
        assertFalse(node.isRenewable());
        assertEquals(0f, node.regenerate(Float.NaN), 0.0001f);
        assertEquals(5f, node.amount(), 0.0001f);
    }
}
