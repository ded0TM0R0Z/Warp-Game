package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.*;

import ru.epoch.magicworld.rpg.RpgCharacter;
import ru.epoch.magicworld.rpg.RpgProfile;

public class PlayerProgressionSystemTest {
    private static AttributeTrainingZones.Zone zone(AttributeTrainingZones.Attribute attribute) {
        for (AttributeTrainingZones.Zone zone : AttributeTrainingZones.all()) {
            if (zone.attribute == attribute) return zone;
        }
        throw new AssertionError("Missing training zone for " + attribute);
    }

    private static void advanceTenSeconds(PlayerProgressionSystem system, RpgProfile profile,
                                          AttributeTrainingZones.Zone zone, boolean meditating) {
        system.advance(profile, zone, meditating, 0L);
        for (long time = 1_000L; time <= 10_000L; time += 1_000L) {
            system.advance(profile, zone, meditating, time);
        }
    }

    @Test public void enduranceControlsHealthAndStrengthControlsPhysicalDamage() {
        RpgCharacter character = new RpgCharacter();
        int baseHealth = character.maxHealth();
        int baseDamage = character.physicalDamage();
        assertTrue(character.trainEndurance());
        assertTrue(character.trainStrength());
        assertEquals(baseHealth + 15, character.maxHealth());
        assertEquals(baseDamage + 3, character.physicalDamage());
    }

    @Test public void wisdomRaisesManaAndSpellPower() {
        RpgCharacter character = new RpgCharacter();
        int baseMana = character.maxMana();
        int baseSpellPower = character.spellPower();
        assertTrue(character.trainWisdom());
        assertEquals(baseMana + 12, character.maxMana());
        assertEquals(baseSpellPower + 2, character.spellPower());
    }

    @Test public void strengthTrainingRequiresFiveStrikesInsideItsZone() {
        RpgProfile profile = new RpgProfile("player:test-strength", 8, 40);
        PlayerProgressionSystem system = new PlayerProgressionSystem();
        AttributeTrainingZones.Zone zone = zone(AttributeTrainingZones.Attribute.STRENGTH);
        profile.getCharacter().restoreProgress(1, 0, 0, zone.requiredAttribute,
            0, 0, 0, 0, 0, 0, 0, 100, 40);
        for (int i = 0; i < 4; i++) {
            system.recordPhysicalHit(profile, zone, i);
            assertEquals(zone.requiredAttribute, profile.getCharacter().getStrength());
        }
        PlayerProgressionSystem.Update result = system.recordPhysicalHit(profile, zone, 5L);
        assertTrue(result.changed);
        assertEquals(zone.requiredAttribute + 1, profile.getCharacter().getStrength());
    }

    @Test public void enduranceZoneRaisesAttributeWhenCharacterMeetsItsRequirement() {
        RpgProfile profile = new RpgProfile("player:test-endurance", 8, 40);
        AttributeTrainingZones.Zone zone = zone(AttributeTrainingZones.Attribute.ENDURANCE);
        RpgCharacter character = profile.getCharacter();
        character.restoreProgress(1, 0, 0, 0, 0, 0, 0, 0, 0,
            zone.requiredAttribute, 0, 100, 40);
        int oldHealthLimit = character.maxHealth();
        PlayerProgressionSystem system = new PlayerProgressionSystem();
        advanceTenSeconds(system, profile, zone, false);
        assertEquals(zone.requiredAttribute + 1, character.getEndurance());
        assertEquals(oldHealthLimit + 15, character.maxHealth());
    }

    @Test public void enduranceZoneDamagesUnpreparedCharacterInsteadOfGrantingProgress() {
        RpgProfile profile = new RpgProfile("player:test-risk", 8, 40);
        AttributeTrainingZones.Zone zone = zone(AttributeTrainingZones.Attribute.ENDURANCE);
        RpgCharacter character = profile.getCharacter();
        int health = character.getCurrentHealth();
        PlayerProgressionSystem system = new PlayerProgressionSystem();
        advanceTenSeconds(system, profile, zone, false);
        assertEquals(0, character.getEndurance());
        assertTrue(character.getCurrentHealth() < health);
    }

    @Test public void enduranceSiteRequiresRestAfterLeaving() {
        RpgProfile profile = new RpgProfile("player:test-rest", 8, 40);
        AttributeTrainingZones.Zone zone = zone(AttributeTrainingZones.Attribute.ENDURANCE);
        RpgCharacter character = profile.getCharacter();
        character.restoreProgress(1, 0, 0, 0, 0, 0, 0, 0, 0,
            zone.requiredAttribute, 0, 100, 40);
        PlayerProgressionSystem system = new PlayerProgressionSystem();
        advanceTenSeconds(system, profile, zone, false);
        int trainedEndurance = character.getEndurance();
        system.advance(profile, null, false, 11_000L);
        for (long time = 12_000L; time <= 22_000L; time += 1_000L) {
            system.advance(profile, zone, false, time);
        }
        assertEquals(trainedEndurance, character.getEndurance());
    }

    @Test public void trainingVisitXpIsCapped() {
        RpgProfile profile = new RpgProfile("player:test-xp-cap", 8, 40);
        AttributeTrainingZones.Zone zone = null;
        for (AttributeTrainingZones.Zone candidate : AttributeTrainingZones.all()) {
            if ("endurance_lava".equals(candidate.id)) zone = candidate;
        }
        assertNotNull(zone);
        RpgCharacter character = profile.getCharacter();
        character.restoreProgress(1, 0, 0, 0, 0, 0, 0, 0, 0,
            zone.requiredAttribute, 0, 100, 40);
        PlayerProgressionSystem system = new PlayerProgressionSystem();
        system.advance(profile, zone, false, 0L);
        for (long time = 1_000L; time <= 80_000L; time += 1_000L) {
            system.advance(profile, zone, false, time);
        }
        int levelAtCap = character.getLevel();
        int xpAtCap = character.getExperience();
        for (long time = 81_000L; time <= 90_000L; time += 1_000L) {
            system.advance(profile, zone, false, time);
        }
        assertEquals(levelAtCap, character.getLevel());
        assertEquals(xpAtCap, character.getExperience());
    }

    @Test public void respawnRestoresHealthAndManaWithoutResettingAttributes() {
        RpgCharacter character = new RpgCharacter();
        character.trainStrength();
        character.damage(500);
        character.spendMana(20);
        assertFalse(character.isAlive());
        character.respawn();
        assertTrue(character.isAlive());
        assertEquals(character.maxHealth(), character.getCurrentHealth());
        assertEquals(character.maxMana(), character.getCurrentMana());
        assertEquals(1, character.getStrength());
    }

    @Test public void sustainedMeditationAlsoDevelopsIntelligence() {
        RpgProfile profile = new RpgProfile("player:test-intelligence", 8, 40);
        PlayerProgressionSystem system = new PlayerProgressionSystem();
        system.advance(profile, null, true, 0L);
        for (long time = 1_000L; time <= 180_000L; time += 1_000L) {
            system.advance(profile, null, true, time);
        }
        assertEquals(3, profile.getCharacter().getWisdom());
        assertEquals(1, profile.getCharacter().getIntelligence());
    }

    @Test public void meditationRestoresManaAndDevelopsWisdom() {
        RpgProfile profile = new RpgProfile("player:test-meditation", 8, 40);
        RpgCharacter character = profile.getCharacter();
        character.spendMana(20);
        PlayerProgressionSystem system = new PlayerProgressionSystem();
        system.advance(profile, null, true, 0L);
        for (long time = 1_000L; time <= 60_000L; time += 1_000L) {
            system.advance(profile, null, true, time);
        }
        assertEquals(1, character.getWisdom());
        assertEquals(character.maxMana(), character.getCurrentMana());
    }
}
