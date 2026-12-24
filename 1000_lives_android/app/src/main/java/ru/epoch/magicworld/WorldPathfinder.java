package ru.epoch.magicworld;

import java.util.ArrayList;
import java.util.Collections;

/**
 * Shared terrain-aware grid pathfinder for autonomous world agents.
 * The map is sampled once; A* is only requested when a direct route is obstructed.
 */
final class WorldPathfinder {
    private static final float CELL_SIZE = 6f;
    private static final int GRID_X = (int)Math.ceil(MapGeography.MAP_WIDTH / CELL_SIZE);
    private static final int GRID_Z = (int)Math.ceil(MapGeography.MAP_DEPTH / CELL_SIZE);
    private static final int NODE_COUNT = GRID_X * GRID_Z;
    private static final float HALF_X = MapGeography.MAP_WIDTH * 0.5f;
    private static final float HALF_Z = MapGeography.MAP_DEPTH * 0.5f;
    private static final boolean[] HUMAN_WALKABLE = new boolean[NODE_COUNT];
    private static final boolean[] WILDLIFE_WALKABLE = new boolean[NODE_COUNT];
    private static final int[] DX = {-1, 0, 1, -1, 1, -1, 0, 1};
    private static final int[] DZ = {-1, -1, -1, 0, 0, 1, 1, 1};

    static {
        for (int z = 0; z < GRID_Z; z++) {
            for (int x = 0; x < GRID_X; x++) {
                float worldX = worldX(x);
                float worldZ = worldZ(z);
                int index = index(x, z);
                boolean humanInside = Math.abs(worldX) <= HALF_X - 3f
                    && Math.abs(worldZ) <= HALF_Z - 3f;
                boolean wildlifeInside = Math.abs(worldX) <= HALF_X - 8f
                    && Math.abs(worldZ) <= HALF_Z - 8f;
                boolean dry = !MapGeography.isWater(worldX, worldZ)
                    && MapGeography.riftDepthAt(worldX, worldZ) < 0.55f;
                HUMAN_WALKABLE[index] = humanInside && dry;
                BiomeMap.Biome biome = MapGeography.biomeAt(worldX, worldZ);
                WILDLIFE_WALKABLE[index] = wildlifeInside && dry
                    && (biome == BiomeMap.Biome.PLAINS
                        || biome == BiomeMap.Biome.FOREST
                        || biome == BiomeMap.Biome.SWAMP)
                    && MapGeography.desertInfluenceAt(worldX, worldZ) <= 0.18f;
            }
        }
    }

    private WorldPathfinder() { }

    static boolean isWalkable(float x, float z, boolean wildlife) {
        int gx = gridX(x), gz = gridZ(z);
        if (!inside(gx, gz)) return false;
        return (wildlife ? WILDLIFE_WALKABLE : HUMAN_WALKABLE)[index(gx, gz)];
    }

    static boolean hasDirectPath(float fromX, float fromZ, float toX, float toZ,
                                 boolean wildlife) {
        if (!isWalkable(fromX, fromZ, wildlife) || !isWalkable(toX, toZ, wildlife)) return false;
        float dx = toX - fromX, dz = toZ - fromZ;
        float length = (float)Math.sqrt(dx * dx + dz * dz);
        int samples = Math.max(1, (int)Math.ceil(length / (CELL_SIZE * 0.35f)));
        for (int i = 1; i <= samples; i++) {
            float t = (float)i / samples;
            if (!isWalkable(fromX + dx * t, fromZ + dz * t, wildlife)) return false;
        }
        return true;
    }

    static Route findRoute(float fromX, float fromZ, float toX, float toZ,
                           boolean wildlife) {
        boolean[] walkable = wildlife ? WILDLIFE_WALKABLE : HUMAN_WALKABLE;
        int start = nearestWalkable(gridX(fromX), gridZ(fromZ), walkable);
        int goal = nearestWalkable(gridX(toX), gridZ(toZ), walkable);
        if (start < 0 || goal < 0 || start == goal) return null;

        float[] gScore = new float[NODE_COUNT];
        java.util.Arrays.fill(gScore, Float.POSITIVE_INFINITY);
        int[] parent = new int[NODE_COUNT];
        java.util.Arrays.fill(parent, -1);
        boolean[] closed = new boolean[NODE_COUNT];
        int[] heap = new int[NODE_COUNT];
        int[] heapPosition = new int[NODE_COUNT];
        java.util.Arrays.fill(heapPosition, -1);
        float[] heapScore = new float[NODE_COUNT];
        int heapSize = 0;

        gScore[start] = 0f;
        heapSize = pushOrDecrease(heap, heapPosition, heapScore, heapSize,
            start, heuristic(start, goal));

        while (heapSize > 0) {
            int current = heap[0];
            heapPosition[current] = -1;
            heapSize = pop(heap, heapPosition, heapScore, heapSize);
            if (current == goal) {
                ArrayList<Integer> reversed = new ArrayList<>();
                int cursor = goal;
                while (cursor != start && cursor >= 0) {
                    reversed.add(cursor);
                    cursor = parent[cursor];
                }
                if (cursor != start) return null;
                Collections.reverse(reversed);
                // String-pull the A* cell chain: keep the farthest visible waypoint and
                // remove unnecessary 45-degree/90-degree turns on otherwise clear ground.
                ArrayList<Float> smoothX = new ArrayList<>();
                ArrayList<Float> smoothZ = new ArrayList<>();
                float anchorX = fromX;
                float anchorZ = fromZ;
                int anchorIndex = -1;
                while (anchorIndex < reversed.size() - 1) {
                    int bestIndex = anchorIndex + 1;
                    for (int candidate = reversed.size() - 1;
                         candidate > anchorIndex; candidate--) {
                        int node = reversed.get(candidate);
                        float candidateX = worldX(node % GRID_X);
                        float candidateZ = worldZ(node / GRID_X);
                        if (hasDirectPath(anchorX, anchorZ, candidateX, candidateZ, wildlife)) {
                            bestIndex = candidate;
                            break;
                        }
                    }
                    int bestNode = reversed.get(bestIndex);
                    anchorX = worldX(bestNode % GRID_X);
                    anchorZ = worldZ(bestNode / GRID_X);
                    smoothX.add(anchorX);
                    smoothZ.add(anchorZ);
                    anchorIndex = bestIndex;
                }
                float[] xs = new float[smoothX.size()];
                float[] zs = new float[smoothZ.size()];
                for (int i = 0; i < smoothX.size(); i++) {
                    xs[i] = smoothX.get(i);
                    zs[i] = smoothZ.get(i);
                }
                return new Route(xs, zs, gridX(toX), gridZ(toZ), wildlife);
            }
            if (closed[current]) continue;
            closed[current] = true;
            int cx = current % GRID_X;
            int cz = current / GRID_X;
            for (int direction = 0; direction < DX.length; direction++) {
                int nx = cx + DX[direction];
                int nz = cz + DZ[direction];
                if (!inside(nx, nz)) continue;
                int next = index(nx, nz);
                if (!walkable[next] || closed[next]) continue;
                if (DX[direction] != 0 && DZ[direction] != 0) {
                    if (!walkable[index(cx + DX[direction], cz)]
                        || !walkable[index(cx, cz + DZ[direction])]) continue;
                }
                float step = DX[direction] == 0 || DZ[direction] == 0 ? 1f : 1.41421356f;
                float tentative = gScore[current] + step;
                if (tentative >= gScore[next]) continue;
                parent[next] = current;
                gScore[next] = tentative;
                heapSize = pushOrDecrease(heap, heapPosition, heapScore, heapSize,
                    next, tentative + heuristic(next, goal));
            }
        }
        return null;
    }

    private static int nearestWalkable(int x, int z, boolean[] walkable) {
        if (inside(x, z) && walkable[index(x, z)]) return index(x, z);
        for (int radius = 1; radius <= 5; radius++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dx = -radius; dx <= radius; dx++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) continue;
                    int nx = x + dx, nz = z + dz;
                    if (inside(nx, nz) && walkable[index(nx, nz)]) return index(nx, nz);
                }
            }
        }
        return -1;
    }

    private static float heuristic(int first, int second) {
        int dx = Math.abs(first % GRID_X - second % GRID_X);
        int dz = Math.abs(first / GRID_X - second / GRID_X);
        int diagonal = Math.min(dx, dz);
        return diagonal * 1.41421356f + Math.max(dx, dz) - diagonal;
    }

    private static int pushOrDecrease(int[] heap, int[] positions, float[] scores,
                                      int size, int node, float score) {
        int position = positions[node];
        if (position < 0) {
            position = size++;
            heap[position] = node;
            positions[node] = position;
        }
        scores[node] = score;
        while (position > 0) {
            int parent = (position - 1) >>> 1;
            int parentNode = heap[parent];
            if (scores[parentNode] <= score) break;
            heap[position] = parentNode;
            positions[parentNode] = position;
            position = parent;
        }
        heap[position] = node;
        positions[node] = position;
        return size;
    }

    private static int pop(int[] heap, int[] positions, float[] scores, int size) {
        int last = heap[--size];
        if (size == 0) return 0;
        int position = 0;
        while (true) {
            int left = position * 2 + 1;
            if (left >= size) break;
            int right = left + 1;
            int child = right < size && scores[heap[right]] < scores[heap[left]]
                ? right : left;
            if (scores[last] <= scores[heap[child]]) break;
            heap[position] = heap[child];
            positions[heap[position]] = position;
            position = child;
        }
        heap[position] = last;
        positions[last] = position;
        return size;
    }

    private static int gridX(float x) {
        return (int)Math.floor((x + HALF_X) / CELL_SIZE);
    }
    private static int gridZ(float z) {
        return (int)Math.floor((z + HALF_Z) / CELL_SIZE);
    }
    private static float worldX(int x) { return -HALF_X + (x + 0.5f) * CELL_SIZE; }
    private static float worldZ(int z) { return -HALF_Z + (z + 0.5f) * CELL_SIZE; }
    private static int index(int x, int z) { return z * GRID_X + x; }
    private static boolean inside(int x, int z) {
        return x >= 0 && x < GRID_X && z >= 0 && z < GRID_Z;
    }

    static final class Route {
        private final float[] xs, zs;
        private final int targetCellX, targetCellZ;
        private final boolean wildlife;
        private int cursor;

        Route(float[] xs, float[] zs, int targetCellX, int targetCellZ, boolean wildlife) {
            this.xs = xs;
            this.zs = zs;
            this.targetCellX = targetCellX;
            this.targetCellZ = targetCellZ;
            this.wildlife = wildlife;
        }

        boolean matches(float targetX, float targetZ, boolean wildlife) {
            return this.wildlife == wildlife
                && targetCellX == gridX(targetX) && targetCellZ == gridZ(targetZ);
        }

        boolean complete() { return cursor >= xs.length; }

        float[] waypoint(float x, float z) {
            while (cursor < xs.length) {
                float dx = xs[cursor] - x;
                float dz = zs[cursor] - z;
                if (dx * dx + dz * dz > 2.4f * 2.4f) break;
                cursor++;
            }
            if (complete()) return null;
            return new float[] { xs[cursor], zs[cursor] };
        }

        int waypointCount() { return xs.length; }
    }
}
