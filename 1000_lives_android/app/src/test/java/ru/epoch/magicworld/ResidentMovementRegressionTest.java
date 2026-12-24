package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ResidentMovementRegressionTest {
    @Test public void exploreMovesResidentAndUpdatesFacing() {
        ResidentSimulationCore simulation = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(991L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 991L);
        simulation.addResident(resident);
        float startX = resident.x();
        float startZ = resident.z();
        simulation.advance(2f);
        float dx = resident.x() - startX;
        float dz = resident.z() - startZ;
        assertTrue("EXPLORE must move instead of leaving a resident idle",
            dx * dx + dz * dz > 0.04f);
        assertEquals("facing must match actual movement",
            (float)Math.atan2(dz, dx), resident.headingRadians(), 0.0001f);
    }

    @Test public void facingDoesNotChangeWhenPositionDoesNotChange() {
        ResidentProfile resident = new ResidentProfile(992L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 992L);
        resident.setPosition(2f, 0f);
        float heading = resident.headingRadians();
        resident.setPosition(2f, 0f);
        assertEquals(heading, resident.headingRadians(), 0.0001f);
    }
}
