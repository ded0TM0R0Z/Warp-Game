package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class WorldResourceRegenerationIntegrationTest {
    @Test public void residentSimulationAdvancesRenewableResourceRecovery() {
        ResidentSimulationCore simulation = new ResidentSimulationCore();
        WorldResourceNode food = new WorldResourceNode(
            901L, WorldResourceNode.Type.FOOD, 0f, 0f, 8f, 0.25f);
        assertEquals(true, food.reserve(1L));
        assertEquals(8f, food.harvest(1L, 8f), 0.0001f);
        simulation.addResource(food);
        simulation.advance(4f);
        assertEquals(1f, food.amount(), 0.0001f);
        boolean recoveryRecorded = false;
        for (WorldHistoryLog.Event event : simulation.history().snapshot()) {
            if (event.type == WorldHistoryLog.Type.RESOURCE_REGENERATED
                && event.relatedId == food.id()) recoveryRecorded = true;
        }
        assertEquals(true, recoveryRecorded);
    }
}
