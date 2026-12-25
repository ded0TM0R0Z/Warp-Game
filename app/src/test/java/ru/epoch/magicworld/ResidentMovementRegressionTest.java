package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ResidentMovementRegressionTest {
    @Test public void ordinaryResidentsStayPutWithoutAReasonToRoam() {
        ResidentSimulationCore simulation = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(991L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 1L);
        simulation.addResident(resident);
        simulation.advance(2f);
        assertEquals(ResidentDecisionEngine.Goal.IDLE, simulation.goalOf(resident.id()));
        assertEquals(ResidentProfile.Activity.IDLE, resident.activity());
        assertEquals("low-curiosity residents must not wander without a purpose",
            0f, resident.x() * resident.x() + resident.z() * resident.z(), 0.0001f);
    }

    @Test public void curiousResidentsExploreAndFaceTheirActualMovementDirection() {
        ResidentSimulationCore simulation = new ResidentSimulationCore();
        ResidentProfile resident = new ResidentProfile(991L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 8L);
        simulation.addResident(resident);
        simulation.advance(2f);
        float dx = resident.x();
        float dz = resident.z();
        assertTrue("curiosity should produce deliberate exploration",
            dx * dx + dz * dz > 0.04f);
        assertEquals("yaw zero must face world +Z and follow actual movement",
            (float)Math.atan2(dx, dz), resident.headingRadians(), 0.0001f);
        assertEquals(ResidentProfile.Activity.WALKING, resident.activity());
    }

    @Test public void modelForwardAxisIsPositiveZ() {
        ResidentProfile resident = new ResidentProfile(992L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 992L);
        resident.setPosition(0f, 2f);
        assertEquals(0f, resident.headingRadians(), 0.0001f);
        resident.setPosition(2f, 2f);
        assertEquals((float)(Math.PI * 0.5), resident.headingRadians(), 0.0001f);
    }

    @Test public void facingDoesNotChangeWhenPositionDoesNotChange() {
        ResidentProfile resident = new ResidentProfile(993L, ResidentProfile.Sex.MALE,
            25f * 365.25f, ResidentProfile.Profession.NONE, 0f, 0f, 993L);
        resident.setPosition(2f, 0f);
        float heading = resident.headingRadians();
        resident.setPosition(2f, 0f);
        assertEquals(heading, resident.headingRadians(), 0.0001f);
    }
}
