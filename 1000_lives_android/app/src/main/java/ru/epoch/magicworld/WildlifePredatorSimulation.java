package ru.epoch.magicworld;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

import java.util.Random;
import java.util.HashMap;
import java.util.Map;

/**
 * Autonomous predator packs. This simulation owns hunting decisions while peaceful wildlife
 * remains the prey population; moving predator threat volumes are fed back into prey perception.
 */
final class WildlifePredatorSimulation {
    private static final int PACK_COUNT = 4;
    private static final int PREDATORS_PER_PACK = 2;
    private static final int MAX_PREDATORS = PACK_COUNT * PREDATORS_PER_PACK;
    private static final float HUNT_START_HUNGER = 28f;
    private static final float HUNT_RADIUS = 34f;
    private static final float KILL_DISTANCE = 1.55f;
    private static final long THREAT_ID_BASE = 9_000_000L;

    private static final class Predator {
        long id;
        int packId;
        float x, z, previousX, previousZ, radius, speed, health, hunger, cooldown;
        float heading, previousHeading;
        float targetX, targetZ;
        float blockedSeconds;
        long targetPreyId = -1L;
        boolean alive = true;
    }

    private final WildlifeSimulation prey;
    private final WorldHistoryLog history;
    private final Random random;
    private final Predator[] predators = new Predator[MAX_PREDATORS];
    private final Map<Long, WorldPathfinder.Route> navigationRoutes = new HashMap<>();
    private int count;
    private double worldTimeSeconds;

    WildlifePredatorSimulation(WildlifeSimulation prey, long seed, WorldHistoryLog history) {
        if (prey == null || history == null) throw new IllegalArgumentException("simulation dependencies are required");
        this.prey = prey;
        this.history = history;
        random = new Random(seed);
        createPacks();
    }

    int count() { return count; }
    float x(int index) { return predators[index].x; }
    float z(int index) { return predators[index].z; }
    float renderX(int index, float alpha) { Predator p = predators[index]; float t = Math.max(0f, Math.min(1f, alpha)); return p.previousX + (p.x - p.previousX) * t; }
    float renderZ(int index, float alpha) { Predator p = predators[index]; float t = Math.max(0f, Math.min(1f, alpha)); return p.previousZ + (p.z - p.previousZ) * t; }
    float renderHeading(int index, float alpha) { Predator p = predators[index]; float t = Math.max(0f, Math.min(1f, alpha)); float d = (float)Math.atan2(Math.sin(p.heading - p.previousHeading), Math.cos(p.heading - p.previousHeading)); return p.previousHeading + d * t; }
    float radius(int index) { return predators[index].radius; }
    long id(int index) { return predators[index].id; }
    int packId(int index) { return predators[index].packId; }
    float hunger(int index) { return predators[index].hunger; }
    float heading(int index) { return predators[index].heading; }
    float health(int index) { return predators[index].health; }
    boolean isHunting(int index) { return predators[index].targetPreyId >= 0L; }
    long targetPreyId(int index) { return predators[index].targetPreyId; }

    private void createPacks() {
        if (prey.count() == 0) return;
        for (int pack = 0; pack < PACK_COUNT; pack++) {
            int anchor = pack % Math.max(1, prey.count());
            float anchorX = prey.x(anchor);
            float anchorZ = prey.z(anchor);
            for (int member = 0; member < PREDATORS_PER_PACK && count < MAX_PREDATORS; member++) {
                boolean placed = false;
                for (int attempt = 0; attempt < 36; attempt++) {
                    float angle = random.nextFloat() * (float)(Math.PI * 2.0);
                    float distance = 10f + random.nextFloat() * 8f;
                    float candidateX = anchorX + (float)Math.cos(angle) * distance;
                    float candidateZ = anchorZ + (float)Math.sin(angle) * distance;
                    if (!WildlifeSimulation.isSafePosition(candidateX, candidateZ)) continue;
                    addPredator(candidateX, candidateZ, pack);
                    placed = true;
                    break;
                }
                if (!placed && WildlifeSimulation.isSafePosition(anchorX, anchorZ)) {
                    addPredator(anchorX, anchorZ, pack);
                }
            }
        }
        refreshThreats();
    }

    private void addPredator(float x, float z, int packId) {
        if (count >= MAX_PREDATORS) return;
        Predator predator = new Predator();
        predator.id = count + 1L;
        predator.packId = packId;
        predator.x = x;
        predator.z = z;
        predator.previousX = x;
        predator.previousZ = z;
        predator.radius = 0.82f + random.nextFloat() * 0.16f;
        predator.speed = 2.28f + random.nextFloat() * 0.28f;
        predator.health = 100f;
        predator.hunger = 42f + random.nextFloat() * 22f;
        predator.heading = random.nextFloat() * (float)(Math.PI * 2.0);
        predator.previousHeading = predator.heading;
        choosePatrolTarget(predator);
        predators[count++] = predator;
    }

    void update(float deltaSeconds) {
        float delta = Math.max(0f, finite(deltaSeconds));
        if (delta <= 0f) return;
        worldTimeSeconds += delta;
        for (int i = 0; i < count; i++) {
            Predator predator = predators[i];
            if (!predator.alive) continue;
            predator.previousX = predator.x;
            predator.previousZ = predator.z;
            predator.previousHeading = predator.heading;
            predator.hunger = Math.min(100f, predator.hunger + 0.055f * delta);
            predator.cooldown = Math.max(0f, predator.cooldown - delta);
            if (predator.hunger > 94f) predator.health -= 0.025f * delta;
            if (predator.health <= 0f) {
                predator.alive = false;
                prey.removeThreatZone(threatId(predator));
                navigationRoutes.remove(predator.id);
                history.add((long)worldTimeSeconds, WorldHistoryLog.Type.PREDATOR_DEATH,
                    predator.id, -1L, "Хищник погиб от голода");
                continue;
            }

            if (predator.hunger >= HUNT_START_HUNGER && predator.cooldown <= 0f) {
                if (!prey.isPreyAlive(predator.targetPreyId)) {
                    predator.targetPreyId = findPrey(predator);
                }
                if (predator.targetPreyId >= 0L) {
                    int targetIndex = findPreyIndex(predator.targetPreyId);
                    if (targetIndex >= 0) {
                        predator.targetX = prey.x(targetIndex);
                        predator.targetZ = prey.z(targetIndex);
                        float distance = distance(predator.x, predator.z,
                            predator.targetX, predator.targetZ);
                        if (distance <= KILL_DISTANCE
                            && prey.killByPredator(predator.targetPreyId, predator.id)) {
                            predator.hunger = Math.max(0f, predator.hunger - 66f);
                            predator.cooldown = 18f + random.nextFloat() * 10f;
                            predator.targetPreyId = -1L;
                            choosePatrolTarget(predator);
                        } else {
                            moveToward(predator, predator.targetX, predator.targetZ, delta);
                        }
                    } else {
                        predator.targetPreyId = -1L;
                        choosePatrolTarget(predator);
                    }
                } else {
                    patrol(predator, delta);
                }
            } else {
                predator.targetPreyId = -1L;
                patrol(predator, delta);
            }
        }
        refreshThreats();
        compactDeadPredators();
    }

    private void compactDeadPredators() {
        int write = 0;
        for (int read = 0; read < count; read++) {
            Predator predator = predators[read];
            if (!predator.alive) continue;
            predators[write++] = predator;
        }
        for (int i = write; i < count; i++) predators[i] = null;
        count = write;
    }

    private long findPrey(Predator predator) {
        long bestId = -1L;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < prey.count(); i++) {
            if (!prey.isAlive(i)) continue;
            float distance = distance(predator.x, predator.z, prey.x(i), prey.z(i));
            if (distance > HUNT_RADIUS) continue;
            float vulnerability = prey.health(i) * 0.055f
                - (prey.ageSeconds(i) < 52f ? 5f : 0f);
            float score = distance + vulnerability;
            if (score < bestScore) {
                bestScore = score;
                bestId = prey.id(i);
            }
        }
        return bestId;
    }

    private int findPreyIndex(long preyId) {
        if (preyId < 0L) return -1;
        for (int i = 0; i < prey.count(); i++) {
            if (prey.id(i) == preyId && prey.isAlive(i)) return i;
        }
        return -1;
    }

    private void patrol(Predator predator, float delta) {
        if (distance(predator.x, predator.z, predator.targetX, predator.targetZ) < 2f) {
            choosePatrolTarget(predator);
        }
        moveToward(predator, predator.targetX, predator.targetZ, delta);
    }

    private void choosePatrolTarget(Predator predator) {
        for (int attempt = 0; attempt < 20; attempt++) {
            float angle = predator.heading + (random.nextFloat() - 0.5f) * 2.0f;
            float distance = 10f + random.nextFloat() * 18f;
            float x = predator.x + (float)Math.cos(angle) * distance;
            float z = predator.z + (float)Math.sin(angle) * distance;
            if (WildlifeSimulation.isSafePosition(x, z)) {
                boolean directPath = WorldPathfinder.hasDirectPath(
                    predator.x, predator.z, x, z, true);
                WorldPathfinder.Route route = directPath ? null
                    : WorldPathfinder.findRoute(predator.x, predator.z, x, z, true);
                if (!directPath && route == null) continue;
                predator.targetX = x;
                predator.targetZ = z;
                if (route == null) navigationRoutes.remove(predator.id);
                else navigationRoutes.put(predator.id, route);
                return;
            }
        }
        float phase = (predator.id % 16L) * ((float)Math.PI / 128f);
        for (float distance = 5f; distance <= 29f; distance += 3f) {
            for (int direction = 0; direction < 16; direction++) {
                float angle = phase + direction * ((float)Math.PI / 8f);
                float x = predator.x + (float)Math.cos(angle) * distance;
                float z = predator.z + (float)Math.sin(angle) * distance;
                if (!WildlifeSimulation.isSafePosition(x, z)) continue;
                boolean directPath = WorldPathfinder.hasDirectPath(
                    predator.x, predator.z, x, z, true);
                WorldPathfinder.Route route = directPath ? null
                    : WorldPathfinder.findRoute(predator.x, predator.z, x, z, true);
                if (!directPath && route == null) continue;
                predator.targetX = x;
                predator.targetZ = z;
                if (route == null) navigationRoutes.remove(predator.id);
                else navigationRoutes.put(predator.id, route);
                return;
            }
        }
        navigationRoutes.remove(predator.id);
        predator.targetX = predator.x;
        predator.targetZ = predator.z;
    }

    private void moveToward(Predator predator, float targetX, float targetZ, float delta) {
        float dx = targetX - predator.x;
        float dz = targetZ - predator.z;
        float length = (float)Math.sqrt(dx * dx + dz * dz);
        if (length < 0.001f) {
            navigationRoutes.remove(predator.id);
            return;
        }

        if (!WorldPathfinder.hasDirectPath(predator.x, predator.z, targetX, targetZ, true)) {
            WorldPathfinder.Route route = navigationRoutes.get(predator.id);
            if (route == null || !route.matches(targetX, targetZ, true)) {
                route = WorldPathfinder.findRoute(predator.x, predator.z, targetX, targetZ, true);
                if (route != null) navigationRoutes.put(predator.id, route);
                else navigationRoutes.remove(predator.id);
            }
            if (route == null) {
                predator.blockedSeconds += delta;
                if (predator.blockedSeconds >= 0.75f) {
                    predator.targetPreyId = -1L;
                    predator.cooldown = Math.max(predator.cooldown, 1.5f);
                    choosePatrolTarget(predator);
                    predator.blockedSeconds = 0f;
                }
                return;
            }
            float[] waypoint = route.waypoint(predator.x, predator.z);
            if (waypoint != null) {
                targetX = waypoint[0];
                targetZ = waypoint[1];
                dx = targetX - predator.x;
                dz = targetZ - predator.z;
                length = (float)Math.sqrt(dx * dx + dz * dz);
            } else {
                navigationRoutes.remove(predator.id);
            }
        } else {
            navigationRoutes.remove(predator.id);
        }

        float packX = 0f, packZ = 0f;
        float separationX = 0f, separationZ = 0f;
        int packmates = 0;
        for (int i = 0; i < count; i++) {
            Predator other = predators[i];
            if (other == predator || !other.alive || other.packId != predator.packId) continue;
            packX += other.x;
            packZ += other.z;
            float awayX = predator.x - other.x;
            float awayZ = predator.z - other.z;
            float separationSquared = awayX * awayX + awayZ * awayZ;
            if (separationSquared < 3.2f * 3.2f) {
                float separationDistance;
                if (separationSquared <= 0.0001f) {
                    long pairHash = predator.id * 0x9e3779b97f4a7c15L
                        ^ other.id * 0xbf58476d1ce4e5b9L;
                    float angle = (float)((pairHash >>> 11) * 0x1.0p-53
                        * Math.PI * 2.0);
                    float side = predator.id < other.id ? 1f : -1f;
                    awayX = (float)Math.cos(angle) * side;
                    awayZ = (float)Math.sin(angle) * side;
                    separationDistance = 1f;
                } else {
                    separationDistance = (float)Math.sqrt(separationSquared);
                }
                float strength = (3.2f - separationDistance) / 3.2f;
                separationX += awayX / separationDistance * strength;
                separationZ += awayZ / separationDistance * strength;
            }
            packmates++;
        }
        float steerX = dx / length;
        float steerZ = dz / length;
        if (packmates > 0) {
            float centerX = packX / packmates;
            float centerZ = packZ / packmates;
            float cohesionX = centerX - predator.x;
            float cohesionZ = centerZ - predator.z;
            float cohesionLength = (float)Math.sqrt(
                cohesionX * cohesionX + cohesionZ * cohesionZ);
            if (cohesionLength > 4f) {
                steerX += cohesionX / cohesionLength * 0.12f;
                steerZ += cohesionZ / cohesionLength * 0.12f;
            }
            steerX += separationX * 1.6f;
            steerZ += separationZ * 1.6f;
        }
        float steerLength = (float)Math.sqrt(steerX * steerX + steerZ * steerZ);
        if (steerLength < 0.12f) {
            float separationLength = (float)Math.sqrt(
                separationX * separationX + separationZ * separationZ);
            if (separationLength > 0.2f) {
                steerX = separationX / separationLength;
                steerZ = separationZ / separationLength;
            } else {
                steerX = dx / length;
                steerZ = dz / length;
            }
            steerLength = 1f;
        } else {
            steerX /= steerLength;
            steerZ /= steerLength;
        }
        float step = Math.min(length, predator.speed * delta);
        float nextX = predator.x + steerX * step;
        float nextZ = predator.z + steerZ * step;
        if (!WildlifeSimulation.isSafePosition(nextX, nextZ)) {
            // Try progressively wider steering offsets to route around shorelines and
            // unsuitable terrain instead of repeatedly selecting a target through a barrier.
            float bestScore = -Float.MAX_VALUE;
            float bestX = predator.x;
            float bestZ = predator.z;
            final float[] offsets = { 0.30f, -0.30f, 0.62f, -0.62f,
                0.95f, -0.95f, 1.28f, -1.28f, 1.57f, -1.57f };
            for (float offset : offsets) {
                float cosine = (float)Math.cos(offset);
                float sine = (float)Math.sin(offset);
                float candidateX = predator.x + (steerX * cosine - steerZ * sine) * step;
                float candidateZ = predator.z + (steerX * sine + steerZ * cosine) * step;
                if (!WildlifeSimulation.isSafePosition(candidateX, candidateZ)) continue;
                float progressX = targetX - candidateX;
                float progressZ = targetZ - candidateZ;
                float score = length - (float)Math.sqrt(progressX * progressX + progressZ * progressZ);
                if (score > bestScore) {
                    bestScore = score;
                    bestX = candidateX;
                    bestZ = candidateZ;
                }
            }
            if (bestScore <= -Float.MAX_VALUE * 0.5f) {
                predator.blockedSeconds += delta;
                if (predator.blockedSeconds >= 0.75f) {
                    predator.targetPreyId = -1L;
                    predator.cooldown = Math.max(predator.cooldown, 1.5f);
                    choosePatrolTarget(predator);
                    predator.blockedSeconds = 0f;
                }
                return;
            }
            nextX = bestX;
            nextZ = bestZ;
        }
        float movedX = nextX - predator.x;
        float movedZ = nextZ - predator.z;
        if (!WildlifeSimulation.isSafePosition(nextX, nextZ)) {
            predator.blockedSeconds += delta;
            if (predator.blockedSeconds >= 0.75f) {
                choosePatrolTarget(predator);
                predator.blockedSeconds = 0f;
            }
            return;
        }
        predator.x = nextX;
        predator.z = nextZ;
        predator.blockedSeconds = 0f;
        if (movedX * movedX + movedZ * movedZ > 0.000001f) {
            predator.heading = (float)Math.atan2(movedZ, movedX);
        }
    }

    private void refreshThreats() {
        for (int i = 0; i < count; i++) {
            Predator predator = predators[i];
            long threatId = threatId(predator);
            prey.removeThreatZone(threatId);
            if (!predator.alive) continue;
            try {
                prey.addThreatZone(new WorldDangerZone(threatId,
                    predator.x, predator.z, 4.5f, WorldDangerZone.Kind.PREDATOR));
            } catch (IllegalStateException capacityReached) {
                // External hazard sources keep priority if the shared threat list is full.
            }
        }
    }

    private static long threatId(Predator predator) { return THREAT_ID_BASE + predator.id; }
    private static float distance(float ax, float az, float bx, float bz) {
        float dx = ax - bx, dz = az - bz;
        return (float)Math.sqrt(dx * dx + dz * dz);
    }
    private static float finite(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : value;
    }

    JSONObject snapshot() throws JSONException {
        JSONArray list=new JSONArray();
        for(int i=0;i<count;i++) {
            Predator v=predators[i];
            if (v.alive) list.put(new JSONArray().put(v.id).put(v.packId).put(v.x).put(v.z).put(v.radius)
                .put(v.speed).put(v.health).put(v.hunger).put(v.cooldown).put(v.heading)
                .put(v.targetX).put(v.targetZ).put(v.blockedSeconds).put(v.targetPreyId));
        }
        return new JSONObject().put("list",list).put("time",worldTimeSeconds);
    }

    void restore(JSONObject data) throws JSONException {
        JSONArray list=data.getJSONArray("list");
        if (list.length()>predators.length) throw new JSONException("Population limit");
        worldTimeSeconds=data.getDouble("time");
        count=0;

        for(int i=0;i<list.length();i++) {
            JSONArray a=list.getJSONArray(i);
            Predator v=new Predator();
            v.id=a.getLong(0);
            v.packId=a.getInt(1);
            v.x=(float)a.getDouble(2);
            v.z=(float)a.getDouble(3);
            v.radius=(float)a.getDouble(4);
            v.speed=(float)a.getDouble(5);
            v.health=(float)a.getDouble(6);
            v.hunger=(float)a.getDouble(7);
            v.cooldown=(float)a.getDouble(8);
            v.heading=(float)a.getDouble(9);
            v.targetX=(float)a.getDouble(10);
            v.targetZ=(float)a.getDouble(11);
            v.blockedSeconds=(float)a.getDouble(12);
            v.targetPreyId=a.getLong(13);

            v.previousX=v.x; v.previousZ=v.z; v.previousHeading=v.heading;
            v.alive=true;
            predators[count++]=v;
        }
        refreshThreats();
    }
}
