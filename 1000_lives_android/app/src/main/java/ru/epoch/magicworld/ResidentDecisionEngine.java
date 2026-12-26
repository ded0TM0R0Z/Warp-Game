package ru.epoch.magicworld;

/** Deterministic utility-based planner. It does not depend on Android or map rendering. */
public final class ResidentDecisionEngine {
    public enum Goal { FLEE, DRINK, EAT, SEEK_WATER, SEEK_FOOD, REST, SOCIALIZE, WORK, PLAY, EXPLORE, IDLE }

    public static final class Context {
        public final int ageYears;
        public final ResidentProfile.Profession profession;
        public final float hunger, thirst, fatigue, socialNeed;
        public final float carriedFood, carriedWater;
        public final float curiosity;
        public final boolean foodAvailable, waterAvailable, workAvailable, partnerAvailable, dangerNearby;

        public Context(int ageYears, ResidentProfile.Profession profession,
                       float hunger, float thirst, float fatigue, float socialNeed,
                       float carriedFood, float carriedWater, boolean foodAvailable,
                       boolean waterAvailable, boolean workAvailable, boolean partnerAvailable,
                       boolean dangerNearby) {
            this(ageYears, profession, hunger, thirst, fatigue, socialNeed, carriedFood,
                carriedWater, foodAvailable, waterAvailable, workAvailable, partnerAvailable,
                dangerNearby, 0.5f);
        }

        public Context(int ageYears, ResidentProfile.Profession profession,
                       float hunger, float thirst, float fatigue, float socialNeed,
                       float carriedFood, float carriedWater, boolean foodAvailable,
                       boolean waterAvailable, boolean workAvailable, boolean partnerAvailable,
                       boolean dangerNearby, float curiosity) {
            this.ageYears = Math.max(0, ageYears);
            this.profession = profession == null ? ResidentProfile.Profession.NONE : profession;
            this.hunger = clamp(hunger);
            this.thirst = clamp(thirst);
            this.fatigue = clamp(fatigue);
            this.socialNeed = clamp(socialNeed);
            this.carriedFood = Math.max(0f, finite(carriedFood));
            this.carriedWater = Math.max(0f, finite(carriedWater));
            this.curiosity = clamp(curiosity);
            this.foodAvailable = foodAvailable;
            this.waterAvailable = waterAvailable;
            this.workAvailable = workAvailable;
            this.partnerAvailable = partnerAvailable;
            this.dangerNearby = dangerNearby;
        }
    }

    public static final class Decision {
        public final Goal goal;
        public final float score;
        Decision(Goal goal, float score) { this.goal = goal; this.score = score; }
    }

    private ResidentDecisionEngine() { }

    public static Decision choose(Context c) {
        if (c == null) throw new IllegalArgumentException("context is required");
        if (c.dangerNearby) return new Decision(Goal.FLEE, 1000f);

        Decision best = new Decision(Goal.IDLE, 8f);
        // Exploration is a deliberate curiosity-driven activity, not the default state.
        if (c.curiosity >= 0.72f) best = prefer(best, Goal.EXPLORE, 18f + c.curiosity * 8f);
        if (c.thirst >= 48f && c.carriedWater > 0.1f) best = prefer(best, Goal.DRINK,
            28f + (c.thirst - 48f) * 2.2f + (c.carriedWater > 0f ? 16f : 0f));
        if (c.hunger >= 35f && c.carriedFood > 0.1f) best = prefer(best, Goal.EAT,
            24f + (c.hunger - 35f) * 1.8f);
        if (c.ageYears < 14) {
            if (c.thirst >= 48f && c.carriedWater <= 0.1f && c.waterAvailable)
                best = prefer(best, Goal.SEEK_WATER, 38f + (c.thirst - 48f) * 1.7f);
            if (c.fatigue >= 78f) best = prefer(best, Goal.REST, 36f + (c.fatigue - 78f) * 1.8f);
            if (c.hunger >= 76f && c.foodAvailable) best = prefer(best, Goal.SEEK_FOOD,
                44f + (c.hunger - 76f) * 1.5f);
            if (c.socialNeed >= 58f && c.partnerAvailable) best = prefer(best, Goal.PLAY,
                32f + (c.socialNeed - 58f) * 0.8f);
            return best;
        }

        if (c.thirst >= 42f && c.carriedWater <= 0.1f && c.waterAvailable)
            best = prefer(best, Goal.SEEK_WATER, 32f + (c.thirst - 42f) * 1.7f);
        if (c.hunger >= 38f && c.carriedFood <= 0.1f && c.foodAvailable)
            best = prefer(best, Goal.SEEK_FOOD, 26f + (c.hunger - 38f) * 1.6f);

        if (c.fatigue >= 58f) best = prefer(best, Goal.REST,
            18f + (c.fatigue - 58f) * 1.55f);
        if (c.socialNeed >= 62f && c.partnerAvailable) best = prefer(best, Goal.SOCIALIZE,
            18f + (c.socialNeed - 62f) * 0.9f + 12f * traitSociability(c.socialNeed));
        if (c.workAvailable && c.fatigue < 82f && c.hunger < 82f && c.thirst < 82f) {
            float professionWeight = professionWeight(c.profession);
            if (professionWeight > 0f) best = prefer(best, Goal.WORK, 22f + professionWeight);
        }
        return best;
    }

    /** Lower cost means a better resource target; crowding and failed routes are penalized. */
    public static float targetCost(float distance, int nearbyWorkers, float amount,
                                   float traitBonus, boolean recentlyFailed) {
        float safeDistance = Math.max(0f, finite(distance));
        int crowd = Math.max(0, nearbyWorkers);
        float supply = Math.max(0f, finite(amount));
        float trait = Math.max(0f, Math.min(1f, finite(traitBonus)));
        return safeDistance * 1.2f + crowd * 32f - supply * 2.5f - trait * 10f
            + (recentlyFailed ? 180f : 0f);
    }

    /** Prevents goal oscillation when two utilities are almost equal. */
    public static boolean shouldSwitch(Decision current, Decision candidate, float margin) {
        if (candidate == null) return false;
        if (current == null) return true;
        if (candidate.goal == current.goal) return false;
        return candidate.score > current.score + Math.max(0f, finite(margin));
    }

    private static Decision prefer(Decision current, Goal goal, float score) {
        return score > current.score ? new Decision(goal, score) : current;
    }
    private static float professionWeight(ResidentProfile.Profession profession) {
        switch (profession) {
            case GATHERER: return 18f;
            case FARMER: return 17f;
            case HUNTER: return 16f;
            case WOODCUTTER: return 15f;
            case STONECUTTER: return 15f;
            case MINER: return 15f;
            case CRAFTSMAN: return 14f;
            case BUILDER: return 13f;
            case GUARD: return 12f;
            case SCHOLAR: return 10f;
            default: return 0f;
        }
    }
    private static float traitSociability(float socialNeed) {
        return Math.max(0f, Math.min(1f, socialNeed / 100f));
    }
    private static float finite(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : value;
    }
    private static float clamp(float value) { return Math.max(0f, Math.min(100f, finite(value))); }
}
