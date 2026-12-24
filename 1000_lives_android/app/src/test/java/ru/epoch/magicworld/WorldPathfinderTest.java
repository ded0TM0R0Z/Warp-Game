package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

public class WorldPathfinderTest {
    @Test public void agentsCannotTreatLakeWaterAsWalkableGround() {
        assertFalse(WorldPathfinder.isWalkable(137f, 76f, false));
        assertFalse(WorldPathfinder.isWalkable(137f, 76f, true));
    }

    @Test public void wildlifeFindsAPathAroundTheLakeInsteadOfWalkingThroughIt() {
        float startX = 95f;
        float startZ = 76f;
        float targetX = 179f;
        float targetZ = 76f;
        assertTrue(WorldPathfinder.isWalkable(startX, startZ, true));
        assertTrue(WorldPathfinder.isWalkable(targetX, targetZ, true));
        assertFalse(WorldPathfinder.hasDirectPath(startX, startZ, targetX, targetZ, true));

        WorldPathfinder.Route route = WorldPathfinder.findRoute(
            startX, startZ, targetX, targetZ, true);
        assertNotNull("A* should route around the lake", route);
        assertTrue("the route should contain intermediate waypoints", route.waypointCount() > 0);

        float x = startX;
        float z = startZ;
        int visited = 0;
        float[] waypoint;
        while ((waypoint = route.waypoint(x, z)) != null && visited++ < 256) {
            x = waypoint[0];
            z = waypoint[1];
            assertTrue("every route waypoint must remain on traversable ground",
                WorldPathfinder.isWalkable(x, z, true));
        }
        assertTrue("the route must terminate", visited < 256);
    }
}
