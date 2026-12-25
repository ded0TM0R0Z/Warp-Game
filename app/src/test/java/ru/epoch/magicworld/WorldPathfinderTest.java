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
        WorldPathfinder.Route route = null;
        float startX = 0f, startZ = 0f, targetX = 0f, targetZ = 0f;
        // Search both scaled lakes for a dry, traversable cross-section. Terrain biomes
        // differ around the two basins, so fixed world coordinates are not reliable.
        for (int lake = 0; lake < lakes.length && route == null; lake++) {
            float lakeX = lakes[lake][0];
            float lakeZ = lakes[lake][1];
            float radiusX = lakes[lake][2];
            for (int zOffset = -72; zOffset <= 72 && route == null; zOffset += 12) {
                for (int margin = 24; margin <= 54 && route == null; margin += 10) {
                    float candidateStartX = lakeX - radiusX - margin;
                    float candidateTargetX = lakeX + radiusX + margin;
                    float candidateZ = lakeZ + zOffset;
                    if (!WorldPathfinder.isWalkable(candidateStartX, candidateZ, true)
                        || !WorldPathfinder.isWalkable(candidateTargetX, candidateZ, true)
                        || WorldPathfinder.hasDirectPath(candidateStartX, candidateZ,
                            candidateTargetX, candidateZ, true)) continue;
                    WorldPathfinder.Route candidate = WorldPathfinder.findRoute(
                        candidateStartX, candidateZ, candidateTargetX, candidateZ, true);
                    if (candidate == null) continue;
                    route = candidate;
                    startX = candidateStartX;
                    startZ = candidateZ;
                    targetX = candidateTargetX;
                    targetZ = candidateZ;
                }
            }
        }
        assertNotNull("A* should find a dry route around at least one lake", route);
        assertTrue("the route should contain intermediate waypoints", route.waypointCount() > 0);

        float x = startX;
        float z = startZ;
        float previousX = startX;
        float previousZ = startZ;
        int visited = 0;
        float[] waypoint;
        while ((waypoint = route.waypoint(x, z)) != null && visited++ < 256) {
            x = waypoint[0];
            z = waypoint[1];
            assertTrue("every route waypoint must remain on traversable ground",
                WorldPathfinder.isWalkable(x, z, true));
            assertTrue("smoothed route segments must have clear line of sight",
                WorldPathfinder.hasDirectPath(previousX, previousZ, x, z, true));
            previousX = x;
            previousZ = z;
        }
        assertTrue("the route must terminate", visited < 256);
    }
}
