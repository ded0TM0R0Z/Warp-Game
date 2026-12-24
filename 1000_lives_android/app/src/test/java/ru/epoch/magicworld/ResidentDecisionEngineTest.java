package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ResidentDecisionEngineTest {
    private ResidentDecisionEngine.Context context(int age, float hunger, float thirst,
            float fatigue, float social, float food, float water, boolean foodNearby,
            boolean waterNearby, boolean work, boolean partner, boolean danger,
            ResidentProfile.Profession job) {
        return new ResidentDecisionEngine.Context(age, job, hunger, thirst, fatigue, social,
            food, water, foodNearby, waterNearby, work, partner, danger);
    }

    @Test public void dangerAlwaysOverridesNeedsAndWork() {
        ResidentDecisionEngine.Decision d = ResidentDecisionEngine.choose(context(
            30, 95f, 95f, 90f, 90f, 0f, 0f, true, true, true, true, true,
            ResidentProfile.Profession.GUARD));
        assertEquals(ResidentDecisionEngine.Goal.FLEE, d.goal);
    }

    @Test public void criticalThirstOutranksRoutineWork() {
        ResidentDecisionEngine.Decision d = ResidentDecisionEngine.choose(context(
            30, 15f, 96f, 20f, 15f, 0f, 0f, true, true, true, false, false,
            ResidentProfile.Profession.GATHERER));
        assertEquals(ResidentDecisionEngine.Goal.SEEK_WATER, d.goal);
    }

    @Test public void residentDrinksOnlyWhenWaterIsAlreadyCarried() {
        ResidentDecisionEngine.Decision d = ResidentDecisionEngine.choose(context(
            30, 10f, 96f, 10f, 10f, 0f, 2f, false, true, false, false, false,
            ResidentProfile.Profession.NONE));
        assertEquals(ResidentDecisionEngine.Goal.DRINK, d.goal);
    }

    @Test public void residentConsumesCarriedFoodBeforeSearching() {
        ResidentDecisionEngine.Decision d = ResidentDecisionEngine.choose(context(
            30, 90f, 10f, 15f, 15f, 3f, 0f, true, false, true, false, false,
            ResidentProfile.Profession.FARMER));
        assertEquals(ResidentDecisionEngine.Goal.EAT, d.goal);
    }

    @Test public void childrenDoNotTakeAdultWorkGoals() {
        ResidentDecisionEngine.Decision d = ResidentDecisionEngine.choose(context(
            8, 10f, 10f, 10f, 10f, 0f, 0f, false, false, true, false, false,
            ResidentProfile.Profession.WOODCUTTER));
        assertFalse(d.goal == ResidentDecisionEngine.Goal.WORK);
    }

    @Test public void hungryChildCanSearchForFoodInsteadOfPlaying() {
        ResidentDecisionEngine.Decision d = ResidentDecisionEngine.choose(context(
            8, 94f, 10f, 20f, 15f, 0f, 0f, true, false, true, true, false,
            ResidentProfile.Profession.NONE));
        assertEquals(ResidentDecisionEngine.Goal.SEEK_FOOD, d.goal);
    }

    @Test public void targetCostDiscouragesCrowdedAndFailedDestinations() {
        float open = ResidentDecisionEngine.targetCost(20f, 0, 5f, 0.5f, false);
        float crowded = ResidentDecisionEngine.targetCost(20f, 3, 5f, 0.5f, false);
        float failed = ResidentDecisionEngine.targetCost(20f, 0, 5f, 0.5f, true);
        assertTrue(crowded > open);
        assertTrue(failed > open);
    }

    @Test public void switchingRequiresMeaningfulUtilityAdvantage() {
        ResidentDecisionEngine.Decision current =
            new ResidentDecisionEngine.Decision(ResidentDecisionEngine.Goal.WORK, 50f);
        ResidentDecisionEngine.Decision close =
            new ResidentDecisionEngine.Decision(ResidentDecisionEngine.Goal.SOCIALIZE, 53f);
        ResidentDecisionEngine.Decision clear =
            new ResidentDecisionEngine.Decision(ResidentDecisionEngine.Goal.SOCIALIZE, 60f);
        assertFalse(ResidentDecisionEngine.shouldSwitch(current, close, 5f));
        assertTrue(ResidentDecisionEngine.shouldSwitch(current, clear, 5f));
    }

    @Test public void resourceNodeReservationPreventsTargetPileups() {
        WorldResourceNode node = new WorldResourceNode(1L, WorldResourceNode.Type.FOOD, 0f, 0f, 10f);
        assertTrue(node.reserve(10L));
        assertFalse(node.reserve(11L));
        assertEquals(4f, node.harvest(10L, 4f), 0.001f);
        node.release(10L);
        assertTrue(node.reserve(11L));
    }
}
