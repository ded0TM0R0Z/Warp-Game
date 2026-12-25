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

    @Test public void attributeTrainingProgressSurvivesSaveRoundTrip() {
        RpgProfile profile = new RpgProfile("player:test", 24, 120.0);
        profile.getCharacter().addTrainingExperience("strength", 321);
        profile.getCharacter().addTrainingExperience("endurance", 654);
        profile.getCharacter().addTrainingExperience("wisdom", 987);
        WorldSaveData saved = profile.toSaveData(100L, 0, 1f, 2f, 0.5f, 650f);
        WorldSaveData decoded;
        try {
            decoded = WorldSaveData.fromJson(saved.toJson());
        } catch (org.json.JSONException error) {
            throw new AssertionError(error);
        }
        RpgProfile restored = RpgProfile.restore("player:test", decoded, 24, 120.0);
        assertEquals(987, decoded.restoreCharacter().getTrainingExperience("wisdom"));
        assertEquals(321, restored.getCharacter().getTrainingExperience("strength"));
        assertEquals(654, restored.getCharacter().getTrainingExperience("endurance"));
        assertEquals(987, restored.getCharacter().getTrainingExperience("wisdom"));
    }

    @Test public void saveKeepsPlayerPositionSeparateFromMapCamera() {
        RpgProfile profile = new RpgProfile("player:position", 24, 120.0);
        WorldSaveData saved = profile.toSaveData(200L, 0,
                10f, 20f, 0.25f, 650f, -30f, 45f, 1.1f, true);
        WorldSaveData decoded;
        try {
            decoded = WorldSaveData.fromJson(saved.toJson());
        } catch (org.json.JSONException error) {
            throw new AssertionError(error);
        }
        assertEquals(10f, decoded.cameraX, 0.0001f);
        assertEquals(20f, decoded.cameraZ, 0.0001f);
        assertEquals(-30f, decoded.playerX, 0.0001f);
        assertEquals(45f, decoded.playerZ, 0.0001f);
        assertEquals(1.1f, decoded.playerYaw, 0.0001f);
        assertTrue(decoded.playerPositionInitialized);
    }
}
