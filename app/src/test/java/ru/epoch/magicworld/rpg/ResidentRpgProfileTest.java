package ru.epoch.magicworld.rpg;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;

import ru.epoch.magicworld.ResidentProfile;

public class ResidentRpgProfileTest {
    @Test public void eachResidentOwnsIndependentRpgProgressAndInventory() {
        ResidentRpgProfile first = new ResidentRpgProfile("resident:1",
            0.2f, 0.8f, 0.3f, 0.9f, ResidentProfile.Profession.GUARD);
        ResidentRpgProfile second = new ResidentRpgProfile("resident:2",
            0.9f, 0.2f, 0.8f, 0.1f, ResidentProfile.Profession.SCHOLAR);

        assertNotSame(first.getCharacter(), second.getCharacter());
        assertNotSame(first.getInventory(), second.getInventory());
        assertNotSame(first.getEquipment(), second.getEquipment());
        assertTrue(first.getCharacter().getEndurance() > 0);
        assertTrue(second.getCharacter().getIntelligence() > 0);
        assertTrue(first.getCharacter().getEndurance()
            > second.getCharacter().getEndurance());
    }

    @Test public void simulationStockIsMirroredIntoStackInventory() {
        ResidentRpgProfile profile = new ResidentRpgProfile("resident:7",
            0.5f, 0.5f, 0.5f, 0.5f, ResidentProfile.Profession.NONE);

        profile.syncStock(3.9f, 2.1f, 4f, 1.8f);

        assertEquals(3, profile.getInventory().count("berries"));
        assertEquals(2, profile.getInventory().count("clean_water"));
        assertEquals(4, profile.getInventory().count("wood"));
        assertEquals(1, profile.getInventory().count("copper_ore"));
    }

    @Test public void fractionalWorkExperienceAccumulatesBeforeGrantingXp() {
        ResidentRpgProfile profile = new ResidentRpgProfile("resident:9",
            0.5f, 0.5f, 0.5f, 0.5f, ResidentProfile.Profession.NONE);

        profile.awardExperience(0.4f);
        assertEquals(0, profile.getCharacter().getExperience());
        profile.awardExperience(0.6f);
        assertEquals(1, profile.getCharacter().getExperience());
    }

    @Test public void inventoryMirroringRemovesConsumedResources() {
        ResidentRpgProfile profile = new ResidentRpgProfile("resident:8",
            0.5f, 0.5f, 0.5f, 0.5f, ResidentProfile.Profession.NONE);
        profile.syncStock(5f, 3f, 2f, 1f);
        profile.syncStock(2f, 1f, 2f, 1f);

        assertEquals(2, profile.getInventory().count("berries"));
        assertEquals(1, profile.getInventory().count("clean_water"));
        assertEquals(2, profile.getInventory().count("wood"));
        assertEquals(1, profile.getInventory().count("copper_ore"));
    }
}
