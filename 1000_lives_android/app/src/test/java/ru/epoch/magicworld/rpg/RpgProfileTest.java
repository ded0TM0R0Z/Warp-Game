package ru.epoch.magicworld.rpg;

import org.junit.Test;
import static org.junit.Assert.*;

public class RpgProfileTest {
    @Test public void profileOwnsIndependentResidentRpgState() {
        RpgProfile first = new RpgProfile("resident-1", 8, 40);
        RpgProfile second = new RpgProfile("resident-2", 8, 40);
        assertEquals("resident-1", first.getOwnerId());
        assertNotSame(first.getCharacter(), second.getCharacter());
        assertNotSame(first.getInventory(), second.getInventory());
        assertEquals("resident-1", first.asFighter().id);
    }

    @Test public void newPlayerStartsReadyForEntryTrainingSites() {
        RpgProfile player = RpgProfile.createNewPlayer("player:test-start", 24, 120);
        RpgCharacter character = player.getCharacter();
        assertEquals(2, character.getStrength());
        assertEquals(2, character.getEndurance());
        assertEquals(1, character.getWisdom());
        assertEquals(1, character.getIntelligence());
        assertEquals(130, character.maxHealth());
        assertEquals(54, character.maxMana());
        assertEquals(11, character.physicalDamage());
        assertEquals(7, character.spellPower());
        assertEquals(1, character.getUnspentSkillPoints());
    }

    @Test public void profileRoundTripRestoresProgressEquipmentAndMagic() {
        RpgProfile profile = new RpgProfile("resident-42", 12, 50);
        RpgCharacter character = profile.getCharacter();
        character.addExperience(RpgCharacter.experienceRequired(1));
        character.addExperience(RpgCharacter.experienceRequired(2));
        character.spendAttributePoint("strength");
        character.damage(17);
        assertTrue(profile.getInventory().add(ItemCatalog.get("iron_sword"), 1) == 1);
        assertTrue(profile.getEquipment().equip("iron_sword", profile.getInventory()));
        assertTrue(profile.getMagic().learn(MagicSystem.Skill.WIND_SPIRIT, character));
        assertTrue(profile.getStatusEffects().apply(character, StatusEffectSystem.Type.FOCUS,
                5, 5000, 0, 1000));

        WorldSaveData saved = profile.toSaveData(1234, 8, 1f, 2f, 3f, 10f);
        RpgProfile restored = RpgProfile.restore("resident-42", saved, 12, 50);

        assertEquals(3, restored.getCharacter().getLevel());
        assertEquals(character.getCurrentHealth(), restored.getCharacter().getCurrentHealth());
        assertEquals(1, restored.getCharacter().getStrength());
        assertEquals("iron_sword", restored.getEquipment().getWeapon().getId());
        assertEquals(8, restored.asFighter().bonusAttack);
        assertEquals(1, restored.getMagic().getRank(MagicSystem.Skill.WIND_SPIRIT));
        assertFalse(restored.getStatusEffects().has(
                restored.getCharacter(), StatusEffectSystem.Type.FOCUS));
    }

    @Test public void failedProfileRestoreDoesNotReturnPartialProfile() {
        Inventory inventory = new Inventory(4, 20);
        Item removed = new Item("removed_after_update", "Removed item",
                Item.Type.RESOURCE, 1, 10, 1, 0, 0, 0, 0);
        inventory.add(removed, 2);
        WorldSaveData data = new WorldSaveData(10, 1, 0, 0, 0, 8,
                new RpgCharacter(), inventory);
        try {
            RpgProfile.restore("resident-3", data, 4, 20, ItemCatalog::get);
            fail("Missing item should reject the complete profile");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("inventory"));
        }
    }

    @Test public void profileRequiresStableOwnerIdentity() {
        try {
            new RpgProfile(" ", 4, 10);
            fail("Blank owner ID must be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("owner ID"));
        }
    }
}
