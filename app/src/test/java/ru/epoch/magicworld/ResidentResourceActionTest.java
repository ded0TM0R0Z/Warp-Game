package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;

public class ResidentResourceActionTest {
    private void verifyWork(ResidentProfile.Profession profession, WorldResourceNode.Type type,
                            ResidentProfile.Activity expectedActivity) {
        ResidentSimulationCore simulation = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(100L + type.ordinal(),
            ResidentProfile.Sex.MALE, 30f * 365.25f, profession, 0f, 0f, 100L + type.ordinal());
        simulation.addResident(resident);
        simulation.addResource(new WorldResourceNode(500L + type.ordinal(), type,
            0f, 0f, 20f));
        simulation.advance(2f);

        assertEquals("worker should perform the matching resource action",
            expectedActivity, resident.activity());
        float amount;
        switch (type) {
            case FOOD: amount = resident.food(); break;
            case WOOD: amount = resident.wood(); break;
            case STONE: amount = resident.stone(); break;
            case ORE: amount = resident.ore(); break;
            default: throw new AssertionError("unsupported test resource");
        }
        assertTrue("worker should add the harvested material to inventory", amount > 0.1f);

        boolean recorded = false;
        for (WorldHistoryLog.Event event : simulation.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.RESOURCE_HARVESTED
                && event.subjectId == resident.id()) recorded = true;
        }
        assertTrue("resource work should be recorded in world history", recorded);
    }

    @Test public void woodcuttersChopTreesWithoutAnimationRequirements() {
        verifyWork(ResidentProfile.Profession.WOODCUTTER, WorldResourceNode.Type.WOOD,
            ResidentProfile.Activity.CHOPPING_TREE);
    }

    @Test public void gatherersCollectBerriesWithoutAnimationRequirements() {
        verifyWork(ResidentProfile.Profession.GATHERER, WorldResourceNode.Type.FOOD,
            ResidentProfile.Activity.GATHERING_BERRIES);
    }

    @Test public void stonecuttersMineStoneWithoutAnimationRequirements() {
        verifyWork(ResidentProfile.Profession.STONECUTTER, WorldResourceNode.Type.STONE,
            ResidentProfile.Activity.MINING_STONE);
    }

    @Test public void minersExtractOreWithoutAnimationRequirements() {
        verifyWork(ResidentProfile.Profession.MINER, WorldResourceNode.Type.ORE,
            ResidentProfile.Activity.MINING_ORE);
    }
    @Test public void minedStoneIsMirroredIntoTheResidentsRpgInventory() {
        ResidentProfile resident = new ResidentProfile(109L, ResidentProfile.Sex.MALE,
            30f * 365.25f, ResidentProfile.Profession.STONECUTTER, 0f, 0f, 109L);
        resident.addInventory(0f, 0f, 0f, 2.5f, 0f);
        assertEquals(2, resident.rpgProfile().getInventory().count("stone"));
    }

}
