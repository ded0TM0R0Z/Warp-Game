package ru.epoch.magicworld.rpg;

import ru.epoch.magicworld.ResidentProfile;

/**
 * Independent RPG state owned by one simulated resident.
 * It deliberately excludes world-save integration until the world-save system is enabled.
 */
public final class ResidentRpgProfile {
    private final String ownerId;
    private final RpgCharacter character;
    private final Inventory inventory;
    private final Equipment equipment;
    private final MagicSystem magic;
    private final StatusEffectSystem statusEffects;
    private float experienceRemainder;
    private static final Item WATER = new Item("clean_water", "Чистая вода", Item.Type.FOOD,
        0.25, 20, 1, 0, 0, 0, 0);

    public ResidentRpgProfile(String ownerId, float sociability, float diligence,
                              float curiosity, float courage, ResidentProfile.Profession profession) {
        if (ownerId == null || ownerId.trim().isEmpty())
            throw new IllegalArgumentException("A resident owner ID is required");
        this.ownerId = ownerId;
        character = new RpgCharacter();
        inventory = new Inventory(24, 120.0);
        equipment = new Equipment();
        magic = new MagicSystem();
        statusEffects = new StatusEffectSystem();

        int social = attribute(sociability);
        int work = attribute(diligence);
        int insight = attribute(curiosity);
        int courageValue = attribute(courage);
        int strength = Math.max(1, work / 2 + courageValue / 3);
        int endurance = Math.max(1, courageValue / 2 + work / 3);
        int intelligence = Math.max(1, insight / 2 + social / 4);
        int wisdom = Math.max(1, insight / 2 + social / 3);
        int dexterity = Math.max(1, work / 3 + insight / 3);
        int charisma = Math.max(1, social / 2 + courageValue / 4);
        if (profession == ResidentProfile.Profession.GUARD) endurance += 2;
        else if (profession == ResidentProfile.Profession.HUNTER) dexterity += 2;
        else if (profession == ResidentProfile.Profession.CRAFTSMAN
                || profession == ResidentProfile.Profession.BUILDER
                || profession == ResidentProfile.Profession.WOODCUTTER
                || profession == ResidentProfile.Profession.STONECUTTER
                || profession == ResidentProfile.Profession.MINER) strength += 2;
        else if (profession == ResidentProfile.Profession.SCHOLAR) {
            intelligence += 2; wisdom += 2;
        } else if (profession == ResidentProfile.Profession.FARMER
                || profession == ResidentProfile.Profession.GATHERER) dexterity += 1;
        character.restoreProgress(1, 0, 0, strength, intelligence, 0, wisdom,
            dexterity, 0, endurance, charisma,
            100 + endurance * 12 + strength * 2,
            40 + intelligence * 2 + wisdom * 4);
    }

    private static int attribute(float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) return 0;
        return Math.max(0, Math.min(20, Math.round(value * 20f)));
    }

    public String getOwnerId() { return ownerId; }
    public RpgCharacter getCharacter() { return character; }
    public Inventory getInventory() { return inventory; }
    public Equipment getEquipment() { return equipment; }
    public MagicSystem getMagic() { return magic; }
    public StatusEffectSystem getStatusEffects() { return statusEffects; }

    /** Converts fractional work credit into stable whole XP without rounding every frame. */
    public int awardExperience(float amount) {
        if (Float.isNaN(amount) || Float.isInfinite(amount) || amount <= 0f) return 0;
        experienceRemainder += amount;
        int whole = (int)Math.floor(experienceRemainder);
        if (whole <= 0) return 0;
        experienceRemainder -= whole;
        return character.addExperience(whole);
    }

    /** Mirrors the simulation's fractional resource stores into stack-based RPG inventory. */
    public void syncStock(float food, float water, float wood, float ore) {
        syncStock(food, water, wood, 0f, ore);
    }

    public void syncStock(float food, float water, float wood, float stone, float ore) {
        syncCount("berries", Math.max(0, (int)Math.floor(safe(food))));
        syncCount(WATER.getId(), Math.max(0, (int)Math.floor(safe(water))));
        syncCount("wood", Math.max(0, (int)Math.floor(safe(wood))));
        syncCount("stone", Math.max(0, (int)Math.floor(safe(stone))));
        syncCount("copper_ore", Math.max(0, (int)Math.floor(safe(ore))));
    }

    private void syncCount(String itemId, int target) {
        int current = inventory.count(itemId);
        if (current > target) inventory.remove(itemId, current - target);
        else if (target > current) {
            Item item = WATER.getId().equals(itemId) ? WATER : ItemCatalog.get(itemId);
            if (item != null) inventory.add(item, target - current);
        }
    }

    private static float safe(float value) {
        return Float.isNaN(value) || Float.isInfinite(value) ? 0f : Math.max(0f, value);
    }
}
