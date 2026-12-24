package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ResidentSimulationCoreTest {
    @Test public void fixedStepSimulationAdvancesNeedsAndWorldTime() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 7L);
        sim.addResident(resident);
        float before = resident.hunger();
        sim.advance(10f);
        assertTrue(sim.worldTimeSeconds() >= 9L);
        assertTrue(resident.hunger() > before);
    }

    @Test public void residentAutonomouslyGathersFoodAndWater() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(1L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 4L);
        resident.setNeeds(85f, 86f, 10f, 10f);
        sim.addResident(resident);
        sim.addResource(new WorldResourceNode(1L, WorldResourceNode.Type.FOOD, 2f, 0f, 20f));
        sim.addResource(new WorldResourceNode(2L, WorldResourceNode.Type.WATER, 0f, 2f, 20f));
        sim.advance(20f);
        assertTrue(resident.food() > 0f || resident.water() > 0f
            || resident.hunger() < 85f || resident.thirst() < 86f);
    }

    @Test public void residentsDoNotReserveTheSameResourceNode() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile first = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            30f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 1L);
        ResidentProfile second = new ResidentProfile(2L, ResidentProfile.Sex.MALE,
            30f * 365.25f, ResidentProfile.Profession.NONE, 0.5f, 0f, 2L);
        first.setNeeds(90f, 10f, 10f, 10f);
        second.setNeeds(90f, 10f, 10f, 10f);
        sim.addResident(first);
        sim.addResident(second);
        WorldResourceNode food = new WorldResourceNode(1L, WorldResourceNode.Type.FOOD, 3f, 0f, 50f);
        sim.addResource(food);
        sim.advance(2f);
        assertTrue(food.reservedBy() == first.id() || food.reservedBy() == second.id()
            || food.amount() < 50f);
    }

    @Test public void socialContactBuildsRelationshipOverTime() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile first = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 3L);
        ResidentProfile second = new ResidentProfile(2L, ResidentProfile.Sex.MALE,
            26f * 365.25f, ResidentProfile.Profession.NONE, 1f, 0f, 4L);
        first.setNeeds(10f, 10f, 10f, 95f);
        second.setNeeds(10f, 10f, 10f, 95f);
        sim.addResident(first);
        sim.addResident(second);
        for (int i = 0; i < 4; i++) sim.advance(8f);
        assertTrue(Math.abs(sim.relationship(first.id(), second.id())) > 0.001f);
        assertEquals(second.id(), first.partnerId());
        assertEquals(first.id(), second.partnerId());
        boolean bondRecorded = false;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.SOCIAL_BOND) bondRecorded = true;
        }
        assertTrue("new family bonds should be written to world history", bondRecorded);
    }

    @Test public void incompatiblePersonalitiesDevelopNegativeRelationships() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile first = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 1L);
        ResidentProfile second = new ResidentProfile(2L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 1f, 0f, 3L);
        first.setNeeds(10f, 10f, 10f, 95f);
        second.setNeeds(10f, 10f, 10f, 95f);
        sim.addResident(first);
        sim.addResident(second);
        for (int i = 0; i < 3; i++) sim.advance(8f);
        assertTrue("personality mismatch should produce a negative relationship",
            sim.relationship(first.id(), second.id()) < 0f);
        boolean conflictRecorded = false;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.SOCIAL_CONFLICT) conflictRecorded = true;
        }
        assertTrue("serious incompatibility should be written to world history", conflictRecorded);
    }

    @Test public void residentsPrioritizeFleeingFromNearbyDanger() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(1L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 2f, 0f, 11L);
        sim.addResident(resident);
        sim.addDangerZone(new WorldDangerZone(7L, 0f, 0f, 5f));
        sim.advance(2f);
        assertEquals(ResidentDecisionEngine.Goal.FLEE, sim.goalOf(resident.id()));
        assertTrue("resident should increase distance from the danger zone", resident.x() > 2f);
        boolean dangerRecorded = false;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.DANGER_AVOIDED) dangerRecorded = true;
        }
        assertTrue("danger perception should be recorded in world history", dangerRecorded);
    }

    @Test public void inactiveDangerZonesDoNotTriggerFleeing() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(3L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 1f, 0f, 13L);
        WorldDangerZone danger = new WorldDangerZone(10L, 0f, 0f, 8f);
        danger.setActive(false);
        sim.addResident(resident);
        sim.addDangerZone(danger);
        sim.advance(2f);
        assertTrue(sim.goalOf(resident.id()) != ResidentDecisionEngine.Goal.FLEE);
    }

    @Test public void residentsResumeNormalPlanningAfterDangerIsRemoved() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 2f, 0f, 12L);
        sim.addResident(resident);
        sim.addDangerZone(new WorldDangerZone(9L, 0f, 0f, 5f));
        sim.advance(2f);
        assertEquals(ResidentDecisionEngine.Goal.FLEE, sim.goalOf(resident.id()));
        assertTrue(sim.removeDangerZone(9L));
        sim.advance(2f);
        assertEquals(ResidentDecisionEngine.Goal.EXPLORE, sim.goalOf(resident.id()));
    }

    @Test public void historyIsBounded() {
        WorldHistoryLog log = new WorldHistoryLog(32);
        for (int i = 0; i < 100; i++) {
            log.add(i, WorldHistoryLog.Type.RESOURCE_FOUND, i, -1L, "test");
        }
        assertEquals(32, log.size());
        assertEquals(68L, log.snapshot().get(0).worldTimeSeconds);
    }
}
