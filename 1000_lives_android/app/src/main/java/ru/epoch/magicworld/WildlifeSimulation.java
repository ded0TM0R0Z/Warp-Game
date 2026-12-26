package ru.epoch.magicworld;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

import java.util.Random;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight autonomous peaceful wildlife.
 * Animals roam in small herds, graze, rest, keep personal space and reroute around water,
 * the canyon, mountains and the desert transition zone.
 */
final class WildlifeSimulation {
    static final int INITIAL_ANIMAL_COUNT = 64;
    static final int MAX_ANIMAL_COUNT = 96;
    private static final int HERD_COUNT = 8;
    static final int WANDERING = 0;
    static final int GRAZING = 1;
    static final int RESTING = 2;
    static final int ALERT = 3;
    private static final float OLD_AGE_SECONDS = 2400f;
    private static final float STARVATION_THRESHOLD = 8f;
    private static final float[] SPECIES_SPEED = {1.12f, 0.94f, 0.76f, 1.04f};
    private static final float[] SPECIES_GRAZING = {0.78f, 0.92f, 1.16f, 0.86f};
    private static final float[] SPECIES_METABOLISM = {0.92f, 1.02f, 1.14f, 0.98f};
    private static final float[] SPECIES_MATURITY = {82f, 96f, 128f, 90f};
    private static final float[] SPECIES_GESTATION = {42f, 48f, 62f, 46f};

    private static final float HALF_WORLD = MapGeography.MAP_WIDTH * 0.5f;
    private static final float EDGE_MARGIN = 8f;
    private static final float MIN_NEIGHBOR_DISTANCE = 1.35f;
    private static final float SIMULATION_STEP_SECONDS = 1f / 30f;
    private static final int MAX_STEPS_PER_UPDATE = 8;

    private final Animal[] animals = new Animal[MAX_ANIMAL_COUNT];
    private final float[] herdCenterX = new float[HERD_COUNT];
    private final float[] herdCenterZ = new float[HERD_COUNT];
    private final int[] herdPopulation = new int[HERD_COUNT];
    private final Random random;
    private final WorldHistoryLog history = new WorldHistoryLog(1024);
    private final ArrayList<WorldDangerZone> threats = new ArrayList<>();
    private final Map<Long, Long> perceivedThreats = new HashMap<>();
    private final Map<Long, WorldPathfinder.Route> navigationRoutes = new HashMap<>();
    private final WildlifePredatorSimulation predators;
    private int count;
    private double worldTimeSeconds;
    private long nextAnimalId = 1L;
    private long lastUpdateRealtimeMs = Long.MIN_VALUE;
    private float updateAccumulator;

    WildlifeSimulation(int seed) {
        random = new Random(seed ^ 0x6a09e667);
        createHerds();
        predators = new WildlifePredatorSimulation(this, seed ^ 0x510e527f, history);
    }

    int count() { return count; }
    int predatorCount() { return predators.count(); }
    float predatorX(int index) { return predators.x(index); }
    float predatorZ(int index) { return predators.z(index); }
    float predatorRenderX(int index) { return predators.renderX(index, interpolationAlpha()); }
    float predatorRenderZ(int index) { return predators.renderZ(index, interpolationAlpha()); }
    float predatorRenderHeading(int index) { return predators.renderHeading(index, interpolationAlpha()); }
    float predatorRadius(int index) { return predators.radius(index); }
    float predatorHeading(int index) { return predators.heading(index); }
    long predatorId(int index) { return predators.id(index); }
    int predatorPackId(int index) { return predators.packId(index); }
    float predatorHunger(int index) { return predators.hunger(index); }
    float predatorHealth(int index) { return predators.health(index); }
    boolean predatorIsHunting(int index) { return predators.isHunting(index); }
    long predatorTargetPreyId(int index) { return predators.targetPreyId(index); }

    /** Called by the autonomous predator simulation after a successful chase. */
    boolean killByPredator(long preyId, long predatorId) {
        for (int i = 0; i < count; i++) {
            Animal prey = animals[i];
            if (prey.id != preyId || !prey.alive) continue;
            prey.alive = false;
            perceivedThreats.remove(prey.id);
            history.add((long)worldTimeSeconds, WorldHistoryLog.Type.WILDLIFE_DEATH,
                prey.id, predatorId, "Животное стало добычей хищника");
            history.add((long)worldTimeSeconds, WorldHistoryLog.Type.PREDATION,
                predatorId, prey.id, "Хищник успешно добыл пищу");
            return true;
        }
        return false;
    }

    /** Returns -1 for a miss, 0 for a hit or the one-time kill reward. */
    int strike(float x,float z,float yaw,float range,int damage) {
        int target=-1;
        float best=range*range;
        for(int i=0;i<count;i++) {
            Animal a=animals[i];
            if (!a.alive) continue;
            float dx=a.x-x, dz=a.z-z, d=dx*dx+dz*dz;
            float forward=dx*(float)Math.sin(yaw)-dz*(float)Math.cos(yaw);
            if (d>=best || forward<0 || d-forward*forward>1.0f+d*.012f) continue;
            if (!WorldPathfinder.hasDirectPath(x,z,a.x,a.z,false)) continue;
            best=d; target=i;
        }
        if (target<0 || damage<=0) return -1;
        Animal a=animals[target];
        a.health-=damage;
        if (a.health>0) {
            a.state=ALERT;
            a.stateTimer=2f;
            a.targetX=a.x+(a.x-x)*2f;
            a.targetZ=a.z+(a.z-z)*2f;
            return 0;
        }
        a.alive=false;
        perceivedThreats.remove(a.id);
        history.add((long)worldTimeSeconds,WorldHistoryLog.Type.WILDLIFE_DEATH,a.id,-1,"Охота игрока");
        compactDeadAnimals();
        return 40+10*a.species;
    }

    boolean isPreyAlive(long preyId) {
        for (int i = 0; i < count; i++) {
            if (animals[i].id == preyId) return animals[i].alive;
        }
        return false;
    }

    void addThreatZone(WorldDangerZone threat) {
        if (threat == null) throw new IllegalArgumentException("threat zone is required");
        for (WorldDangerZone existing : threats) {
            if (existing.id() == threat.id()) throw new IllegalArgumentException("duplicate threat zone id");
        }
        if (threats.size() >= WorldDangerZone.MAX_ZONES_PER_SIMULATION) {
            throw new IllegalStateException("wildlife threat capacity reached");
        }
        threats.add(threat);
    }
    boolean removeThreatZone(long threatId) {
        for (int i = 0; i < threats.size(); i++) {
            if (threats.get(i).id() == threatId) {
                threats.remove(i);
                return true;
            }
        }
        return false;
    }
    WorldHistoryLog history() { return history; }
    long worldTimeSeconds() { return (long)worldTimeSeconds; }
    float x(int index) { return animals[index].x; }
    float z(int index) { return animals[index].z; }
    float renderX(int index) { Animal animal = animals[index]; float a = interpolationAlpha(); return animal.previousX + (animal.x - animal.previousX) * a; }
    float renderZ(int index) { Animal animal = animals[index]; float a = interpolationAlpha(); return animal.previousZ + (animal.z - animal.previousZ) * a; }
    float renderHeading(int index) { Animal animal = animals[index]; float a = interpolationAlpha(); float d = (float)Math.atan2(Math.sin(animal.heading - animal.previousHeading), Math.cos(animal.heading - animal.previousHeading)); return animal.previousHeading + d * a; }
    float interpolationAlpha() { return Math.max(0f, Math.min(1f, updateAccumulator / SIMULATION_STEP_SECONDS)); }
    float radius(int index) { return animals[index].radius; }
    int colorIndex(int index) { return animals[index].colorIndex; }
    int species(int index) { return animals[index].species; }
    int herdId(int index) { return animals[index].herdId; }
    int state(int index) { return animals[index].state; }
    float heading(int index) { return animals[index].heading; }
    float velocityX(int index) { return animals[index].velocityX; }
    float velocityZ(int index) { return animals[index].velocityZ; }
    float ageSeconds(int index) { return animals[index].ageSeconds; }
    float foodReserve(int index) { return animals[index].foodReserve; }
    float health(int index) { return animals[index].health; }
    boolean isAlive(int index) { return animals[index].alive; }
    long id(int index) { return animals[index].id; }
    long motherId(int index) { return animals[index].motherId; }

    static boolean isSafePosition(float x, float z) {
        if (x < -HALF_WORLD + EDGE_MARGIN || x > HALF_WORLD - EDGE_MARGIN
            || z < -HALF_WORLD + EDGE_MARGIN || z > HALF_WORLD - EDGE_MARGIN) return false;

        BiomeMap.Biome biome = MapGeography.biomeAt(x, z);
        if (biome != BiomeMap.Biome.PLAINS
            && biome != BiomeMap.Biome.FOREST
            && biome != BiomeMap.Biome.SWAMP) return false;
        if (MapGeography.desertInfluenceAt(x, z) > 0.18f) return false;
        return MapGeography.riftDepthAt(x, z) < 0.55f;
    }

    private void createHerds() {
        final int herdCount = HERD_COUNT;
        final int membersPerHerd = INITIAL_ANIMAL_COUNT / herdCount;
        float[] herdX = new float[herdCount];
        float[] herdZ = new float[herdCount];
        int herdsCreated = 0;

        for (int herd = 0; herd < herdCount; herd++) {
            float anchorX = 0f;
            float anchorZ = 0f;
            boolean foundAnchor = false;
            for (int attempt = 0; attempt < 900; attempt++) {
                float candidateX = (random.nextFloat() * 2f - 1f) * (HALF_WORLD - 20f);
                float candidateZ = (random.nextFloat() * 2f - 1f) * (HALF_WORLD - 20f);
                if (!isSafePosition(candidateX, candidateZ)) continue;
                boolean tooClose = false;
                for (int existing = 0; existing < herdsCreated; existing++) {
                    float dx = candidateX - herdX[existing];
                    float dz = candidateZ - herdZ[existing];
                    if (dx * dx + dz * dz < 42f * 42f) {
                        tooClose = true;
                        break;
                    }
                }
                if (tooClose) continue;
                anchorX = candidateX;
                anchorZ = candidateZ;
                foundAnchor = true;
                break;
            }
            if (!foundAnchor) continue;
            herdX[herdsCreated] = anchorX;
            herdZ[herdsCreated] = anchorZ;
            herdsCreated++;

            for (int member = 0; member < membersPerHerd && count < INITIAL_ANIMAL_COUNT; member++) {
                boolean placed = false;
                for (int attempt = 0; attempt < 28; attempt++) {
                    float angle = random.nextFloat() * (float)(Math.PI * 2.0);
                    float distance = member == 0 ? 0.35f : 1.6f + random.nextFloat() * 5.2f;
                    float candidateX = anchorX + (float)Math.cos(angle) * distance;
                    float candidateZ = anchorZ + (float)Math.sin(angle) * distance;
                    if (!isSafePosition(candidateX, candidateZ)
                        || overlapsExisting(candidateX, candidateZ, MIN_NEIGHBOR_DISTANCE)) continue;
                    addAnimal(candidateX, candidateZ, herd, herd % 4);
                    placed = true;
                    break;
                }
                if (!placed && isSafePosition(anchorX, anchorZ)
                    && !overlapsExisting(anchorX, anchorZ, MIN_NEIGHBOR_DISTANCE)) {
                    addAnimal(anchorX, anchorZ, herd, herd % 4);
                }
            }
        }

        for (int attempt = 0; attempt < 5000 && count < INITIAL_ANIMAL_COUNT; attempt++) {
            float x = (random.nextFloat() * 2f - 1f) * (HALF_WORLD - 20f);
            float z = (random.nextFloat() * 2f - 1f) * (HALF_WORLD - 20f);
            if (!isSafePosition(x, z) || overlapsExisting(x, z, 2.0f)) continue;
            int herd = Math.min(herdCount - 1, count / membersPerHerd);
            addAnimal(x, z, herd, herd % 4);
        }
    }

    private void addAnimal(float x, float z, int herd, int color) {
        if (count >= animals.length) return;
        Animal animal = new Animal();
        animal.x = x;
        animal.z = z;
        animal.previousX = x;
        animal.previousZ = z;
        animal.herdId = herd;
        animal.colorIndex = color;
        animal.species = Math.abs(color) % SPECIES_SPEED.length;
        animal.radius = 0.52f + random.nextFloat() * 0.18f;
        animal.walkSpeed = (0.85f + random.nextFloat() * 0.62f) * SPECIES_SPEED[animal.species];
        animal.id = nextAnimalId++;
        animal.sex = random.nextBoolean() ? 1 : 0;
        animal.health = 100f;
        animal.alive = true;
        animal.ageSeconds = 35f + random.nextFloat() * 180f;
        animal.foodReserve = 38f + random.nextFloat() * 38f;
        animal.reproductionCooldown = 8f + random.nextFloat() * 28f;
        animal.heading = random.nextFloat() * (float)(Math.PI * 2.0);
        animal.previousHeading = animal.heading;
        animal.state = WANDERING;
        animal.stateTimer = 9f + random.nextFloat() * 7f;
        animals[count++] = animal;
        chooseTarget(animal);
    }

    private boolean overlapsExisting(float x, float z, float minimumDistance) {
        float minimumSquared = minimumDistance * minimumDistance;
        for (int i = 0; i < count; i++) {
            if (!animals[i].alive) continue;
            float dx = x - animals[i].x;
            float dz = z - animals[i].z;
            if (dx * dx + dz * dz < minimumSquared) return true;
        }
        return false;
    }

    void update(long realtimeNowMs) {
        if (lastUpdateRealtimeMs == Long.MIN_VALUE) {
            lastUpdateRealtimeMs = realtimeNowMs;
            return;
        }
        long elapsed = Math.max(0L, realtimeNowMs - lastUpdateRealtimeMs);
        lastUpdateRealtimeMs = realtimeNowMs;
        // A bounded 30 Hz fixed step avoids frame-rate-dependent animal speeds and visible
        // position jumps. Large background gaps are intentionally discarded.
        updateAccumulator = Math.min(SIMULATION_STEP_SECONDS * MAX_STEPS_PER_UPDATE,
            updateAccumulator + Math.min(0.25f, elapsed / 1000f));
        int steps = 0;
        while (updateAccumulator >= SIMULATION_STEP_SECONDS && steps < MAX_STEPS_PER_UPDATE) {
            worldTimeSeconds += SIMULATION_STEP_SECONDS;
            rebuildHerdCenters();
            for (int i = 0; i < count; i++) updateAnimal(i, SIMULATION_STEP_SECONDS);
            predators.update(SIMULATION_STEP_SECONDS);
            compactDeadAnimals();
            updateAccumulator -= SIMULATION_STEP_SECONDS;
            steps++;
        }
    }

    private void updateAnimal(int index, float deltaSeconds) {
        Animal animal = animals[index];
        if (!animal.alive) return;
        animal.previousX = animal.x;
        animal.previousZ = animal.z;
        animal.previousHeading = animal.heading;
        animal.ageSeconds += deltaSeconds;
        animal.foodReserve = Math.max(0f, animal.foodReserve
            - 0.026f * SPECIES_METABOLISM[animal.species] * deltaSeconds);
        if (animal.ageSeconds >= OLD_AGE_SECONDS) animal.health -= 0.035f * deltaSeconds;
        if (animal.foodReserve < STARVATION_THRESHOLD) {
            animal.health -= (STARVATION_THRESHOLD - animal.foodReserve) * 0.025f * deltaSeconds;
        } else if (animal.foodReserve > 35f) {
            animal.health = Math.min(100f, animal.health + 0.012f * deltaSeconds);
        }
        if (animal.health <= 0f) {
            animal.alive = false;
            perceivedThreats.remove(animal.id);
            history.add((long)worldTimeSeconds, WorldHistoryLog.Type.WILDLIFE_DEATH,
                animal.id, animal.motherId, "Животное погибло");
            return;
        }
        if (animal.ageSeconds < 52f && animal.motherId >= 0L) {
            Animal mother = findAnimal(animal.motherId);
            if (mother != null && mother.alive) {
                float dx = mother.x - animal.x;
                float dz = mother.z - animal.z;
                float distance = (float)Math.sqrt(dx * dx + dz * dz);
                if (distance > 2.6f) {
                    animal.targetX = mother.x;
                    animal.targetZ = mother.z;
                    animal.state = WANDERING;
                    animal.stateTimer = Math.max(animal.stateTimer, 0.5f);
                }
            }
        }
        WorldDangerZone threat = nearestThreat(animal);
        if (threat == null) {
            perceivedThreats.remove(animal.id);
        } else {
            Long previousThreat = perceivedThreats.put(animal.id, threat.id());
            if (previousThreat == null || previousThreat.longValue() != threat.id()) {
                history.add((long)worldTimeSeconds, WorldHistoryLog.Type.DANGER_AVOIDED,
                    animal.id, threat.id(), "Стадо замечает " + threat.label() + " и отступает");
            }
            float fleeX = animal.x - threat.x();
            float fleeZ = animal.z - threat.z();
            float fleeLength = (float)Math.sqrt(fleeX * fleeX + fleeZ * fleeZ);
            if (fleeLength < 0.001f) {
                fleeX = (animal.id & 1L) == 0L ? 1f : -1f;
                fleeZ = 0.5f;
                fleeLength = (float)Math.sqrt(fleeX * fleeX + fleeZ * fleeZ);
            }
            animal.targetX = animal.x + fleeX / fleeLength * 28f;
            animal.targetZ = animal.z + fleeZ / fleeLength * 28f;
            animal.state = ALERT;
            animal.stateTimer = 1.6f;
        }
        animal.reproductionCooldown = Math.max(0f, animal.reproductionCooldown - deltaSeconds);
        if (animal.pregnancyTimer > 0f) {
            animal.pregnancyTimer -= deltaSeconds;
            if (animal.pregnancyTimer <= 0f) giveBirth(animal);
        }
        animal.stateTimer -= deltaSeconds;

        if (animal.state == GRAZING || animal.state == RESTING) {
            animal.velocityX = 0f;
            animal.velocityZ = 0f;
            if (animal.state == GRAZING) {
                animal.foodReserve = Math.min(100f, animal.foodReserve
                    + 0.82f * SPECIES_GRAZING[animal.species] * deltaSeconds);
                tryStartReproduction(animal);
            }
            if (animal.stateTimer <= 0f) beginWander(animal);
            return;
        }

        float targetDx = animal.targetX - animal.x;
        float targetDz = animal.targetZ - animal.z;
        float targetDistance = (float)Math.sqrt(targetDx * targetDx + targetDz * targetDz);
        if (!WorldPathfinder.hasDirectPath(animal.x, animal.z,
            animal.targetX, animal.targetZ, true)) {
            WorldPathfinder.Route route = navigationRoutes.get(animal.id);
            if (route == null || !route.matches(animal.targetX, animal.targetZ, true)) {
                route = WorldPathfinder.findRoute(animal.x, animal.z,
                    animal.targetX, animal.targetZ, true);
                if (route != null) navigationRoutes.put(animal.id, route);
                else navigationRoutes.remove(animal.id);
            }
            if (route == null) {
                animal.blockedSeconds += deltaSeconds;
                animal.velocityX = 0f;
                animal.velocityZ = 0f;
                if (animal.blockedSeconds >= 0.75f) {
                    chooseTarget(animal);
                    animal.blockedSeconds = 0f;
                }
                return;
            }
            float[] waypoint = route.waypoint(animal.x, animal.z);
            if (waypoint != null) {
                targetDx = waypoint[0] - animal.x;
                targetDz = waypoint[1] - animal.z;
                targetDistance = (float)Math.sqrt(targetDx * targetDx + targetDz * targetDz);
            } else {
                navigationRoutes.remove(animal.id);
            }
        } else {
            navigationRoutes.remove(animal.id);
        }
        if (targetDistance < 1.8f || animal.stateTimer <= 0f) {
            settle(animal);
            return;
        }

        float cohesionX = 0f, cohesionZ = 0f;
        float alignmentX = 0f, alignmentZ = 0f;
        int herdNeighbors = 0;
        float separationX = 0f, separationZ = 0f;

        for (int otherIndex = 0; otherIndex < count; otherIndex++) {
            if (otherIndex == index) continue;
            Animal other = animals[otherIndex];
            float dx = other.x - animal.x;
            float dz = other.z - animal.z;
            float distanceSquared = dx * dx + dz * dz;

            if (other.alive && other.herdId == animal.herdId && distanceSquared < 32f * 32f) {
                cohesionX += other.x;
                cohesionZ += other.z;
                alignmentX += other.velocityX;
                alignmentZ += other.velocityZ;
                herdNeighbors++;
            }

            if (other.alive && distanceSquared < 3.8f * 3.8f) {
                float distance;
                if (distanceSquared <= 0.0001f) {
                    long pairHash = animal.id * 0x9e3779b97f4a7c15L
                        ^ other.id * 0xbf58476d1ce4e5b9L;
                    float angle = (float)((pairHash >>> 11) * 0x1.0p-53
                        * Math.PI * 2.0);
                    float side = animal.id < other.id ? 1f : -1f;
                    dx = (float)Math.cos(angle) * side;
                    dz = (float)Math.sin(angle) * side;
                    distance = 1f;
                } else {
                    distance = (float)Math.sqrt(distanceSquared);
                }
                float strength = (3.8f - distance) / 3.8f;
                separationX -= dx / distance * strength;
                separationZ -= dz / distance * strength;
            }
        }

        if (herdNeighbors > 0) {
            float inverse = 1f / herdNeighbors;
            cohesionX = (cohesionX * inverse - animal.x) * 0.028f;
            cohesionZ = (cohesionZ * inverse - animal.z) * 0.028f;
            alignmentX = alignmentX * inverse * 0.10f;
            alignmentZ = alignmentZ * inverse * 0.10f;
        }

        float herdX = herdCenterX[animal.herdId] - animal.x;
        float herdZ = herdCenterZ[animal.herdId] - animal.z;
        float herdDistance = (float)Math.sqrt(herdX * herdX + herdZ * herdZ);
        if (herdPopulation[animal.herdId] > 1 && herdDistance > 14f) {
            float herdPull = Math.min(0.65f, (herdDistance - 14f) * 0.035f);
            cohesionX += herdX / herdDistance * herdPull;
            cohesionZ += herdZ / herdDistance * herdPull;
        }

        float steerX = targetDx / targetDistance
            + cohesionX + alignmentX + separationX * 0.82f;
        float steerZ = targetDz / targetDistance
            + cohesionZ + alignmentZ + separationZ * 0.82f;
        float steerLength = (float)Math.sqrt(steerX * steerX + steerZ * steerZ);
        // Flocking forces can mathematically cancel the goal vector. Dividing a near-zero
        // vector by an arbitrary epsilon produces microscopic steps and apparent freezing.
        if (steerLength < 0.12f) {
            float separationLength = (float)Math.sqrt(
                separationX * separationX + separationZ * separationZ);
            if (separationLength > 0.2f) {
                steerX = separationX / separationLength;
                steerZ = separationZ / separationLength;
            } else {
                steerX = targetDx / targetDistance;
                steerZ = targetDz / targetDistance;
            }
            steerLength = 1f;
        } else {
            steerX /= steerLength;
            steerZ /= steerLength;
        }

        float speed = animal.walkSpeed * (animal.state == ALERT ? 1.45f : 1f);
        float previousX = animal.x;
        float previousZ = animal.z;
        float nextX = animal.x + steerX * speed * deltaSeconds;
        float nextZ = animal.z + steerZ * speed * deltaSeconds;

        boolean moved = false;
        if (isSafePosition(nextX, nextZ)
            && !overlapsOtherAnimal(index, nextX, nextZ, 1.05f)) {
            animal.x = nextX;
            animal.z = nextZ;
            moved = true;
        } else {
            // Slide along a blocked axis before abandoning the route. This prevents a single
            // blocked diagonal step from freezing an animal against a bank or herd mate.
            if (isSafePosition(nextX, animal.z)
                && !overlapsOtherAnimal(index, nextX, animal.z, 1.05f)) {
                animal.x = nextX;
                moved = true;
            } else if (isSafePosition(animal.x, nextZ)
                && !overlapsOtherAnimal(index, animal.x, nextZ, 1.05f)) {
                animal.z = nextZ;
                moved = true;
            }
        }
        if (!moved) {
            // Flocking forces may point into a shoreline even when the route waypoint is
            // reachable. Retry the waypoint direction without cohesion/alignment forces.
            float directX = targetDx / targetDistance;
            float directZ = targetDz / targetDistance;
            float fallbackX = animal.x + directX * speed * deltaSeconds;
            float fallbackZ = animal.z + directZ * speed * deltaSeconds;
            if (isSafePosition(fallbackX, fallbackZ)
                && !overlapsOtherAnimal(index, fallbackX, fallbackZ, 1.05f)) {
                animal.x = fallbackX;
                animal.z = fallbackZ;
                moved = true;
            }
        }
        if (!moved) {
            animal.blockedSeconds += deltaSeconds;
            animal.velocityX = 0f;
            animal.velocityZ = 0f;
            if (animal.blockedSeconds >= 0.55f) {
                chooseTarget(animal);
                animal.blockedSeconds = 0f;
                animal.stateTimer = Math.max(animal.stateTimer, 2.5f);
            }
            return;
        }

        animal.blockedSeconds = 0f;
        animal.velocityX = (animal.x - previousX) / deltaSeconds;
        animal.velocityZ = (animal.z - previousZ) / deltaSeconds;
        if (animal.velocityX * animal.velocityX + animal.velocityZ * animal.velocityZ > 0.0001f) {
            animal.heading = (float)Math.atan2(animal.velocityZ, animal.velocityX);
        }
        if (animal.state == ALERT && animal.stateTimer <= 0f) {
            animal.state = WANDERING;
        }
    }

    private boolean overlapsOtherAnimal(int movingIndex, float x, float z, float minimumDistance) {
        float minimumSquared = minimumDistance * minimumDistance;
        Animal moving = animals[movingIndex];
        for (int i = 0; i < count; i++) {
            if (i == movingIndex || !animals[i].alive) continue;
            float dx = x - animals[i].x;
            float dz = z - animals[i].z;
            float nextDistanceSquared = dx * dx + dz * dz;
            if (nextDistanceSquared < minimumSquared) {
                float currentX = moving.x - animals[i].x;
                float currentZ = moving.z - animals[i].z;
                float currentDistanceSquared = currentX * currentX + currentZ * currentZ;
                // Permit a small step that increases separation when two agents already
                // overlap; otherwise a hard collision check can trap them forever.
                if (nextDistanceSquared <= currentDistanceSquared + 0.0001f) return true;
            }
        }
        return false;
    }

    private void settle(Animal animal) {
        navigationRoutes.remove(animal.id);
        animal.velocityX = 0f;
        animal.velocityZ = 0f;
        if (animal.foodReserve < 58f || random.nextFloat() < 0.68f) {
            animal.state = GRAZING;
            animal.stateTimer = 2.5f + random.nextFloat() * 5.5f;
        } else {
            animal.state = RESTING;
            animal.stateTimer = 1.5f + random.nextFloat() * 3.5f;
        }
    }

    private void beginWander(Animal animal) {
        animal.state = WANDERING;
        animal.stateTimer = 8f + random.nextFloat() * 12f;
        chooseTarget(animal);
    }

    private void chooseTarget(Animal animal) {
        for (int attempt = 0; attempt < 22; attempt++) {
            float angle = animal.heading + (random.nextFloat() - 0.5f) * 2.2f;
            float distance = 10f + random.nextFloat() * 17f;
            float x = animal.x + (float)Math.cos(angle) * distance;
            float z = animal.z + (float)Math.sin(angle) * distance;
            if (isSafePosition(x, z)) {
                boolean directPath = WorldPathfinder.hasDirectPath(
                    animal.x, animal.z, x, z, true);
                WorldPathfinder.Route route = directPath ? null
                    : WorldPathfinder.findRoute(animal.x, animal.z, x, z, true);
                if (!directPath && route == null) continue;
                animal.targetX = x;
                animal.targetZ = z;
                if (route == null) navigationRoutes.remove(animal.id);
                else navigationRoutes.put(animal.id, route);
                return;
            }
        }
        // If random endpoints all landed in unsuitable terrain, search outward in a
        // deterministic ring. This prevents repeated half-second idle cycles at shorelines.
        float phase = (animal.id % 16L) * ((float)Math.PI / 128f);
        for (float distance = 5f; distance <= 29f; distance += 3f) {
            for (int direction = 0; direction < 16; direction++) {
                float angle = phase + direction * ((float)Math.PI / 8f);
                float x = animal.x + (float)Math.cos(angle) * distance;
                float z = animal.z + (float)Math.sin(angle) * distance;
                if (isSafePosition(x, z) && !overlapsExisting(x, z, 1.25f)) {
                    boolean directPath = WorldPathfinder.hasDirectPath(
                        animal.x, animal.z, x, z, true);
                    WorldPathfinder.Route route = directPath ? null
                        : WorldPathfinder.findRoute(animal.x, animal.z, x, z, true);
                    if (!directPath && route == null) continue;
                    animal.targetX = x;
                    animal.targetZ = z;
                    if (route == null) navigationRoutes.remove(animal.id);
                    else navigationRoutes.put(animal.id, route);
                    animal.stateTimer = Math.max(animal.stateTimer, 3f);
                    return;
                }
            }
        }
        navigationRoutes.remove(animal.id);
        animal.targetX = animal.x;
        animal.targetZ = animal.z;
        animal.stateTimer = 0.5f;
    }

    private void tryStartReproduction(Animal female) {
        if (female.sex != 0 || female.pregnancyTimer > 0f || female.reproductionCooldown > 0f
            || female.ageSeconds < SPECIES_MATURITY[female.species] || female.foodReserve < 78f
            || count >= animals.length) return;
        Animal mate = null;
        float bestDistanceSquared = 14f * 14f;
        for (int i = 0; i < count; i++) {
            Animal candidate = animals[i];
            if (!candidate.alive || candidate == female || candidate.herdId != female.herdId
                || candidate.species != female.species || candidate.sex != 1
                || candidate.ageSeconds < SPECIES_MATURITY[candidate.species]
                || candidate.reproductionCooldown > 0f
                || candidate.foodReserve < 45f) continue;
            float dx = candidate.x - female.x;
            float dz = candidate.z - female.z;
            float distanceSquared = dx * dx + dz * dz;
            if (distanceSquared < bestDistanceSquared) {
                bestDistanceSquared = distanceSquared;
                mate = candidate;
            }
        }
        if (mate == null) return;
        female.pregnancyTimer = SPECIES_GESTATION[female.species]
            + random.nextFloat() * (SPECIES_GESTATION[female.species] * 0.32f);
        female.reproductionCooldown = 150f;
        female.foodReserve -= 24f;
        mate.reproductionCooldown = 65f;
        mate.foodReserve = Math.max(0f, mate.foodReserve - 8f);
    }

    private void giveBirth(Animal mother) {
        if (count >= animals.length) {
            mother.pregnancyTimer = 30f;
            return;
        }
        if (!isSafePosition(mother.x, mother.z)) {
            mother.pregnancyTimer = 8f;
            return;
        }
        for (int attempt = 0; attempt < 18; attempt++) {
            float angle = random.nextFloat() * (float)(Math.PI * 2.0);
            float distance = 0.9f + random.nextFloat() * 1.8f;
            float x = mother.x + (float)Math.cos(angle) * distance;
            float z = mother.z + (float)Math.sin(angle) * distance;
            if (!isSafePosition(x, z) || overlapsExisting(x, z, 0.9f)) continue;
            addAnimal(x, z, mother.herdId, mother.colorIndex);
            Animal newborn = animals[count - 1];
            newborn.motherId = mother.id;
            newborn.sex = random.nextBoolean() ? 1 : 0;
            newborn.ageSeconds = 0f;
            newborn.foodReserve = 32f;
            newborn.reproductionCooldown = 9999f;
            newborn.health = 100f;
            newborn.alive = true;
            newborn.radius = 0.34f;
            newborn.walkSpeed = 0.48f * SPECIES_SPEED[newborn.species];
            newborn.state = RESTING;
            newborn.stateTimer = 12f + random.nextFloat() * 8f;
            mother.foodReserve = Math.max(0f, mother.foodReserve - 18f);
            history.add((long)worldTimeSeconds, WorldHistoryLog.Type.WILDLIFE_BIRTH,
                newborn.id, mother.id, "Родилось животное вида " + newborn.species);
            return;
        }
        mother.pregnancyTimer = 8f;
    }

    private WorldDangerZone nearestThreat(Animal animal) {
        WorldDangerZone nearest = null;
        float bestDistance = Float.MAX_VALUE;
        for (WorldDangerZone threat : threats) {
            if (!threat.threatens(animal.x, animal.z, 16f)) continue;
            float dx = animal.x - threat.x();
            float dz = animal.z - threat.z();
            float distance = dx * dx + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                nearest = threat;
            }
        }
        return nearest;
    }

    private void rebuildHerdCenters() {
        java.util.Arrays.fill(herdCenterX, 0f);
        java.util.Arrays.fill(herdCenterZ, 0f);
        java.util.Arrays.fill(herdPopulation, 0);
        for (int i = 0; i < count; i++) {
            Animal animal = animals[i];
            if (!animal.alive || animal.herdId < 0 || animal.herdId >= HERD_COUNT) continue;
            herdCenterX[animal.herdId] += animal.x;
            herdCenterZ[animal.herdId] += animal.z;
            herdPopulation[animal.herdId]++;
        }
        for (int herd = 0; herd < HERD_COUNT; herd++) {
            if (herdPopulation[herd] <= 0) continue;
            herdCenterX[herd] /= herdPopulation[herd];
            herdCenterZ[herd] /= herdPopulation[herd];
        }
    }

    private Animal findAnimal(long id) {
        for (int i = 0; i < count; i++) {
            if (animals[i].alive && animals[i].id == id) return animals[i];
        }
        return null;
    }

    private void compactDeadAnimals() {
        int write = 0;
        for (int read = 0; read < count; read++) {
            Animal animal = animals[read];
            if (!animal.alive) { navigationRoutes.remove(animal.id); continue; }
            if (write != read) animals[write] = animal;
            write++;
        }
        for (int i = write; i < count; i++) animals[i] = null;
        count = write;
    }

    private static final class Animal {
        long id, motherId = -1L;
        boolean alive;
        float health = 100f;
        float x, z, previousX, previousZ, targetX, targetZ;
        float velocityX, velocityZ;
        float radius, walkSpeed, heading, previousHeading, stateTimer;
        float ageSeconds, foodReserve, reproductionCooldown, pregnancyTimer;
        float blockedSeconds;
        int herdId, colorIndex, state, sex, species;
    }

    JSONObject snapshot() throws JSONException {
        JSONArray list=new JSONArray();
        for(int i=0;i<count;i++) {
            Animal v=animals[i];
            if (v.alive) list.put(new JSONArray().put(v.id).put(v.motherId).put(v.health).put(v.x).put(v.z)
                .put(v.targetX).put(v.targetZ).put(v.velocityX).put(v.velocityZ).put(v.radius)
                .put(v.walkSpeed).put(v.heading).put(v.stateTimer).put(v.ageSeconds).put(v.foodReserve)
                .put(v.reproductionCooldown).put(v.pregnancyTimer).put(v.blockedSeconds).put(v.herdId).put(v.colorIndex)
                .put(v.state).put(v.sex).put(v.species));
        }
        return new JSONObject().put("list",list).put("time",worldTimeSeconds).put("next",nextAnimalId).put("packs",predators.snapshot());
    }

    void restore(JSONObject data) throws JSONException {
        JSONArray list=data.getJSONArray("list");
        if (list.length()>animals.length) throw new JSONException("Population limit");
        worldTimeSeconds=data.getDouble("time");
        count=0;
        threats.clear();
        nextAnimalId=data.getLong("next");
        for(int i=0;i<list.length();i++) {
            JSONArray a=list.getJSONArray(i);
            Animal v=new Animal();
            v.id=a.getLong(0);
            v.motherId=a.getLong(1);
            v.health=(float)a.getDouble(2);
            v.x=(float)a.getDouble(3);
            v.z=(float)a.getDouble(4);
            v.targetX=(float)a.getDouble(5);
            v.targetZ=(float)a.getDouble(6);
            v.velocityX=(float)a.getDouble(7);
            v.velocityZ=(float)a.getDouble(8);
            v.radius=(float)a.getDouble(9);
            v.walkSpeed=(float)a.getDouble(10);
            v.heading=(float)a.getDouble(11);
            v.stateTimer=(float)a.getDouble(12);
            v.ageSeconds=(float)a.getDouble(13);
            v.foodReserve=(float)a.getDouble(14);
            v.reproductionCooldown=(float)a.getDouble(15);
            v.pregnancyTimer=(float)a.getDouble(16);
            v.blockedSeconds=(float)a.getDouble(17);
            v.herdId=a.getInt(18);
            v.colorIndex=a.getInt(19);
            v.state=a.getInt(20);
            v.sex=a.getInt(21);
            v.species=a.getInt(22);
            if (v.herdId<0 || v.herdId>=HERD_COUNT || v.species<0 || v.species>=SPECIES_SPEED.length)
                throw new JSONException("Invalid species");
            v.previousX=v.x; v.previousZ=v.z; v.previousHeading=v.heading;
            v.alive=true;
            animals[count++]=v;
        }
        predators.restore(data.getJSONObject("packs"));
        rebuildHerdCenters();
    }
}
