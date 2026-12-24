package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ResidentAITest {
    @Test
    public void criticalThirstOutranksRoutineActivities() {
        assertEquals(ResidentAI.Goal.DRINK, ResidentAI.chooseGoal(
            30, 20f, 92f, 35f, 25f, 0f, 0f,
            "Собиратель", 0.6f, 0.5f, 0.7f, 0.4f,
            true, true, true
        ));
    }

    @Test
    public void residentEatsStoredFoodWhenHungerIsCritical() {
        assertEquals(ResidentAI.Goal.EAT, ResidentAI.chooseGoal(
            30, 91f, 12f, 20f, 20f, 3f, 0f,
            "Следопыт", 0.5f, 0.4f, 0.6f, 0.6f,
            true, true, true
        ));
    }

    @Test
    public void exhaustedResidentChoosesRestOverRoutineWork() {
        assertEquals(ResidentAI.Goal.REST, ResidentAI.chooseGoal(
            30, 12f, 10f, 98f, 20f, 0f, 0f,
            "Охотник", 0.4f, 0.4f, 0.5f, 0.7f,
            true, true, true
        ));
    }

    @Test
    public void professionAndInventoryInfluenceRoutineGoal() {
        assertEquals(ResidentAI.Goal.MINE, ResidentAI.chooseGoal(
            30, 12f, 14f, 20f, 12f, 0f, 1f,
            "Ремесленник", 0.4f, 0.3f, 0.9f, 0.4f,
            true, true, false
        ));
    }

    @Test
    public void resourceTargetsStayInsideTheLocalWorkArea() {
        assertTrue(ResidentAI.withinLocalRange(38f, 64f));
        assertTrue(!ResidentAI.withinLocalRange(88f, 64f));
        assertTrue(!ResidentAI.withinLocalRange(-1f, 64f));
    }

    @Test
    public void targetCostIncreasesWithCrowding() {
        float open = ResidentAI.targetCost(20f, 0, 5f, 0.5f, false);
        float crowded = ResidentAI.targetCost(20f, 3, 5f, 0.5f, false);
        assertTrue(crowded > open);
    }

    @Test
    public void targetCostAvoidsRecentlyFailedDestinations() {
        float normal = ResidentAI.targetCost(8f, 0, 5f, 0.5f, false);
        float failed = ResidentAI.targetCost(8f, 0, 5f, 0.5f, true);
        assertTrue(failed > normal + 100f);
    }

    @Test
    public void resourceRichTargetsArePreferredWhenDistanceIsEqual() {
        float poor = ResidentAI.targetCost(12f, 0, 1f, 0.5f, false);
        float rich = ResidentAI.targetCost(12f, 0, 8f, 0.5f, false);
        assertTrue(rich < poor);
    }
    @Test
    public void childrenPlayInsteadOfTakingAdultJobs() {
        assertEquals(ResidentAI.Goal.CHILD_PLAY, ResidentAI.chooseGoal(
            7, 10f, 10f, 12f, 18f, 0f, 0f,
            "Собиратель", 0.6f, 0.5f, 0.7f, 0.4f,
            true, true, true
        ));
    }

    @Test
    public void criticalThirstOverridesChildhoodBehavior() {
        assertEquals(ResidentAI.Goal.DRINK, ResidentAI.chooseGoal(
            7, 15f, 96f, 15f, 18f, 0f, 0f,
            "Собиратель", 0.6f, 0.5f, 0.7f, 0.4f,
            true, true, false
        ));
    }

    @Test
    public void searchingForFoodCountsAsAnActiveFoodGoal() {
        assertTrue(ResidentAI.isFoodGoalActive("Ищет пищу"));
        assertTrue(ResidentAI.isFoodGoalActive("Идёт за пищей"));
        assertTrue(!ResidentAI.isFoodGoalActive("Исследует"));
    }

    @Test
    public void expiredDecisionTimerReplansOnlyOutsideActions() {
        assertTrue(ResidentAI.shouldReplan(0f, false));
        assertTrue(!ResidentAI.shouldReplan(0f, true));
        assertTrue(!ResidentAI.shouldReplan(4f, false));
    }

    @Test
    public void steeringChoosesDetourWhenDirectPathIsBlocked() {
        float direct = ResidentAI.steeringScore(1f, 0f, -2.2f);
        float detour = ResidentAI.steeringScore(0.7f, 0.35f, -0.5f);
        assertTrue(detour > direct);
    }

    @Test
    public void steeringKeepsDirectPathWhenItIsClear() {
        float direct = ResidentAI.steeringScore(1f, 0f, 4f);
        float detour = ResidentAI.steeringScore(0.7f, 0.35f, 4f);
        assertTrue(direct > detour);
    }

    @Test
    public void travelDecisionWindowGrowsWithDistance() {
        float near = ResidentAI.travelDecisionTime(8f, 0.8f);
        float far = ResidentAI.travelDecisionTime(80f, 0.8f);
        assertTrue(far > near);
        assertTrue(far >= 150f);
        assertTrue(ResidentAI.travelDecisionTime(80f, 0f) > far);
    }

    @Test
    public void hungryChildCanForageInsteadOfPlaying() {
        assertEquals(ResidentAI.Goal.FIND_FOOD, ResidentAI.chooseGoal(
            8, 84f, 16f, 28f, 12f, 0f, 0f,
            "Собиратель", 0.6f, 0.5f, 0.8f, 0.4f,
            true, false, false
        ));
    }

    @Test
    public void exhaustedChildChoosesRestInsteadOfPlaying() {
        assertEquals(ResidentAI.Goal.REST, ResidentAI.chooseGoal(
            8, 12f, 10f, 99f, 12f, 0f, 0f,
            "Собиратель", 0.6f, 0.5f, 0.8f, 0.4f,
            false, false, false
        ));
    }

    @Test
    public void hungerReprioritizesOnceButDoesNotThrashFallbackGoals() {
        assertTrue(ResidentAI.shouldReprioritizeForHunger(90f, 78f, false, false, false));
        assertTrue(!ResidentAI.shouldReprioritizeForHunger(90f, 78f, false, false, true));
        assertTrue(!ResidentAI.shouldReprioritizeForHunger(90f, 78f, true, false, false));
        assertTrue(!ResidentAI.shouldReprioritizeForHunger(90f, 78f, false, true, false));
        assertTrue(!ResidentAI.shouldReprioritizeForHunger(70f, 78f, false, false, false));
    }

    @Test
    public void lonelyChildChoosesPlayingWithAnotherChild() {
        assertEquals(ResidentAI.Goal.SOCIALIZE, ResidentAI.chooseGoal(
            9, 10f, 10f, 12f, 95f, 0f, 0f,
            "Собиратель", 0.6f, 1f, 0.7f, 0.4f,
            false, false, true
        ));
    }

    @Test
    public void releasingTargetReservationDecrementsWithoutGoingNegative() {
        assertEquals(2, ResidentAI.releaseReservation(3));
        assertEquals(0, ResidentAI.releaseReservation(0));
        assertEquals(0, ResidentAI.releaseReservation(-4));
    }

    @Test
    public void movementHeadingCannotFlipInstantly() {
        float next = ResidentAI.smoothAngle(0f, (float)Math.PI, 0.12f);
        assertTrue(next > 0f && next <= 0.121f);
    }

    @Test
    public void movementHeadingUsesShortestTurnAcrossAngleBoundary() {
        float current = 3.10f;
        float target = -3.10f;
        float next = ResidentAI.smoothAngle(current, target, 0.2f);
        float delta = next - current;
        if (delta > Math.PI) delta -= (float)(Math.PI * 2.0);
        if (delta < -Math.PI) delta += (float)(Math.PI * 2.0);
        assertTrue(Math.abs(delta) < 0.11f);
    }

    @Test
    public void lumberjackChoosesWoodWhenNeedsAreStable() {
        assertEquals(ResidentAI.Goal.WOODCUT, ResidentAI.chooseGoal(
            30, 12f, 12f, 20f, 20f, 0f, 0f,
            "Лесоруб", 0.5f, 0.5f, 0.9f, 0.4f,
            true, true, false, true, 0f
        ));
    }

    @Test
    public void criticalThirstOutranksWoodcutting() {
        assertEquals(ResidentAI.Goal.DRINK, ResidentAI.chooseGoal(
            30, 12f, 96f, 20f, 20f, 0f, 0f,
            "Лесоруб", 0.5f, 0.5f, 0.9f, 0.4f,
            true, true, false, true, 0f
        ));
    }

}
