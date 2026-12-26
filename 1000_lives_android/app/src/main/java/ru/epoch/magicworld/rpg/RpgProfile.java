package ru.epoch.magicworld.rpg;

import java.util.List;

/**
 * Aggregate root for one resident's RPG runtime. The simulation owns the
 * resident identity and attaches this profile without depending on RPG internals.
 */
public final class RpgProfile {
    private final String ownerId;
    private final RpgCharacter character;
    private final Inventory inventory;
    private final Equipment equipment;
    private final MagicSystem magic;
    private final StatusEffectSystem statusEffects;

    public RpgProfile(String ownerId, int inventorySlots, double inventoryWeightLimit) {
        String stableOwnerId = ownerId == null ? "" : ownerId.trim();
        if (stableOwnerId.isEmpty() || stableOwnerId.length() > 128)
            throw new IllegalArgumentException("A stable profile owner ID is required");
        this.ownerId = stableOwnerId;
        character = new RpgCharacter();
        if (stableOwnerId.startsWith("player:")) {
            character.restoreProgress(1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0,
                character.maxHealth(), character.maxMana());
            character.restore(character.maxHealth(), character.maxMana());
        }
        inventory = new Inventory(inventorySlots, inventoryWeightLimit);
        equipment = new Equipment();
        magic = new MagicSystem();
        statusEffects = new StatusEffectSystem();
    }

    public String getOwnerId() { return ownerId; }
    public RpgCharacter getCharacter() { return character; }
    public Inventory getInventory() { return inventory; }
    public Equipment getEquipment() { return equipment; }
    public MagicSystem getMagic() { return magic; }
    public StatusEffectSystem getStatusEffects() { return statusEffects; }

    public CombatSystem.Fighter asFighter() {
        return CombatSystem.withEquipment(ownerId, character, equipment);
    }

    public List<StatusEffectSystem.TickResult> advanceEffects(long simulationTimeMs) {
        return statusEffects.advance(simulationTimeMs);
    }

    public WorldSaveData toSaveData(long savedAtEpochMs, int worldDay,
                                    float cameraX, float cameraZ,
                                    float cameraYaw, float cameraDistance) {
        return toSaveData(savedAtEpochMs, worldDay, cameraX, cameraZ, cameraYaw,
                cameraDistance, cameraX, cameraZ, cameraYaw, true);
    }

    public WorldSaveData toSaveData(long savedAtEpochMs, int worldDay,
                                    float cameraX, float cameraZ, float cameraYaw, float cameraDistance,
                                    float playerX, float playerZ, float playerYaw,
                                    boolean playerPositionInitialized) {
        return new WorldSaveData(savedAtEpochMs, worldDay, cameraX, cameraZ, cameraYaw,
                cameraDistance, playerX, playerZ, playerYaw, playerPositionInitialized,
                character, inventory, equipment, magic);
    }

    public static RpgProfile restore(String ownerId, WorldSaveData data,
                                     int inventorySlots, double inventoryWeightLimit) {
        return restore(ownerId, data, inventorySlots, inventoryWeightLimit, ItemCatalog::get);
    }

    /** Builds a complete profile off to the side; failure never exposes partial state. */
    public static RpgProfile restore(String ownerId, WorldSaveData data,
                                     int inventorySlots, double inventoryWeightLimit,
                                     WorldSaveData.ItemCatalogResolver resolver) {
        if (data == null || resolver == null)
            throw new IllegalArgumentException("Profile restore data and item resolver are required");
        RpgProfile profile = new RpgProfile(ownerId, inventorySlots, inventoryWeightLimit);
        profile.character.restoreProgress(data.level, data.experience, data.unspentPoints,
                data.strength, data.intelligence, data.magic, data.wisdom, data.dexterity,
                data.skillPoints, data.endurance, data.charisma, data.health, data.mana);
        profile.character.restoreTrainingExperience(data.strengthTrainingExperience,
                data.enduranceTrainingExperience, data.wisdomTrainingExperience);
        if (!WorldSaveRepository.restoreInventory(data, profile.inventory, resolver::resolve))
            throw new IllegalArgumentException("Saved inventory cannot be restored completely");
        if (!data.restoreEquipment(profile.equipment, resolver))
            throw new IllegalArgumentException("Saved equipment references an unavailable item");
        data.restoreMagic(profile.magic);
        return profile;
    }
}
