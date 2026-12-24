package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;

public class WorldPathfinderTest {
    @Test public void agentsCannotTreatLakeWaterAsWalkableGround() {
        float[][] lakes = MapGeography.lakes();
        float lakeX = lakes[1][0];
        float lakeZ = lakes[1][1];
        assertFalse(WorldPathfinder.isWalkable(lakeX, lakeZ, false));
        assertFalse(WorldPathfinder.isWalkable(lakeX, lakeZ, true));
    }

    @Test public void wildlifeFindsAPathAroundTheLakeInsteadOfWalkingThroughIt() {
        float[][] lakes = MapGeography.lakes();
        float lakeX = lakes[1][0];
        float lakeZ = lakes[1][1];
        float startX = lakeX - lakes[1][2] - 30f;
        float startZ = lakeZ;
        float targetX = lakeX + lakes[1][2] + 30f;
        float targetZ = lakeZ;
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
