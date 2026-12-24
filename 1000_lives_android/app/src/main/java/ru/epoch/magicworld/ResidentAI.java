package ru.epoch.magicworld;

/**
 * Deterministic utility-based decision layer for autonomous residents.
 * No Android dependencies: the scoring rules can be tested on the JVM.
 */
final class ResidentAI {
    enum Goal {
        DRINK, EAT, FIND_FOOD, REST, SOCIALIZE, MINE, STUDY, PATROL, EXPLORE
    }

    private ResidentAI() { }

    static Goal chooseGoal(
        float hunger,
        float thirst,
        float fatigue,
        float socialNeed,
        float carriedFood,
        float carriedOre,
        String job,
        float curiosity,
        float sociability,
        float diligence,
        float courage,
        boolean foodAvailable,
        boolean oreAvailable,
        boolean socialPartnerAvailable
    ) {
        Goal bestGoal = Goal.EXPLORE;
        float bestScore = 12f + clamp01(curiosity) * 14f;

        if (thirst >= 48f) {
            bestScore = offer(bestScore, 30f + (thirst - 48f) * 2.0f);
            if (bestScore == 30f + (thirst - 48f) * 2.0f) bestGoal = Goal.DRINK;
        }

        if (carriedFood >= 0.8f && hunger >= 28f) {
            float score = 25f + (hunger - 28f) * 1.75f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.EAT;
            }
        }

        boolean gatherer = "Собиратель".equals(job);
        if (foodAvailable && (hunger >= 38f || (gatherer && carriedFood < 4.5f))) {
            float score = 22f + Math.max(0f, hunger - 38f) * 1.5f
                + (gatherer ? 26f : 0f) + clamp01(diligence) * 8f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.FIND_FOOD;
            }
        }

        if (fatigue >= 58f) {
            float score = 14f + (fatigue - 58f) * 1.55f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.REST;
            }
        }

        if (socialPartnerAvailable && socialNeed >= 58f) {
            float score = 12f + (socialNeed - 58f) * 0.95f
                + clamp01(sociability) * 18f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.SOCIALIZE;
            }
        }

        boolean craftsman = "Ремесленник".equals(job);
        boolean guardian = "Хранитель".equals(job);
        if (oreAvailable && (craftsman || guardian) && carriedOre < 12f) {
            float score = 16f + (12f - Math.max(0f, carriedOre)) * 1.35f
                + clamp01(diligence) * 11f + (guardian ? 5f : 0f);
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.MINE;
            }
        }

        if ("Маг".equals(job)) {
            float score = 28f + clamp01(curiosity) * 18f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.STUDY;
            }
        }

        if ("Охотник".equals(job) || "Следопыт".equals(job) || guardian) {
            float score = 24f + clamp01(courage) * 10f;
            if (score > bestScore) {
                bestGoal = Goal.PATROL;
            }
        }

        return bestGoal;
    }

    static float targetCost(
        float distance,
        int nearbyWorkers,
        float resourceAmount,
        float traitBonus,
        boolean recentlyFailed
    ) {
        float safeDistance = Math.max(0f, distance);
        int safeCrowd = Math.max(0, nearbyWorkers);
        float safeAmount = Math.max(0f, resourceAmount);
        float safeTrait = clamp01(traitBonus);
        return safeDistance * 1.2f + safeCrowd * 32f
            - safeAmount * 2.5f - safeTrait * 10f
            + (recentlyFailed ? 180f : 0f);
    }

    private static float offer(float current, float candidate) {
        return candidate > current ? candidate : current;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
