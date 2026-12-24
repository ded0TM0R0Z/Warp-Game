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
        sim.advance(8f);
        assertTrue(sim.worldTimeSeconds() >= 7L);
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

    @Test public void compatibleCoupleCanHaveAChildWithParentLineage() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile mother = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 3L);
        ResidentProfile father = new ResidentProfile(2L, ResidentProfile.Sex.MALE,
            26f * 365.25f, ResidentProfile.Profession.NONE, 1f, 0f, 4L);
        mother.setNeeds(10f, 10f, 10f, 95f);
        father.setNeeds(10f, 10f, 10f, 95f);
        sim.addResident(mother);
        sim.addResident(father);

        for (int i = 0; i < 13; i++) sim.advance(8f);

        assertEquals(father.id(), mother.partnerId());
        assertEquals(mother.id(), father.partnerId());
        ResidentProfile child = null;
        for (ResidentProfile resident : sim.residents()) {
            if (resident.hasParents()) {
                child = resident;
                break;
            }
        }
        assertTrue("a stable compatible couple should eventually have a child", child != null);
        assertEquals(3, sim.population());
        assertEquals(mother.id(), child.motherId());
        assertEquals(father.id(), child.fatherId());
        assertEquals(100f, sim.relationship(child.id(), mother.id()), 0.001f);
        assertEquals(100f, sim.relationship(child.id(), father.id()), 0.001f);
        assertTrue("a newborn should begin as a child", child.isChild());
        boolean birthRecorded = false;
        boolean pregnancyRecorded = false;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.BIRTH
                && event.subjectId == child.id() && event.relatedId == mother.id()) {
                birthRecorded = true;
            }
            if (event.type == WorldHistoryLog.Type.PREGNANCY_STARTED
                && event.subjectId == mother.id() && event.relatedId == father.id()) {
                pregnancyRecorded = true;
            }
        }
        assertTrue("pregnancy should be recorded in world history", pregnancyRecorded);
        assertTrue("family birth should be recorded in world history", birthRecorded);

        child.setPosition(mother.x() + 40f, mother.z());
        float distanceBeforeReturn = (float)Math.sqrt(
            (child.x() - mother.x()) * (child.x() - mother.x())
                + (child.z() - mother.z()) * (child.z() - mother.z()));
        sim.advance(0.25f);
        float distanceAfterReturn = (float)Math.sqrt(
            (child.x() - mother.x()) * (child.x() - mother.x())
                + (child.z() - mother.z()) * (child.z() - mother.z()));
        assertTrue("children should return toward a living parent when separated",
            distanceAfterReturn < distanceBeforeReturn);

        for (int i = 0; i < 20; i++) sim.advance(8f);
        assertEquals("birth cooldown should prevent an immediate second child", 3, sim.population());
        for (int i = 0; i < 12; i++) sim.advance(8f);
        assertEquals("a later pregnancy should be able to expand the family again", 4, sim.population());
        int additionalChildren = 0;
        for (ResidentProfile resident : sim.residents()) {
            if (resident.hasParents() && resident.id() != child.id()) {
                additionalChildren++;
                assertEquals(mother.id(), resident.motherId());
                assertEquals(father.id(), resident.fatherId());
            }
        }
        assertEquals(1, additionalChildren);
    }

    @Test public void pregnancyKeepsTheConceptionFatherIdentity() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile mother = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 3L);
        ResidentProfile father = new ResidentProfile(2L, ResidentProfile.Sex.MALE,
            26f * 365.25f, ResidentProfile.Profession.NONE, 1f, 0f, 4L);
        ResidentProfile newPartner = new ResidentProfile(3L, ResidentProfile.Sex.MALE,
            27f * 365.25f, ResidentProfile.Profession.NONE, 2f, 0f, 5L);
        mother.setNeeds(10f, 10f, 10f, 95f);
        father.setNeeds(10f, 10f, 10f, 95f);
        sim.addResident(mother);
        sim.addResident(father);
        for (int i = 0; i < 4; i++) sim.advance(8f);

        sim.addResident(newPartner);
        mother.setPartnerId(newPartner.id());
        father.setPartnerId(-1L);
        newPartner.setPartnerId(mother.id());
        for (int i = 0; i < 8; i++) sim.advance(8f);

        ResidentProfile child = null;
        for (ResidentProfile resident : sim.residents()) {
            if (resident.hasParents()) { child = resident; break; }
        }
        assertTrue("pregnancy should complete after the conception partner changes", child != null);
        assertEquals(mother.id(), child.motherId());
        assertEquals("lineage must retain the father present at conception",
            father.id(), child.fatherId());
    }

    @Test public void pregnancyIsCancelledAndRecordedIfTheFatherDies() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile mother = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 3L);
        ResidentProfile father = new ResidentProfile(2L, ResidentProfile.Sex.MALE,
            26f * 365.25f, ResidentProfile.Profession.NONE, 1f, 0f, 4L);
        mother.setNeeds(10f, 10f, 10f, 95f);
        father.setNeeds(10f, 10f, 10f, 95f);
        sim.addResident(mother);
        sim.addResident(father);
        for (int i = 0; i < 4; i++) sim.advance(8f);
        assertEquals(father.id(), mother.partnerId());

        father.die();
        for (int i = 0; i < 8; i++) sim.advance(8f);
        assertEquals(1, sim.population());
        boolean pregnancyLost = false;
        int deathEvents = 0;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.PREGNANCY_LOST
                && event.subjectId == mother.id() && event.relatedId == father.id()) {
                pregnancyLost = true;
            }
            if (event.type == WorldHistoryLog.Type.DEATH && event.subjectId == father.id()) {
                deathEvents++;
            }
        }
        assertTrue("interrupted pregnancy should be recorded", pregnancyLost);
        assertEquals("external resident death should be recorded exactly once", 1, deathEvents);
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
        assertEquals(-1L, first.partnerId());
        assertEquals(-1L, second.partnerId());
        boolean conflictRecorded = false;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.SOCIAL_CONFLICT) conflictRecorded = true;
        }
        assertTrue("serious incompatibility should be written to world history", conflictRecorded);
    }

    @Test public void childStaysWithTheSurvivingParent() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile mother = new ResidentProfile(1L, ResidentProfile.Sex.FEMALE,
            30f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 1L);
        ResidentProfile father = new ResidentProfile(2L, ResidentProfile.Sex.MALE,
            31f * 365.25f, ResidentProfile.Profession.NONE, 1f, 0f, 2L);
        ResidentProfile child = new ResidentProfile(3L, ResidentProfile.Sex.FEMALE,
            5f * 365.25f, ResidentProfile.Profession.NONE, 40f, 0f, 3L, 1L, 2L);
        sim.addResident(mother);
        sim.addResident(father);
        sim.addResident(child);
        mother.die();

        float before = (float)Math.sqrt(
            (child.x() - father.x()) * (child.x() - father.x())
                + (child.z() - father.z()) * (child.z() - father.z()));
        sim.advance(0.25f);
        float after = (float)Math.sqrt(
            (child.x() - father.x()) * (child.x() - father.x())
                + (child.z() - father.z()) * (child.z() - father.z()));
        assertTrue("child should follow the surviving parent", after < before);
    }

    @Test public void residentsPrioritizeFleeingFromNearbyDanger() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(1L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 2f, 0f, 11L);
        sim.addResident(resident);
        sim.addDangerZone(new WorldDangerZone(7L, 0f, 0f, 5f, WorldDangerZone.Kind.MONSTER));
        sim.advance(2f);
        assertEquals(ResidentDecisionEngine.Goal.FLEE, sim.goalOf(resident.id()));
        assertTrue("resident should increase distance from the danger zone", resident.x() > 2f);
        boolean dangerRecorded = false;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.DANGER_AVOIDED
                && event.detail.contains("монстра")) dangerRecorded = true;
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
