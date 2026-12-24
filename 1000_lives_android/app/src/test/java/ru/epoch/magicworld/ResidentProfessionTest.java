package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ResidentProfessionTest {
    @Test public void adultAcquiresProfessionOnlyWhenWorkIsNeeded() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(51L, ResidentProfile.Sex.MALE,
            24f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 51L);
        sim.addResident(resident);
        sim.advance(1f);
        assertEquals(ResidentProfile.Profession.NONE, resident.profession());

        sim.addResource(new WorldResourceNode(501L, WorldResourceNode.Type.WOOD,
            3f, 0f, 90f));
        sim.advance(6f);
        assertTrue("adult should choose a useful trade when the world needs workers",
            resident.profession() == ResidentProfile.Profession.WOODCUTTER
                || resident.profession() == ResidentProfile.Profession.BUILDER);
        boolean recorded = false;
        for (WorldHistoryLog.Event event : sim.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.PROFESSION_ACQUIRED
                && event.subjectId == resident.id()) recorded = true;
        }
        assertTrue("profession acquisition should enter world history", recorded);
    }

    @Test public void workforceDemandSpreadsWorkersAcrossAvailableTrades() {
        ResidentSimulationCore sim = new ResidentSimulationCore();
        ResidentProfile first = new ResidentProfile(61L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 61L);
        ResidentProfile second = new ResidentProfile(62L, ResidentProfile.Sex.FEMALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 2f, 62L);
        sim.addResident(first);
        sim.addResident(second);
        sim.addResource(new WorldResourceNode(601L, WorldResourceNode.Type.WOOD,
            4f, 0f, 100f));
        sim.advance(1f);
        assertTrue(first.profession() != ResidentProfile.Profession.NONE);
        assertTrue(second.profession() != ResidentProfile.Profession.NONE);
        assertTrue("demand should distribute workers between wood-related trades",
            first.profession() != second.profession());
    }

    @Test public void professionInheritanceIsProbabilistic() {
        ResidentProfile mother = new ResidentProfile(71L, ResidentProfile.Sex.FEMALE,
            30f * 365.25f, ResidentProfile.Profession.WOODCUTTER, 0f, 0f, 71L);
        ResidentProfile father = new ResidentProfile(72L, ResidentProfile.Sex.MALE,
            31f * 365.25f, ResidentProfile.Profession.WOODCUTTER, 0f, 0f, 72L);
        int inherited = 0;
        for (long childId = 1L; childId <= 100L; childId++) {
            if (ResidentSimulationCore.inheritedProfession(mother, father, childId)
                == ResidentProfile.Profession.WOODCUTTER) inherited++;
        }
        assertTrue("some children should inherit a matching parental profession", inherited > 30);
        assertTrue("inheritance must remain a chance, not a guarantee", inherited < 80);
        ResidentProfile noProfession = new ResidentProfile(73L, ResidentProfile.Sex.FEMALE,
            0f, ResidentProfile.Profession.NONE, 0f, 0f, 73L);
        ResidentProfile alsoNone = new ResidentProfile(74L, ResidentProfile.Sex.MALE,
            0f, ResidentProfile.Profession.NONE, 0f, 0f, 74L);
        assertEquals(ResidentProfile.Profession.NONE,
            ResidentSimulationCore.inheritedProfession(noProfession, alsoNone, 99L));
    }
    @Test public void stoneAndOreResourcesCreateMatchingMiningTrades() {
        ResidentSimulationCore stoneSimulation = new ResidentSimulationCore();
        ResidentProfile stoneWorker = new ResidentProfile(81L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 81L);
        stoneSimulation.addResident(stoneWorker);
        stoneSimulation.addResource(new WorldResourceNode(801L, WorldResourceNode.Type.STONE,
            0f, 0f, 40f));
        stoneSimulation.advance(1f);
        assertEquals(ResidentProfile.Profession.STONECUTTER, stoneWorker.profession());

        ResidentSimulationCore oreSimulation = new ResidentSimulationCore();
        ResidentProfile oreWorker = new ResidentProfile(82L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 82L);
        oreSimulation.addResident(oreWorker);
        oreSimulation.addResource(new WorldResourceNode(802L, WorldResourceNode.Type.ORE,
            0f, 0f, 40f));
        oreSimulation.advance(1f);
        assertTrue("ore deposits should create a mining or metalworking trade",
            oreWorker.profession() == ResidentProfile.Profession.MINER
                || oreWorker.profession() == ResidentProfile.Profession.CRAFTSMAN);
    }

}
