package ru.epoch.magicworld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight XZ-plane collision world for the first-person player.
 * Static scenery is inserted once while chunks are generated; moving actors
 * are rebuilt separately so updating them never reallocates the static index.
 */
final class FirstPersonCollisionWorld {
    static final float PLAYER_RADIUS = 0.34f;
    private static final float CELL_SIZE = 8f;
    private static final float MAX_COLLIDER_RADIUS = 3.2f;
    private static final int QUERY_REACH = 1;

    private final Map<Long, ArrayList<Collider>> staticCells = new HashMap<>();
    private final Map<Long, ArrayList<Collider>> dynamicCells = new HashMap<>();

    private Collider lastStatic;
    void bindLastStatic(WorldResourceNode node) { lastStatic.node = node; }

    void clearStatic() { staticCells.clear(); }

    void addStaticCircle(float x, float z, float radius) {
        addCircle(staticCells, x, z, radius, Float.POSITIVE_INFINITY);
    }

    void addStaticCircle(float x, float z, float radius, float obstacleHeight) {
        addCircle(staticCells, x, z, radius, obstacleHeight);
    }

    void addStaticCapsule(float ax, float az, float bx, float bz, float radius) {
        addCapsule(staticCells, ax, az, bx, bz, radius, Float.POSITIVE_INFINITY);
    }

    void addStaticCapsule(float ax, float az, float bx, float bz, float radius,
                          float obstacleHeight) {
        addCapsule(staticCells, ax, az, bx, bz, radius, obstacleHeight);
    }

    void beginDynamicUpdate() {
        dynamicCells.clear();
    }

    void addDynamicCircle(float x, float z, float radius) {
        addCircle(dynamicCells, x, z, radius, 1.65f);
    }

    float[] move(float x, float z, float deltaX, float deltaZ) {
        return move(x, z, deltaX, deltaZ, 0f);
    }

    float[] move(float x, float z, float deltaX, float deltaZ, float playerHeight) {
        float distance = (float)Math.sqrt(deltaX * deltaX + deltaZ * deltaZ);
        int steps = Math.max(1, (int)Math.ceil(distance / 0.18f));
        float stepX = deltaX / steps;
        float stepZ = deltaZ / steps;
        for (int i = 0; i < steps; i++) {
            if (canOccupy(x + stepX, z + stepZ, playerHeight)) {
                x += stepX;
                z += stepZ;
                continue;
            }
            // Resolve axes independently to slide along walls and tree trunks.
            boolean movedX = canOccupy(x + stepX, z, playerHeight);
            if (movedX) x += stepX;
            boolean movedZ = canOccupy(x, z + stepZ, playerHeight);
            if (movedZ) z += stepZ;
        }
        return new float[] {x, z};
    }

    boolean canOccupy(float x, float z) {
        return canOccupy(x, z, 0f);
    }

    boolean canOccupy(float x, float z, float playerHeight) {
        int cellX = cell(x);
        int cellZ = cell(z);
        for (int dz = -QUERY_REACH; dz <= QUERY_REACH; dz++) {
            for (int dx = -QUERY_REACH; dx <= QUERY_REACH; dx++) {
                long key = key(cellX + dx, cellZ + dz);
                if (collides(staticCells.get(key), x, z, playerHeight)
                    || collides(dynamicCells.get(key), x, z, playerHeight)) return false;
            }
        }
        return true;
    }

    float[] findFreePosition(float x, float z) {
        if (canOccupy(x, z)) return new float[] {x, z};
        for (float radius = 0.5f; radius <= 12f; radius += 0.5f) {
            int samples = Math.max(12, (int)Math.ceil(radius * 5f));
            for (int i = 0; i < samples; i++) {
                float angle = (float)(Math.PI * 2.0 * i / samples);
                float candidateX = x + (float)Math.cos(angle) * radius;
                float candidateZ = z + (float)Math.sin(angle) * radius;
                if (canOccupy(candidateX, candidateZ)) {
                    return new float[] {candidateX, candidateZ};
                }
            }
        }
        return new float[] {x, z};
    }

    private boolean collides(ArrayList<Collider> colliders, float x, float z,
                             float playerHeight) {
        if (colliders == null) return false;
        for (int i = 0; i < colliders.size(); i++) {
            Collider c = colliders.get(i);
            if (playerHeight >= c.height || (c.node != null && c.node.isDepleted())) continue;
            float radius = PLAYER_RADIUS + c.radius;
            float dx;
            float dz;
            if (c.segment) {
                float sx = c.bx - c.ax;
                float sz = c.bz - c.az;
                float lengthSquared = sx * sx + sz * sz;
                float t = lengthSquared <= 0.000001f ? 0f
                    : Math.max(0f, Math.min(1f,
                        ((x - c.ax) * sx + (z - c.az) * sz) / lengthSquared));
                dx = x - (c.ax + sx * t);
                dz = z - (c.az + sz * t);
            } else {
                dx = x - c.x;
                dz = z - c.z;
            }
            if (dx * dx + dz * dz < radius * radius) return true;
        }
        return false;
    }

    private void addCircle(Map<Long, ArrayList<Collider>> cells,
                           float x, float z, float radius, float obstacleHeight) {
        if (!(radius > 0f)) return;
        put(cells, cell(x), cell(z), new Collider(x, z, radius, obstacleHeight));
    }

    private void addCapsule(Map<Long, ArrayList<Collider>> cells,
                            float ax, float az, float bx, float bz, float radius,
                            float obstacleHeight) {
        if (!(radius > 0f)) return;
        Collider collider = new Collider(ax, az, bx, bz, radius, obstacleHeight);
        int minX = cell(Math.min(ax, bx) - radius);
        int maxX = cell(Math.max(ax, bx) + radius);
        int minZ = cell(Math.min(az, bz) - radius);
        int maxZ = cell(Math.max(az, bz) + radius);
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) put(cells, x, z, collider);
        }
    }

    private void put(Map<Long, ArrayList<Collider>> cells,
                     int x, int z, Collider collider) {
        long key = key(x, z);
        ArrayList<Collider> bucket = cells.get(key);
        if (bucket == null) {
            bucket = new ArrayList<>();
            cells.put(key, bucket);
        }
        if (cells == staticCells) lastStatic = collider;
        bucket.add(collider);
    }

    private static int cell(float value) {
        return (int)Math.floor(value / CELL_SIZE);
    }

    private static long key(int x, int z) {
        return ((long)x << 32) ^ (z & 0xffffffffL);
    }

    private static final class Collider {
        final float x, z, ax, az, bx, bz, radius, height;
        WorldResourceNode node;
        final boolean segment;

        Collider(float x, float z, float radius, float height) {
            this.x = x;
            this.z = z;
            this.ax = this.bx = x;
            this.az = this.bz = z;
            this.radius = radius;
            this.height = height;
            this.segment = false;
        }

        Collider(float ax, float az, float bx, float bz, float radius, float height) {
            this.x = (ax + bx) * 0.5f;
            this.z = (az + bz) * 0.5f;
            this.ax = ax;
            this.az = az;
            this.bx = bx;
            this.bz = bz;
            this.radius = radius;
            this.height = height;
            this.segment = true;
        }
    }
}
