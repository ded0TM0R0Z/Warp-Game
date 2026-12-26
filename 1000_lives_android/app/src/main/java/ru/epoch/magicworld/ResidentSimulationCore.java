package ru.epoch.magicworld;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * Headless simulation core for resident needs, planning, resource gathering and social contact.
 * Rendering, terrain queries and Android lifecycle are deliberately kept outside this class.
 */
public final class ResidentSimulationCore {
    private static final float FIXED_STEP_SECONDS = 1f / 30f;
    private static final int MAX_STEPS_PER_ADVANCE = 360;
    private static final float GRID_CELL_SIZE = 12f;
    private static final int MAX_POPULATION = 5000;
    private static final int MAX_RESOURCE_NODES = 4096;
    private static final float PREGNANCY_SECONDS = 60f;
    private static final float BIRTH_COOLDOWN_SECONDS = 180f;

    private final ArrayList<ResidentProfile> residents = new ArrayList<>();
    // Stable read-only view avoids allocating a resident list on every render frame.
    private final List<ResidentProfile> residentView = java.util.Collections.unmodifiableList(residents);
    private final Map<Long, ResidentProfile> residentIndex = new HashMap<>();
    private final ArrayList<WorldResourceNode> resources = new ArrayList<>();
    private final ArrayList<WorldDangerZone> dangerZones = new ArrayList<>();
    private final Map<Long, ResidentDecisionEngine.Goal> goals = new HashMap<>();
    private final Map<Long, Long> targets = new HashMap<>();
    private final Map<Long, Float> decisionTimers = new HashMap<>();
    private final Map<Long, float[]> explorationTargets = new HashMap<>();
    private final Map<Long, ArrayDeque<float[]>> explorationHistory = new HashMap<>();
    private final Map<Long, WorldPathfinder.Route> navigationRoutes = new HashMap<>();
    private final Map<Long, float[]> failedNavigationTargets = new HashMap<>();
    private final Map<Long, Double> failedNavigationUntil = new HashMap<>();
    private final Map<Long, Map<Long, Double>> failedResourceRoutes = new HashMap<>();
    private final Map<Long, Float> relationships = new LinkedHashMap<Long, Float>(256, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Float> eldest) {
            return size() > 8192;
        }
    };
    private final Map<Long, Long> perceivedDanger = new HashMap<>();
    private final Map<Long, Float> pregnancyTimers = new HashMap<>();
    private final Map<Long, Long> pregnancyFatherIds = new HashMap<>();
    private final Map<Long, Float> reproductionCooldowns = new HashMap<>();
    private final Map<Long, Double> professionSearchAfter = new HashMap<>();
    private final Map<Long, Double> resourceActionLogAfter = new HashMap<>();
    private final WorldHistoryLog history = new WorldHistoryLog(2048);
    private final Map<Long, ArrayList<ResidentProfile>> spatialGrid = new HashMap<>();

    private float accumulator;
    private float focusX, focusZ;
    private double worldTimeExactSeconds;
    private long nextResidentId = 1L;

    private final ArrayList<float[]> communities = new ArrayList<>();
    private List<WorldResourceNode> naturalNodes;
    private double nextRecovery = 1;

    void addCommunity(float x,float z,List<WorldResourceNode> nodes,int region) {
        communities.add(new float[]{x,z});
        naturalNodes=nodes;
        WorldPopulation.link(this,x,z,nodes,region);
    }

    void bondFounders(long first) {
        relationships.put(pairKey(first,first+1),85f);
    }

    // Map default methods are unavailable on Android 6.
    private static <K,V> V value(Map<K,V> map, K key, V fallback) {
        V result=map.get(key);
        return result==null ? fallback : result;
    }

    public void addResident(ResidentProfile resident) {
        if (resident == null) throw new IllegalArgumentException("resident is required");
        if (residentIndex.containsKey(resident.id())) throw new IllegalArgumentException("duplicate resident id");
        if (population() >= MAX_POPULATION) throw new IllegalStateException("resident population cap reached");
        residents.add(resident);
        residentIndex.put(resident.id(), resident);
        nextResidentId = Math.max(nextResidentId, resident.id() + 1L);
        goals.put(resident.id(), ResidentDecisionEngine.Goal.IDLE);
        decisionTimers.put(resident.id(), 0f);
        if (resident.hasParents()) {
            history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.BIRTH,
                resident.id(), resident.motherId(), "Родился ребёнок; отец " + resident.fatherId());
        } else {
            history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.BIRTH,
                resident.id(), -1L, "Новый житель");
        }
    }

    public void addDangerZone(WorldDangerZone danger) {
        if (danger == null) throw new IllegalArgumentException("danger zone is required");
        for (WorldDangerZone existing : dangerZones) {
            if (existing.id() == danger.id()) throw new IllegalArgumentException("duplicate danger zone id");
        }
        if (dangerZones.size() >= WorldDangerZone.MAX_ZONES_PER_SIMULATION) {
            throw new IllegalStateException("danger zone capacity reached");
        }
        dangerZones.add(danger);
    }

    public boolean removeDangerZone(long dangerId) {
        for (int i = 0; i < dangerZones.size(); i++) {
            if (dangerZones.get(i).id() == dangerId) {
                dangerZones.remove(i);
                return true;
            }
        }
        return false;
    }

    public void addResource(WorldResourceNode resource) {
        if (resource == null) throw new IllegalArgumentException("resource is required");
        if (resources.size() >= MAX_RESOURCE_NODES) {
            throw new IllegalStateException("resource node capacity reached");
        }
        for (WorldResourceNode existing : resources) {
            if (existing.id() == resource.id()) throw new IllegalArgumentException("duplicate resource id");
        }
        resources.add(resource);
    }

    public void setFocus(float x, float z) {
        focusX = finite(x);
        focusZ = finite(z);
    }

    public long worldTimeSeconds() { return (long)worldTimeExactSeconds; }
    /** Fractional progress between the last two fixed simulation steps, for render interpolation. */
    public float interpolationAlpha() { return Math.max(0f, Math.min(1f, accumulator / FIXED_STEP_SECONDS)); }
    public int population() {
        int count = 0;
        for (ResidentProfile resident : residents) if (resident.isAlive()) count++;
        return count;
    }
    public List<ResidentProfile> residents() {
        return java.util.Collections.unmodifiableList(new ArrayList<>(residents));
    }
    /** Read-only live view for the render loop; avoids per-frame population copies. */
    public List<ResidentProfile> residentsView() { return residentView; }
    public WorldHistoryLog history() { return history; }
    public ResidentDecisionEngine.Goal goalOf(long residentId) { return goals.get(residentId); }
    public float relationship(long firstId, long secondId) {
        return value(relationships, pairKey(firstId, secondId), 0f);
    }

    /** Fixed-step accumulator makes behavior stable across variable render frame rates. */
    public void advance(float elapsedSeconds) {
        float elapsed = Math.max(0f, finite(elapsedSeconds));
        accumulator = Math.min(FIXED_STEP_SECONDS * MAX_STEPS_PER_ADVANCE,
            accumulator + Math.min(elapsed, 60f));
        int steps = 0;
        while (accumulator + 0.000001f >= FIXED_STEP_SECONDS && steps < MAX_STEPS_PER_ADVANCE) {
            tick(FIXED_STEP_SECONDS);
            accumulator = Math.max(0f, accumulator - FIXED_STEP_SECONDS);
            steps++;
        }
    }

    private void tick(float delta) {
        worldTimeExactSeconds += delta;
        if (naturalNodes!=null && worldTimeExactSeconds >= nextRecovery) {
            for (WorldResourceNode n:naturalNodes) n.regrow(1f);
            nextRecovery++;
        }
        for (WorldResourceNode resource : resources) {
            boolean depletedBeforeRecovery = resource.isDepleted();
            float restored = resource.regenerate(delta);
            if (depletedBeforeRecovery && restored > 0f) {
                history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.RESOURCE_REGENERATED,
                    -1L, resource.id(), "Восстановился ресурс: " + resource.type().name());
            }
        }
        rebuildSpatialGrid();
        for (ResidentProfile resident : residents) {
            if (!resident.isAlive()) {
                if (resident.markDeathRecorded()) {
                    history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.DEATH,
                        resident.id(), -1L, "Житель умер");
                }
                if (pregnancyTimers.containsKey(resident.id())) {
                    history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.PREGNANCY_LOST,
                        resident.id(), value(pregnancyFatherIds, resident.id(), -1L),
                        "Беременность прервалась после смерти матери");
                }
                releaseTarget(resident.id());
                goals.remove(resident.id());
                decisionTimers.remove(resident.id());
                explorationTargets.remove(resident.id());
                explorationHistory.remove(resident.id());
                navigationRoutes.remove(resident.id());
                failedNavigationTargets.remove(resident.id());
                failedNavigationUntil.remove(resident.id());
                failedResourceRoutes.remove(resident.id());
                perceivedDanger.remove(resident.id());
                pregnancyTimers.remove(resident.id());
                pregnancyFatherIds.remove(resident.id());
                reproductionCooldowns.remove(resident.id());
                professionSearchAfter.remove(resident.id());
                resourceActionLogAfter.remove(resident.id());
                resident.setActivity(ResidentProfile.Activity.IDLE);
                continue;
            }
            resident.age(delta);
            if (resident.ageYears()>=72 + resident.id()%15) resident.die();
            resident.changeNeeds(0.012f * delta, 0.019f * delta,
                0.006f * delta, 0.004f * delta);

            if (resident.hunger() > 92f) resident.changeHealth(-(resident.hunger() - 92f) * 0.0015f * delta);
            if (resident.thirst() > 92f) resident.changeHealth(-(resident.thirst() - 92f) * 0.0025f * delta);
            if (!resident.isAlive()) {
                if (pregnancyTimers.containsKey(resident.id())) {
                    history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.PREGNANCY_LOST,
                        resident.id(), value(pregnancyFatherIds, resident.id(), -1L),
                        "Беременность прервалась после смерти матери");
                }
                releaseTarget(resident.id());
                goals.remove(resident.id());
                decisionTimers.remove(resident.id());
                explorationTargets.remove(resident.id());
                explorationHistory.remove(resident.id());
                navigationRoutes.remove(resident.id());
                failedResourceRoutes.remove(resident.id());
                perceivedDanger.remove(resident.id());
                pregnancyTimers.remove(resident.id());
                pregnancyFatherIds.remove(resident.id());
                reproductionCooldowns.remove(resident.id());
                professionSearchAfter.remove(resident.id());
                resourceActionLogAfter.remove(resident.id());
                resident.setActivity(ResidentProfile.Activity.IDLE);
                if (resident.markDeathRecorded()) {
                    history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.DEATH, resident.id(), -1L,
                        "Смерть от истощения");
                }
                continue;
            }

            float distanceToFocus = distance(resident.x(), resident.z(), focusX, focusZ);
            boolean active = distanceToFocus <= 80f;
            float timer = value(decisionTimers, resident.id(), 0f) - delta;
            if (timer <= 0f) {
                replan(resident);
                decisionTimers.put(resident.id(), active ? 1.5f : 8f);
            } else {
                decisionTimers.put(resident.id(), timer);
            }
            boolean childFollowingFamily = resident.isChild()
                && goals.get(resident.id()) != ResidentDecisionEngine.Goal.FLEE
                && goals.get(resident.id()) != ResidentDecisionEngine.Goal.SEEK_FOOD
                && goals.get(resident.id()) != ResidentDecisionEngine.Goal.SEEK_WATER
                && nearestDanger(resident) == null
                && needsFamilyFollow(resident);
            if (childFollowingFamily) {
                // A child has one movement controller per tick. Do not first walk toward its
                // activity and then overwrite that movement by following a parent.
                keepChildNearFamily(resident, delta, active ? 1f : 0.35f);
            } else {
                performGoal(resident, delta, active ? 1f : 0.35f);
            }
        }
        updateFamilies(delta);
    }

    private boolean needsFamilyFollow(ResidentProfile child) {
        if (!child.hasParents()) return false;
        ResidentProfile mother = findResident(child.motherId());
        ResidentProfile father = findResident(child.fatherId());
        float nearest = Float.MAX_VALUE;
        if (mother != null && mother.isAlive()) {
            nearest = Math.min(nearest, distance(child.x(), child.z(), mother.x(), mother.z()));
        }
        if (father != null && father.isAlive()) {
            nearest = Math.min(nearest, distance(child.x(), child.z(), father.x(), father.z()));
        }
        return nearest > 18f;
    }

    private void keepChildNearFamily(ResidentProfile child, float delta, float scale) {
        if (!child.hasParents()) return;
        ResidentProfile mother = findResident(child.motherId());
        ResidentProfile father = findResident(child.fatherId());
        ResidentProfile guardian = null;
        float bestDistance = Float.MAX_VALUE;
        if (mother != null && mother.isAlive()) {
            float d = distance(child.x(), child.z(), mother.x(), mother.z());
            if (d < bestDistance) { bestDistance = d; guardian = mother; }
        }
        if (father != null && father.isAlive()) {
            float d = distance(child.x(), child.z(), father.x(), father.z());
            if (d < bestDistance) { bestDistance = d; guardian = father; }
        }
        if (guardian != null && bestDistance > 18f && nearestDanger(guardian) == null) {
            moveToward(child, guardian.x(), guardian.z(), delta, scale);
        }
    }

    private void updateFamilies(float delta) {
        int currentPopulation = population();
        for (int i = 0; i < residents.size(); i++) {
            ResidentProfile mother = residents.get(i);
            if (!mother.isAlive() || mother.sex() != ResidentProfile.Sex.FEMALE
                || !mother.isAdult()) continue;

            float cooldown = value(reproductionCooldowns, mother.id(), 0f) - delta;
            if (cooldown > 0f) reproductionCooldowns.put(mother.id(), cooldown);
            else reproductionCooldowns.remove(mother.id());

            Float pregnancy = pregnancyTimers.get(mother.id());
            if (pregnancy != null) {
                float remaining = pregnancy - delta;
                if (remaining > 0f) {
                    pregnancyTimers.put(mother.id(), remaining);
                    continue;
                }
                pregnancyTimers.remove(mother.id());
                Long fatherId = pregnancyFatherIds.remove(mother.id());
                ResidentProfile father = fatherId == null ? null : findResident(fatherId);
                boolean birthSucceeded = false;
                if (father != null && father.isAlive()
                    && father.sex() == ResidentProfile.Sex.MALE
                    && currentPopulation < MAX_POPULATION) {
                    long childId = nextResidentId;
                    ResidentProfile.Sex childSex = ((childId ^ mother.id() ^ father.id()) & 1L) == 0L
                        ? ResidentProfile.Sex.FEMALE : ResidentProfile.Sex.MALE;
                    ResidentProfile.Profession inheritedProfession =
                        inheritedProfession(mother, father, childId);
                    ResidentProfile child = new ResidentProfile(childId, childSex, 0f,
                        inheritedProfession,
                        (mother.x() + father.x()) * 0.5f,
                        (mother.z() + father.z()) * 0.5f,
                        childId * 0x9e3779b97f4a7c15L, mother.id(), father.id());
                    addResident(child);
                    if (inheritedProfession != ResidentProfile.Profession.NONE) {
                        long sourceParentId = mother.profession() == inheritedProfession
                            ? mother.id() : father.id();
                        history.add((long)worldTimeExactSeconds,
                            WorldHistoryLog.Type.PROFESSION_INHERITED, child.id(), sourceParentId,
                            "Ребёнок унаследовал профессию: " + inheritedProfession.name());
                    }
                    relationships.put(pairKey(child.id(), mother.id()), 100f);
                    relationships.put(pairKey(child.id(), father.id()), 100f);
                    currentPopulation++;
                    birthSucceeded = true;
                }
                if (!birthSucceeded) {
                    history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.PREGNANCY_LOST,
                        mother.id(), fatherId == null ? -1L : fatherId,
                        "Беременность завершилась без рождения");
                }
                reproductionCooldowns.put(mother.id(), BIRTH_COOLDOWN_SECONDS);
                continue;
            }

            if (mother.ageYears()>=46 || currentPopulation >= (naturalNodes==null ? MAX_POPULATION : 180)
                || value(reproductionCooldowns, mother.id(), 0f) > 0f
                || mother.partnerId() < 0L || mother.health() < 70f
                || mother.hunger() > 55f || mother.thirst() > 55f) continue;
            ResidentProfile father = findResident(mother.partnerId());
            if (father == null || !father.isAlive() || !father.isAdult()
                || father.sex() != ResidentProfile.Sex.MALE
                || closeKin(mother,father) || father.partnerId() != mother.id() || father.health() < 70f
                || father.hunger() > 55f || father.thirst() > 55f
                || relationship(mother.id(), father.id()) < 65f) continue;
            pregnancyTimers.put(mother.id(), PREGNANCY_SECONDS);
            pregnancyFatherIds.put(mother.id(), father.id());
            history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.PREGNANCY_STARTED,
                mother.id(), father.id(), "Началась беременность");
        }
    }

    private void replan(ResidentProfile resident) {
        if (resident.isAdult() && resident.profession() == ResidentProfile.Profession.NONE
            && worldTimeExactSeconds >= value(professionSearchAfter, resident.id(), 0d)) {
            assignProfessionIfNeeded(resident);
            if (resident.profession() == ResidentProfile.Profession.NONE) {
                professionSearchAfter.put(resident.id(), worldTimeExactSeconds + 5d);
            } else {
                professionSearchAfter.remove(resident.id());
            }
        }
        ResidentDecisionEngine.Goal current = goals.get(resident.id());
        boolean foodAvailable = hasResource(WorldResourceNode.Type.FOOD);
        boolean waterAvailable = hasResource(WorldResourceNode.Type.WATER);
        boolean workAvailable = hasWorkResource(resident.profession());
        boolean partnerAvailable = findSocialPartner(resident, 10f) != null;
        WorldDangerZone detectedDanger = nearestDanger(resident);
        if (detectedDanger == null) perceivedDanger.remove(resident.id());

        ResidentDecisionEngine.Context context = new ResidentDecisionEngine.Context(
            Math.round(resident.ageYears()), resident.profession(), resident.hunger(),
            resident.thirst(), resident.fatigue(), resident.socialNeed(), resident.food(),
            resident.water(), foodAvailable, waterAvailable, workAvailable, partnerAvailable,
            detectedDanger != null, resident.curiosity());
        ResidentDecisionEngine.Decision candidate = ResidentDecisionEngine.choose(context);
        ResidentDecisionEngine.Decision previous = new ResidentDecisionEngine.Decision(
            current == null ? ResidentDecisionEngine.Goal.IDLE : current, scoreCurrent(resident, current));
        if (ResidentDecisionEngine.shouldSwitch(previous, candidate, 7f) || current == null) {
            releaseTarget(resident.id());
            explorationTargets.remove(resident.id());
            navigationRoutes.remove(resident.id());
            failedNavigationTargets.remove(resident.id());
            failedNavigationUntil.remove(resident.id());
            goals.put(resident.id(), candidate.goal);
        }
        if (goals.get(resident.id()) == ResidentDecisionEngine.Goal.SEEK_FOOD
            || goals.get(resident.id()) == ResidentDecisionEngine.Goal.SEEK_WATER
            || goals.get(resident.id()) == ResidentDecisionEngine.Goal.WORK) {
            acquireTarget(resident);
        }
    }

    /** Assigns a first profession only when an adult and a real resource demand exist. */
    private void assignProfessionIfNeeded(ResidentProfile resident) {
        ResidentProfile.Profession bestProfession = ResidentProfile.Profession.NONE;
        float bestScore = 12f;
        Map<ResidentProfile.Profession, Integer> workersByProfession =
            new EnumMap<>(ResidentProfile.Profession.class);
        for (ResidentProfile other : residents) {
            if (other.isAlive() && other.profession() != ResidentProfile.Profession.NONE
                && (naturalNodes==null || distance(other.x(),other.z(),resident.x(),resident.z())<95)) {
                workersByProfession.put(other.profession(),
                    value(workersByProfession, other.profession(), 0) + 1);
            }
        }
        for (ResidentProfile.Profession candidate : new ResidentProfile.Profession[] {
            ResidentProfile.Profession.GATHERER, ResidentProfile.Profession.FARMER,
            ResidentProfile.Profession.WOODCUTTER, ResidentProfile.Profession.STONECUTTER,
            ResidentProfile.Profession.MINER, ResidentProfile.Profession.BUILDER,
            ResidentProfile.Profession.CRAFTSMAN
        }) {
            WorldResourceNode.Type type = workType(candidate);
            if (type == null) continue;
            float supply = 0f;
            float nearest = Float.MAX_VALUE;
            for (WorldResourceNode node : resources) {
                if (node.type() != type || node.isDepleted()) continue;
                supply += node.amount();
                nearest = Math.min(nearest, distance(resident.x(), resident.z(), node.x(), node.z()));
            }
            if (supply <= 0f || nearest == Float.MAX_VALUE) continue;
            int workers = value(workersByProfession, candidate, 0);
            float aptitude;
            switch (candidate) {
                case FARMER: aptitude = resident.diligence() * 0.75f + resident.sociability() * 0.25f; break;
                case GATHERER: aptitude = resident.curiosity() * 0.65f + resident.diligence() * 0.35f; break;
                case WOODCUTTER: aptitude = resident.courage() * 0.55f + resident.diligence() * 0.45f; break;
                case STONECUTTER: aptitude = resident.diligence() * 0.6f + resident.courage() * 0.4f; break;
                case MINER: aptitude = resident.courage() * 0.6f + resident.curiosity() * 0.4f; break;
                case BUILDER: aptitude = resident.diligence() * 0.65f + resident.courage() * 0.35f; break;
                case CRAFTSMAN: aptitude = resident.curiosity() * 0.7f + resident.diligence() * 0.3f; break;
                default: aptitude = 0f;
            }
            float score = 24f + Math.min(80f, supply) * 0.22f
                - workers * 17f - nearest * 0.18f + aptitude * 9f;
            if (score > bestScore) {
                bestScore = score;
                bestProfession = candidate;
            }
        }
        if (bestProfession != ResidentProfile.Profession.NONE) {
            resident.setProfession(bestProfession);
            history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.PROFESSION_ACQUIRED,
                resident.id(), -1L, "Получена профессия: " + bestProfession.name());
        }
    }

    /** Deterministic inheritance: matching parental trades are more likely to pass on. */
    static ResidentProfile.Profession inheritedProfession(
            ResidentProfile mother, ResidentProfile father, long childId) {
        if (mother == null || father == null) return ResidentProfile.Profession.NONE;
        ResidentProfile.Profession first = mother.profession();
        ResidentProfile.Profession second = father.profession();
        if (first == ResidentProfile.Profession.NONE && second == ResidentProfile.Profession.NONE) {
            return ResidentProfile.Profession.NONE;
        }
        long mixed = mix64(childId ^ (mother.id() * 0x9e3779b97f4a7c15L)
            ^ (father.id() * 0xc2b2ae3d27d4eb4fL));
        int roll = (int)((mixed%100L+100L)%100L);
        if (first == second) {
            return roll < 55 ? first : ResidentProfile.Profession.NONE;
        }
        if (first == ResidentProfile.Profession.NONE) {
            return roll < 30 ? second : ResidentProfile.Profession.NONE;
        }
        if (second == ResidentProfile.Profession.NONE) {
            return roll < 30 ? first : ResidentProfile.Profession.NONE;
        }
        if (roll < 18) return first;
        if (roll < 36) return second;
        return ResidentProfile.Profession.NONE;
    }

    private static long mix64(long value) {
        long z = value;
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    private float scoreCurrent(ResidentProfile r, ResidentDecisionEngine.Goal goal) {
        if (goal == null) return 0f;
        switch (goal) {
            case FLEE: return nearestDanger(r) != null ? 1000f : 0f;
            case DRINK: return r.thirst() > 45f && r.water() > 0f ? 65f : 0f;
            case EAT: return r.hunger() > 35f && r.food() > 0f ? 60f : 0f;
            case REST: return r.fatigue() > 55f ? 45f : 0f;
            case SOCIALIZE: case PLAY: return r.socialNeed() > 60f ? 40f : 0f;
            case SEEK_FOOD: return r.hunger() > 40f && hasResource(WorldResourceNode.Type.FOOD) ? 40f : 0f;
            case SEEK_WATER: return r.thirst() > 45f && hasResource(WorldResourceNode.Type.WATER) ? 45f : 0f;
            case WORK: return hasWorkResource(r.profession()) ? 30f : 0f;
            case EXPLORE: return r.curiosity() >= 0.72f ? 18f + r.curiosity() * 8f : 0f;
            case IDLE: return 8f;
            default: return 0f;
        }
    }

    private void performGoal(ResidentProfile resident, float delta, float activityScale) {
        ResidentDecisionEngine.Goal goal = value(goals, resident.id(),
            ResidentDecisionEngine.Goal.EXPLORE);
        switch (goal) {
            case FLEE:
                resident.setActivity(ResidentProfile.Activity.FLEEING);
                fleeFromDanger(resident, delta, activityScale);
                break;
            case DRINK:
                resident.setActivity(ResidentProfile.Activity.DRINKING);
                if (resident.water() > 0.05f) {
                    resident.consumeWater(Math.min(0.12f*delta, resident.water()));
                    resident.changeNeeds(0f, -2.8f * delta, 0f, 0f);
                } else goals.put(resident.id(), ResidentDecisionEngine.Goal.SEEK_WATER);
                break;
            case EAT:
                resident.setActivity(ResidentProfile.Activity.EATING);
                if (resident.food() > 0.05f) {
                    resident.consumeFood(Math.min(0.09f*delta, resident.food()));
                    resident.changeNeeds(-2.2f * delta, 0f, 0f, 0f);
                } else goals.put(resident.id(), ResidentDecisionEngine.Goal.SEEK_FOOD);
                break;
            case REST:
                resident.setActivity(ResidentProfile.Activity.RESTING);
                resident.changeNeeds(0f, 0f, -1.7f * delta, 0f);
                break;
            case SOCIALIZE:
            case PLAY:
                socialize(resident, delta, activityScale);
                break;
            case SEEK_FOOD:
            case SEEK_WATER:
            case WORK:
                gatherOrWork(resident, delta, activityScale, goal);
                break;
            case EXPLORE:
                explore(resident, delta, activityScale);
                resident.changeNeeds(0f, 0f, 0.012f * delta, 0f);
                break;
            case IDLE:
            default:
                resident.setActivity(ResidentProfile.Activity.IDLE);
                resident.changeNeeds(0f, 0f, -0.22f * delta, 0f);
                break;
        }
    }

    /**
     * Low-pressure roaming gives residents a persistent local destination instead of leaving
     * EXPLORE as a stationary placeholder. Targets are stable until reached, preventing
     * per-tick random direction changes and the resulting twitching.
     */
    private void explore(ResidentProfile resident, float delta, float scale) {
        float[] target = explorationTargets.get(resident.id());
        if (target == null || distance(resident.x(), resident.z(), target[0], target[1]) < 1.6f) {
            long seed = mix64(resident.id() * 0x9e3779b97f4a7c15L
                ^ Double.doubleToLongBits(worldTimeExactSeconds));
            ArrayDeque<float[]> history = explorationHistory.get(resident.id());
            if (history==null) {
                history=new ArrayDeque<>();
                explorationHistory.put(resident.id(), history);
            }
            float randomUnit = (float)((seed >>> 11) * 0x1.0p-53);
            float baseHeading = history.isEmpty()
                ? randomUnit * (float)(Math.PI * 2.0) : resident.headingRadians();
            // Keep a forward bias between destinations. This prevents aimless 180-degree
            // reversals and short back-and-forth pacing while preserving natural variation.
            float preferredHeading = baseHeading + (randomUnit - 0.5f) * 0.9f;
            float halfWidth = Math.max(12f, MapGeography.MAP_WIDTH * 0.5f - 10f);
            float halfDepth = Math.max(12f, MapGeography.MAP_DEPTH * 0.5f - 10f);
            float bestScore = -Float.MAX_VALUE;
            float bestX = resident.x();
            float bestZ = resident.z();

            for (int attempt = 0; attempt < 11; attempt++) {
                long candidateSeed = mix64(seed ^ ((long)attempt * 0x9e3779b97f4a7c15L));
                float angleOffset = (attempt - 5) * 0.17f;
                float angle = preferredHeading + angleOffset;
                float radius = 16f + (float)((candidateSeed >>> 11) * 0x1.0p-53) * 14f;
                // Heading zero is world +Z; positive angles turn toward world +X.
                float candidateX = clamp(resident.x() + (float)Math.sin(angle) * radius,
                    -halfWidth, halfWidth);
                float candidateZ = clamp(resident.z() + (float)Math.cos(angle) * radius,
                    -halfDepth, halfDepth);
                if (distance(resident.x(), resident.z(), candidateX, candidateZ) < 7f
                    || !WorldPathfinder.isWalkable(candidateX, candidateZ, false)
                    || !WorldPathfinder.hasDirectPath(resident.x(), resident.z(),
                        candidateX, candidateZ, false)) continue;

                float novelty = history.isEmpty() ? 30f : Float.MAX_VALUE;
                for (float[] previous : history) {
                    novelty = Math.min(novelty,
                        distance(candidateX, candidateZ, previous[0], previous[1]));
                }
                if (novelty < 10f) continue;
                float score = novelty + radius * 0.18f - Math.abs(angleOffset) * 4f;
                if (score > bestScore) {
                    bestScore = score;
                    bestX = candidateX;
                    bestZ = candidateZ;
                }
            }

            // At map edges or around awkward terrain, widen the search rather than standing
            // still or repeatedly choosing the same blocked destination.
            if (bestScore == -Float.MAX_VALUE) {
                for (int attempt = 0; attempt < 16; attempt++) {
                    float angle = preferredHeading + attempt * ((float)Math.PI / 8f);
                    float radius = 10f + (attempt % 4) * 2f;
                    float candidateX = clamp(resident.x() + (float)Math.cos(angle) * radius,
                        -halfWidth, halfWidth);
                    float candidateZ = clamp(resident.z() + (float)Math.sin(angle) * radius,
                        -halfDepth, halfDepth);
                    if (distance(resident.x(), resident.z(), candidateX, candidateZ) >= 5f
                        && WorldPathfinder.isWalkable(candidateX, candidateZ, false)
                        && WorldPathfinder.hasDirectPath(resident.x(), resident.z(),
                            candidateX, candidateZ, false)) {
                        bestX = candidateX;
                        bestZ = candidateZ;
                        bestScore = 0f;
                        break;
                    }
                }
            }
            if (bestScore == -Float.MAX_VALUE) {
                explorationTargets.remove(resident.id());
                return;
            }

            target = new float[] { bestX, bestZ };
            explorationTargets.put(resident.id(), target);
            history.addLast(new float[] { bestX, bestZ });
            while (history.size() > 4) history.removeFirst();
        }
        resident.setActivity(ResidentProfile.Activity.WALKING);
        moveToward(resident, target[0], target[1], delta, scale);
    }

    private void gatherOrWork(ResidentProfile resident, float delta, float scale,
                              ResidentDecisionEngine.Goal goal) {
        WorldResourceNode target = findTarget(resident.id());
        if (target == null) {
            acquireTarget(resident);
            target = findTarget(resident.id());
        }
        if (target == null) {
            goals.put(resident.id(), ResidentDecisionEngine.Goal.IDLE);
            resident.setActivity(ResidentProfile.Activity.IDLE);
            return;
        }
        float distance = distance(resident.x(), resident.z(), target.x(), target.z());
        if (distance <= 1.35f) {
            resident.setActivity(activityFor(target.type()));
            float gathered = target.harvest(resident.id(), 0.18f * delta);
            if (gathered > 0f) {
                resident.rpgProfile().awardExperience(gathered);
                switch (target.type()) {
                    case FOOD: resident.addInventory(gathered, 0f, 0f, 0f, 0f); break;
                    case WATER: resident.addInventory(0f, gathered, 0f, 0f, 0f); break;
                    case WOOD: resident.addInventory(0f, 0f, gathered, 0f, 0f); break;
                    case STONE: resident.addInventory(0f, 0f, 0f, gathered, 0f); break;
                    case ORE: resident.addInventory(0f, 0f, 0f, 0f, gathered); break;
                }
                double nextLog = value(resourceActionLogAfter, resident.id(), 0d);
                if (worldTimeExactSeconds >= nextLog) {
                    history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.RESOURCE_HARVESTED,
                        resident.id(), target.id(), harvestDescription(target.type()));
                    resourceActionLogAfter.put(resident.id(), worldTimeExactSeconds + 4d);
                }
            }
            if (target.isDepleted()) {
                history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.RESOURCE_DEPLETED,
                    resident.id(), target.id(), target.type().name());
                releaseTarget(resident.id());
            }
        } else {
            resident.setActivity(ResidentProfile.Activity.WALKING);
            moveToward(resident, target.x(), target.z(), delta, scale);
        }
        resident.changeNeeds(0f, 0f, 0.012f * delta, 0f);
    }

    private void socialize(ResidentProfile resident, float delta, float scale) {
        ResidentProfile partner = findSocialPartner(resident, 10f);
        if (partner == null) {
            goals.put(resident.id(), ResidentDecisionEngine.Goal.IDLE);
            resident.setActivity(ResidentProfile.Activity.IDLE);
            return;
        }
        if (distance(resident.x(), resident.z(), partner.x(), partner.z()) <= 2.2f) {
            resident.setActivity(ResidentProfile.Activity.SOCIALIZING);
            resident.changeNeeds(0f, 0f, -0.01f * delta, -0.55f * delta);
            partner.changeNeeds(0f, 0f, 0f, -0.25f * delta);
            long key = pairKey(resident.id(), partner.id());
            float previousBond = value(relationships, key, 0f);
            float compatibility = socialCompatibility(resident, partner);
            float change = (compatibility < 0.22f ? -1.0f : 1.5f) * delta;
            float bond = Math.max(-100f, Math.min(100f, previousBond + change));
            relationships.put(key, bond);
            if (previousBond >= -35f && bond < -35f) {
                history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.SOCIAL_CONFLICT,
                    resident.id(), partner.id(), "Возникла устойчивая неприязнь");
            }
            if (bond >= 65f && resident.partnerId() < 0L && partner.partnerId() < 0L
                && !closeKin(resident,partner) && resident.isAdult() && partner.isAdult() && resident.sex() != partner.sex()) {
                resident.setPartnerId(partner.id());
                partner.setPartnerId(resident.id());
                history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.SOCIAL_BOND,
                    resident.id(), partner.id(), "Сформирована пара");
            }
        } else {
            resident.setActivity(ResidentProfile.Activity.WALKING);
            moveToward(resident, partner.x(), partner.z(), delta, scale);
        }
    }

    private WorldDangerZone nearestDanger(ResidentProfile resident) {
        WorldDangerZone nearest = null;
        float bestDistance = Float.MAX_VALUE;
        for (WorldDangerZone danger : dangerZones) {
            if (!danger.threatens(resident.x(), resident.z(), 12f)) continue;
            float d = distance(resident.x(), resident.z(), danger.x(), danger.z());
            if (d < bestDistance) { bestDistance = d; nearest = danger; }
        }
        return nearest;
    }

    private void fleeFromDanger(ResidentProfile resident, float delta, float scale) {
        WorldDangerZone danger = nearestDanger(resident);
        if (danger == null) {
            perceivedDanger.remove(resident.id());
            goals.put(resident.id(), ResidentDecisionEngine.Goal.IDLE);
            resident.setActivity(ResidentProfile.Activity.IDLE);
            return;
        }
        Long previousDanger = perceivedDanger.put(resident.id(), danger.id());
        if (previousDanger == null || previousDanger.longValue() != danger.id()) {
            history.add((long)worldTimeExactSeconds, WorldHistoryLog.Type.DANGER_AVOIDED,
                resident.id(), danger.id(), "Житель заметил " + danger.label() + " и отступает");
        }
        float dx = resident.x() - danger.x();
        float dz = resident.z() - danger.z();
        float length = (float)Math.sqrt(dx * dx + dz * dz);
        if (length < 0.001f) {
            dx = (resident.id() & 1L) == 0L ? 1f : -1f;
            dz = 0.5f;
            length = (float)Math.sqrt(dx * dx + dz * dz);
        }
        float targetX = resident.x() + dx / length * 24f;
        float targetZ = resident.z() + dz / length * 24f;
        moveToward(resident, targetX, targetZ, delta, Math.max(1f, scale) * 1.65f);
    }

    private void moveToward(ResidentProfile resident, float targetX, float targetZ,
                            float delta, float scale) {
        if (delta <= 0f) return;
        float dx = targetX - resident.x();
        float dz = targetZ - resident.z();
        float length = (float)Math.sqrt(dx * dx + dz * dz);
        if (length < 0.001f) {
            navigationRoutes.remove(resident.id());
            return;
        }

        // Do not walk through lakes, rivers or the rift. Keep a cached A* route only while
        // the target remains in the same grid cell; open ground still uses a direct segment.
        float moveTargetX = targetX;
        float moveTargetZ = targetZ;
        if (WorldPathfinder.hasDirectPath(resident.x(), resident.z(), targetX, targetZ, false)) {
            navigationRoutes.remove(resident.id());
            failedNavigationTargets.remove(resident.id());
            failedNavigationUntil.remove(resident.id());
        } else {
            float[] failedTarget = failedNavigationTargets.get(resident.id());
            Double retryAt = failedNavigationUntil.get(resident.id());
            if (failedTarget != null && retryAt != null
                && retryAt > worldTimeExactSeconds
                && Math.abs(targetX - failedTarget[0]) < 6f
                && Math.abs(targetZ - failedTarget[1]) < 6f) {
                if (goals.get(resident.id()) == ResidentDecisionEngine.Goal.SOCIALIZE) {
                    goals.put(resident.id(), ResidentDecisionEngine.Goal.EXPLORE);
                }
                return;
            }
            failedNavigationTargets.remove(resident.id());
            failedNavigationUntil.remove(resident.id());
            WorldPathfinder.Route route = navigationRoutes.get(resident.id());
            if (route == null || !route.matches(targetX, targetZ, false)) {
                route = WorldPathfinder.findRoute(resident.x(), resident.z(), targetX, targetZ, false);
                if (route == null) {
                    navigationRoutes.remove(resident.id());
                    failedNavigationTargets.put(resident.id(), new float[] { targetX, targetZ });
                    failedNavigationUntil.put(resident.id(), worldTimeExactSeconds + 2.5d);
                    ResidentDecisionEngine.Goal goal = goals.get(resident.id());
                    if (goal == ResidentDecisionEngine.Goal.SEEK_FOOD
                        || goal == ResidentDecisionEngine.Goal.SEEK_WATER
                        || goal == ResidentDecisionEngine.Goal.WORK) {
                        WorldResourceNode failed = findTarget(resident.id());
                        if (failed != null) {
                            Map<Long,Double> failedRoutes=failedResourceRoutes.get(resident.id());
                            if (failedRoutes==null) {
                                failedRoutes=new HashMap<>();
                                failedResourceRoutes.put(resident.id(),failedRoutes);
                            }
                            failedRoutes.put(failed.id(), worldTimeExactSeconds + 24d);
                        }
                        releaseTarget(resident.id());
                        goals.put(resident.id(), ResidentDecisionEngine.Goal.EXPLORE);
                    } else if (goal == ResidentDecisionEngine.Goal.SOCIALIZE) {
                        goals.put(resident.id(), ResidentDecisionEngine.Goal.EXPLORE);
                    } else if (goal == ResidentDecisionEngine.Goal.EXPLORE) {
                        explorationTargets.remove(resident.id());
                    }
                    return;
                }
                navigationRoutes.put(resident.id(), route);
            }
            float[] waypoint = route.waypoint(resident.x(), resident.z());
            if (waypoint == null) {
                navigationRoutes.remove(resident.id());
            } else {
                moveTargetX = waypoint[0];
                moveTargetZ = waypoint[1];
            }
        }

        dx = moveTargetX - resident.x();
        dz = moveTargetZ - resident.z();
        length = (float)Math.sqrt(dx * dx + dz * dz);
        if (length < 0.001f) return;

        float repelX = 0f, repelZ = 0f;
        List<ResidentProfile> nearby = nearbyResidents(resident.x(), resident.z(), 3f);
        for (ResidentProfile other : nearby) {
            if (other.id() == resident.id()) continue;
            float rx = resident.x() - other.x();
            float rz = resident.z() - other.z();
            float d2 = rx * rx + rz * rz;
            if (d2 < 0.001f) {
                float angle = (float)((mix64(pairKey(resident.id(), other.id())) >>> 11)
                    * 0x1.0p-53 * Math.PI * 2.0);
                // Pair hashing is symmetric; invert the direction by ID so two residents
                // occupying the exact same point do not receive the same escape vector.
                float side = resident.id() < other.id() ? -1f : 1f;
                rx = (float)Math.cos(angle) * side;
                rz = (float)Math.sin(angle) * side;
                d2 = 1f;
            }
            if (d2 < 9f) {
                float distance = (float)Math.sqrt(d2);
                float strength = (3f - distance) / 3f;
                repelX += rx / distance * strength;
                repelZ += rz / distance * strength;
            }
        }
        float steerX = dx / length + repelX * 1.6f;
        float steerZ = dz / length + repelZ * 1.6f;
        float steerLength = (float)Math.sqrt(steerX * steerX + steerZ * steerZ);
        if (steerLength < 0.12f) {
            float repelLength = (float)Math.sqrt(repelX * repelX + repelZ * repelZ);
            if (repelLength > 0.2f) {
                steerX = repelX / repelLength;
                steerZ = repelZ / repelLength;
            } else {
                steerX = dx / length;
                steerZ = dz / length;
            }
            steerLength = 1f;
        }
        float speed = (resident.isChild() ? 0.72f : 1.15f) * scale;
        float step = Math.min(length, speed * delta);
        float nextX = resident.x() + steerX / steerLength * step;
        float nextZ = resident.z() + steerZ / steerLength * step;

        // A final local collision check keeps residents from occupying the same point.
        boolean blocked = false;
        for (ResidentProfile other : nearby) {
            if (other.id() == resident.id()) continue;
            float separationX = nextX - other.x();
            float separationZ = nextZ - other.z();
            float nextDistanceSquared = separationX * separationX + separationZ * separationZ;
            float currentX = resident.x() - other.x();
            float currentZ = resident.z() - other.z();
            float currentDistanceSquared = currentX * currentX + currentZ * currentZ;
            if (nextDistanceSquared < 0.85f * 0.85f
                && nextDistanceSquared <= currentDistanceSquared + 0.0001f) {
                blocked = true;
                break;
            }
        }
        if (blocked) {
            float sideX = -dz / length;
            float sideZ = dx / length;
            float sign = (resident.id() & 1L) == 0L ? 1f : -1f;
            float sideStep = Math.min(step, 0.55f * delta);
            boolean foundSideStep = false;
            for (int attempt = 0; attempt < 2; attempt++) {
                float direction = attempt == 0 ? sign : -sign;
                float alternateX = resident.x() + sideX * direction * sideStep;
                float alternateZ = resident.z() + sideZ * direction * sideStep;
                if (!WorldPathfinder.isWalkable(alternateX, alternateZ, false)) continue;
                boolean alternateBlocked = false;
                for (ResidentProfile other : nearby) {
                    if (other.id() == resident.id()) continue;
                    float sx = alternateX - other.x();
                    float sz = alternateZ - other.z();
                    float alternateDistanceSquared = sx * sx + sz * sz;
                    float currentX = resident.x() - other.x();
                    float currentZ = resident.z() - other.z();
                    float currentDistanceSquared = currentX * currentX + currentZ * currentZ;
                    if (alternateDistanceSquared < 0.85f * 0.85f
                        && alternateDistanceSquared <= currentDistanceSquared + 0.0001f) {
                        alternateBlocked = true;
                        break;
                    }
                }
                if (alternateBlocked) continue;
                nextX = alternateX;
                nextZ = alternateZ;
                foundSideStep = true;
                break;
            }
            if (!foundSideStep) return;
        }
        if (!WorldPathfinder.isWalkable(nextX, nextZ, false)) {
            // Crowd steering must never push a resident into water or the rift. Retry the
            // same step directly toward the active waypoint before declaring it blocked.
            nextX = resident.x() + dx / length * step;
            nextZ = resident.z() + dz / length * step;
        }
        if (WorldPathfinder.isWalkable(nextX, nextZ, false)) {
            resident.setPosition(nextX, nextZ);
        }
    }

    private void acquireTarget(ResidentProfile resident) {
        if (findTarget(resident.id()) != null) return;
        ResidentDecisionEngine.Goal goal = goals.get(resident.id());
        WorldResourceNode.Type wanted = null;
        if (goal == ResidentDecisionEngine.Goal.SEEK_FOOD) wanted = WorldResourceNode.Type.FOOD;
        else if (goal == ResidentDecisionEngine.Goal.SEEK_WATER) wanted = WorldResourceNode.Type.WATER;
        else if (goal == ResidentDecisionEngine.Goal.WORK) wanted = workType(resident.profession());
        if (wanted == null) return;

        WorldResourceNode best = null;
        float bestCost = Float.MAX_VALUE;
        for (WorldResourceNode node : resources) {
            if (node.type() != wanted || node.isDepleted()) continue;
            Map<Long, Double> failed = failedResourceRoutes.get(resident.id());
            if (failed != null) {
                Double retryAt = failed.get(node.id());
                if (retryAt != null && retryAt > worldTimeExactSeconds) continue;
                if (retryAt != null) failed.remove(node.id());
            }
            if (node.reservedBy() != -1L && node.reservedBy() != resident.id()) continue;
            float d = distance(resident.x(), resident.z(), node.x(), node.z());
            if (naturalNodes!=null && d>95) continue;
            int crowd = nearbyResidents(node.x(), node.z(), 5f).size();
            float cost = ResidentDecisionEngine.targetCost(d, crowd, node.amount(),
                resident.diligence(), false);
            if (cost < bestCost) { bestCost = cost; best = node; }
        }
        if (best != null && best.reserve(resident.id())) targets.put(resident.id(), best.id());
    }

    private WorldResourceNode findTarget(long residentId) {
        Long targetId = targets.get(residentId);
        if (targetId == null) return null;
        for (WorldResourceNode node : resources) if (node.id() == targetId) return node;
        return null;
    }

    private void releaseTarget(long residentId) {
        WorldResourceNode node = findTarget(residentId);
        if (node != null) node.release(residentId);
        targets.remove(residentId);
    }

    private boolean hasResource(WorldResourceNode.Type type) {
        for (WorldResourceNode node : resources) if (node.type() == type && !node.isDepleted()) return true;
        return false;
    }

    private boolean hasWorkResource(ResidentProfile.Profession profession) {
        WorldResourceNode.Type type = workType(profession);
        return type != null && hasResource(type);
    }

    private WorldResourceNode.Type workType(ResidentProfile.Profession profession) {
        if (profession == ResidentProfile.Profession.WOODCUTTER
            || profession == ResidentProfile.Profession.BUILDER) return WorldResourceNode.Type.WOOD;
        if (profession == ResidentProfile.Profession.STONECUTTER) return WorldResourceNode.Type.STONE;
        if (profession == ResidentProfile.Profession.MINER
            || profession == ResidentProfile.Profession.CRAFTSMAN) return WorldResourceNode.Type.ORE;
        if (profession == ResidentProfile.Profession.GATHERER
            || profession == ResidentProfile.Profession.FARMER) return WorldResourceNode.Type.FOOD;
        return null;
    }

    private static ResidentProfile.Activity activityFor(WorldResourceNode.Type type) {
        switch (type) {
            case FOOD: return ResidentProfile.Activity.GATHERING_BERRIES;
            case WOOD: return ResidentProfile.Activity.CHOPPING_TREE;
            case STONE: return ResidentProfile.Activity.MINING_STONE;
            case ORE: return ResidentProfile.Activity.MINING_ORE;
            case WATER: return ResidentProfile.Activity.COLLECTING_WATER;
            default: return ResidentProfile.Activity.IDLE;
        }
    }

    private static String harvestDescription(WorldResourceNode.Type type) {
        switch (type) {
            case FOOD: return "Собирает ягоды";
            case WOOD: return "Рубит дерево";
            case STONE: return "Добывает камень";
            case ORE: return "Добывает руду";
            case WATER:
            default: return "Набирает воду";
        }
    }

    static boolean closeKin(ResidentProfile a, ResidentProfile b) {
        return a.id()==b.motherId() || a.id()==b.fatherId() ||
            b.id()==a.motherId() || b.id()==a.fatherId() ||
            (a.motherId()>=0 && a.motherId()==b.motherId()) ||
            (a.fatherId()>=0 && a.fatherId()==b.fatherId());
    }

    private float socialCompatibility(ResidentProfile first, ResidentProfile second) {
        float sociability = (first.sociability() + second.sociability()) * 0.5f;
        float curiositySimilarity = 1f - Math.abs(first.curiosity() - second.curiosity());
        float temperamentDifference = Math.abs(first.courage() - second.courage());
        float diligenceDifference = Math.abs(first.diligence() - second.diligence());
        return sociability * 0.55f + curiositySimilarity * 0.25f
            - temperamentDifference * 0.45f - diligenceDifference * 0.15f;
    }

    private ResidentProfile findSocialPartner(ResidentProfile resident, float radius) {
        ResidentProfile best = null;
        float bestCost = Float.MAX_VALUE;
        for (ResidentProfile other : nearbyResidents(resident.x(), resident.z(), radius)) {
            if (other.id() == resident.id() || !other.isAlive()) continue;
            float relation = relationship(resident.id(), other.id());
            if (relation < -55f) continue;
            float d = distance(resident.x(), resident.z(), other.x(), other.z());
            float cost = d + Math.max(0f, -relation) * 0.045f
                - Math.max(0f, relation) * 0.008f;
            if (cost < bestCost) { bestCost = cost; best = other; }
        }
        return best;
    }

    private void rebuildSpatialGrid() {
        spatialGrid.clear();
        for (ResidentProfile resident : residents) {
            if (!resident.isAlive()) continue;
            long key = cellKey(cell(resident.x()), cell(resident.z()));
            ArrayList<ResidentProfile> cell=spatialGrid.get(key);
            if (cell==null) {
                cell=new ArrayList<>();
                spatialGrid.put(key,cell);
            }
            cell.add(resident);
        }
    }

    private List<ResidentProfile> nearbyResidents(float x, float z, float radius) {
        ArrayList<ResidentProfile> result = new ArrayList<>();
        int minX = cell(x - radius), maxX = cell(x + radius);
        int minZ = cell(z - radius), maxZ = cell(z + radius);
        float radiusSquared = radius * radius;
        for (int gx = minX; gx <= maxX; gx++) {
            for (int gz = minZ; gz <= maxZ; gz++) {
                List<ResidentProfile> bucket = spatialGrid.get(cellKey(gx, gz));
                if (bucket == null) continue;
                for (ResidentProfile resident : bucket) {
                    float dx = resident.x() - x, dz = resident.z() - z;
                    if (dx * dx + dz * dz <= radiusSquared) result.add(resident);
                }
            }
        }
        return result;
    }

    private ResidentProfile findResident(long id) {
        return residentIndex.get(id);
    }
    private static int cell(float value) { return (int)Math.floor(value / GRID_CELL_SIZE); }
    private static long cellKey(int x, int z) { return (((long)x) << 32) ^ (z & 0xffffffffL); }
    private static long pairKey(long a, long b) {
        long low = Math.min(a, b), high = Math.max(a, b);
        return (low * 0x9e3779b97f4a7c15L) ^ high;
    }
    private static float distance(float ax, float az, float bx, float bz) {
        float dx = ax - bx, dz = az - bz;
        return (float)Math.sqrt(dx * dx + dz * dz);
    }
    private static float clamp(float value, float minimum, float maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
    private static float finite(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : value;
    }

    JSONObject snapshot() throws JSONException {
        JSONArray people=new JSONArray(), bonds=new JSONArray(), stock=new JSONArray();
        for (ResidentProfile r:residents) {
            long id=r.id();
            ru.epoch.magicworld.rpg.RpgCharacter c=r.rpgProfile().getCharacter();
            people.put(new JSONArray().put(id).put(r.sex().name()).put(r.ageDays())
                .put(r.profession().name()).put(r.x()).put(r.z()).put(r.personalitySeed)
                .put(r.motherId()).put(r.fatherId()).put(r.partnerId()).put(r.health())
                .put(r.hunger()).put(r.thirst()).put(r.fatigue()).put(r.socialNeed())
                .put(r.food()).put(r.water()).put(r.wood()).put(r.stone()).put(r.ore())
                .put(pregnancyTimers.get(id)).put(pregnancyFatherIds.get(id))
                .put(reproductionCooldowns.get(id)).put(c.getLevel()).put(c.getExperience()));
        }
        for (Map.Entry<Long,Float> bond:relationships.entrySet())
            bonds.put(new JSONArray().put(bond.getKey()).put(bond.getValue()));
        if (naturalNodes!=null) for (WorldResourceNode n:naturalNodes)
            if (n.amount()<n.maximumAmount())
                stock.put(new JSONArray().put(n.id()).put(n.amount()).put(n.recovery()));
        return new JSONObject().put("seconds",worldTimeExactSeconds).put("people",people)
            .put("bonds",bonds).put("stock",stock);
    }

    void restore(JSONObject data) throws JSONException {
        JSONArray people=data.getJSONArray("people"), bonds=data.getJSONArray("bonds");
        if (people.length()>20000 || bonds.length()>8192) throw new JSONException("Population limit");
        residents.clear(); residentIndex.clear(); goals.clear(); decisionTimers.clear();
        relationships.clear(); pregnancyTimers.clear(); pregnancyFatherIds.clear();
        reproductionCooldowns.clear(); nextResidentId=1;
        worldTimeExactSeconds=data.getDouble("seconds");
        nextRecovery=Math.floor(worldTimeExactSeconds)+1;
        for (int i=0;i<people.length();i++) {
            JSONArray a=people.getJSONArray(i);
            long id=a.getLong(0);
            ResidentProfile r=new ResidentProfile(id,ResidentProfile.Sex.valueOf(a.getString(1)),
                (float)a.getDouble(2),ResidentProfile.Profession.valueOf(a.getString(3)),
                (float)a.getDouble(4),(float)a.getDouble(5),a.getLong(6),a.getLong(7),a.getLong(8));
            r.setPartnerId(a.getLong(9));
            r.setHealth((float)a.getDouble(10));
            if (r.health()<=0) { r.die(); r.markDeathRecorded(); }
            r.setNeeds((float)a.getDouble(11),(float)a.getDouble(12),(float)a.getDouble(13),(float)a.getDouble(14));
            r.addInventory((float)a.getDouble(15),(float)a.getDouble(16),(float)a.getDouble(17),
                (float)a.getDouble(18),(float)a.getDouble(19));
            if (!a.isNull(20)) {
                pregnancyTimers.put(id,(float)a.getDouble(20));
                pregnancyFatherIds.put(id,a.getLong(21));
            }
            if (!a.isNull(22)) reproductionCooldowns.put(id,(float)a.getDouble(22));
            ru.epoch.magicworld.rpg.RpgCharacter c=r.rpgProfile().getCharacter();
            int level=Math.min(100,a.getInt(23));
            for(int j=1;j<level;j++) c.addExperience(c.getExperienceToNextLevel());
            c.addExperience(a.getInt(24));
            addResident(r);
        }
        for(int i=0;i<bonds.length();i++) {
            JSONArray a=bonds.getJSONArray(i);
            relationships.put(a.getLong(0),(float)a.getDouble(1));
        }
        JSONArray stock=data.getJSONArray("stock");
        for (int i=0;i<stock.length();i++) {
            JSONArray a=stock.getJSONArray(i);
            int index=a.getInt(0)-10_000_000;
            if(index>=0 && index<naturalNodes.size())
                naturalNodes.get(index).restoreState((float)a.getDouble(1),(float)a.getDouble(2));
        }
    }
}
