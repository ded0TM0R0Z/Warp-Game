package ru.epoch.magicworld;

/**
 * Deterministic utility-based decision layer for autonomous residents.
 * No Android dependencies: the scoring rules can be tested on the JVM.
 */
final class ResidentAI {
    enum Goal {
        DRINK, EAT, FIND_FOOD, REST, SOCIALIZE, MINE, STUDY, PATROL, CHILD_PLAY, WOODCUT, EXPLORE
    }

    private ResidentAI() { }

    static Goal chooseGoal(
        int age,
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
        return chooseGoal(age, hunger, thirst, fatigue, socialNeed, carriedFood, carriedOre,
            job, curiosity, sociability, diligence, courage, foodAvailable, oreAvailable,
            socialPartnerAvailable, false, 0f);
    }

    static Goal chooseGoal(
        int age,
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
        boolean socialPartnerAvailable,
        boolean treeAvailable,
        float carriedWood
    ) {
        Goal bestGoal = Goal.EXPLORE;
        float bestScore = 12f + clamp01(curiosity) * 14f;

        if (thirst >= 48f) {
            float score = 30f + (thirst - 48f) * 2.0f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.DRINK;
            }
        }

        if (carriedFood >= 0.8f && hunger >= 28f) {
            float score = 25f + (hunger - 28f) * 1.75f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.EAT;
            }
        }

        if (age < 12) {
            if (fatigue >= 80f) {
                float restScore = 28f + (fatigue - 80f) * 1.8f;
                if (restScore > bestScore) {
                    bestScore = restScore;
                    bestGoal = Goal.REST;
                }
            }

            float hungerThreshold = age < 6 ? 82f : 54f;
            if (foodAvailable && hunger >= hungerThreshold) {
                float forageScore = 35f + (hunger - hungerThreshold) * 1.6f;
                if (forageScore > bestScore) {
                    bestScore = forageScore;
                    bestGoal = Goal.FIND_FOOD;
                }
            }

            float playScore = 31f + clamp01(sociability) * 7f;
            if (playScore > bestScore) {
                bestScore = playScore;
                bestGoal = Goal.CHILD_PLAY;
            }
            if (socialPartnerAvailable && socialNeed >= 66f) {
                float socialScore = 30f + (socialNeed - 66f) * 1.05f
                    + clamp01(sociability) * 16f;
                if (socialScore > bestScore) {
                    bestScore = socialScore;
                    bestGoal = Goal.SOCIALIZE;
                }
            }
            return bestGoal;
        }

        boolean lumberjack = "Лесоруб".equals(job);
        if (lumberjack && treeAvailable && carriedWood < 16f &&
            hunger < 66f && thirst < 66f && fatigue < 76f) {
            float score = 48f + (16f - Math.max(0f, carriedWood)) * 0.9f
                + clamp01(diligence) * 12f;
            if (score > bestScore) {
                bestScore = score;
                bestGoal = Goal.WOODCUT;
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
                bestScore = score;
                bestGoal = Goal.PATROL;
            }
        }

        return bestGoal;
    }

    static boolean withinLocalRange(float distance, float maxDistance) {
        return distance >= 0f && maxDistance >= 0f && distance <= maxDistance;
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

    static boolean isFoodGoalActive(String state) {
        return "Идёт за пищей".equals(state) || "Ищет пищу".equals(state)
            || "Собирает".equals(state) || "Ест".equals(state);
    }

    static boolean shouldReprioritizeForHunger(
        float hunger, float threshold, boolean foodGoal, boolean waterGoal, boolean fallbackActive
    ) {
        return hunger >= threshold && !foodGoal && !waterGoal && !fallbackActive;
    }

    static boolean shouldReplan(float decisionTimer, boolean actionActive) {
        return decisionTimer <= 0f && !actionActive;
    }

    static float smoothAngle(float current, float target, float maxTurnStep) {
        float difference = target - current;
        while (difference > Math.PI) difference -= (float)(Math.PI * 2.0);
        while (difference < -Math.PI) difference += (float)(Math.PI * 2.0);
        float step = Math.max(0f, maxTurnStep);
        float next = current + Math.max(-step, Math.min(step, difference));
        while (next > Math.PI) next -= (float)(Math.PI * 2.0);
        while (next < -Math.PI) next += (float)(Math.PI * 2.0);
        return next;
    }

    static int releaseReservation(int count) {
        return Math.max(0, count - 1);
    }

    static float travelDecisionTime(float distance, float speed) {
        float safeDistance = Math.max(0f, distance);
        float safeSpeed = Math.max(0.35f, speed);
        // Add slack for obstacle detours and short-lived congestion.
        return Math.min(600f, safeDistance / safeSpeed * 1.45f + 14f);
    }

    static float steeringScore(float alignment, float turnPenalty, float safetyMargin) {
        float score = alignment * 10f - turnPenalty;
        if (safetyMargin < 0f) score += safetyMargin * 12f - 25f;
        return score;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
