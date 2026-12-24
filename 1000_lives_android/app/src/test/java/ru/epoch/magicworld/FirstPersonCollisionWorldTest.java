package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FirstPersonCollisionWorldTest {
    @Test
    public void solidObjectBlocksPlayerAtItsCollisionRadius() {
        FirstPersonCollisionWorld world = new FirstPersonCollisionWorld();
        world.addStaticCircle(0f, 0f, 1f);
        assertFalse(world.canOccupy(0f, 0f));
        assertTrue(world.canOccupy(2f, 0f));
    }

    @Test
    public void movementSlidesAlongAnObstacleInsteadOfPassingThroughIt() {
        FirstPersonCollisionWorld world = new FirstPersonCollisionWorld();
        world.addStaticCircle(0f, 0f, 1f);
        float[] moved = world.move(-3f, 0f, 4f, 2f);
        float distanceFromObstacle = (float)Math.sqrt(moved[0] * moved[0] + moved[1] * moved[1]);
        assertTrue(distanceFromObstacle >= 1.33f);
        assertTrue(moved[1] > 0.5f);
        assertTrue(world.canOccupy(moved[0], moved[1]));
    }

    @Test
    public void capsuleBlocksItsWholeLength() {
        FirstPersonCollisionWorld world = new FirstPersonCollisionWorld();
        world.addStaticCapsule(-3f, 0f, 3f, 0f, 0.2f);
        assertFalse(world.canOccupy(0f, 0f));
        assertFalse(world.canOccupy(2.5f, 0.1f));
        assertTrue(world.canOccupy(0f, 1f));
    }

    @Test
    public void dynamicActorsCanMoveWithoutRemovingStaticScenery() {
        FirstPersonCollisionWorld world = new FirstPersonCollisionWorld();
        world.addStaticCircle(0f, 0f, 0.5f);
        world.beginDynamicUpdate();
        world.addDynamicCircle(5f, 0f, 0.5f);
        assertFalse(world.canOccupy(5f, 0f));
        world.beginDynamicUpdate();
        assertTrue(world.canOccupy(5f, 0f));
        assertFalse(world.canOccupy(0f, 0f));
    }

    @Test
    public void spawnInsideAnObjectIsMovedToNearestFreeSpace() {
        FirstPersonCollisionWorld world = new FirstPersonCollisionWorld();
        world.addStaticCircle(0f, 0f, 1f);
        float[] free = world.findFreePosition(0f, 0f);
        assertTrue(world.canOccupy(free[0], free[1]));
        assertEquals(1.84f, (float)Math.sqrt(free[0] * free[0] + free[1] * free[1]), 0.4f);
    }
}
