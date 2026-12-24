package ru.epoch.magicworld;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import ru.epoch.magicworld.rpg.CombatSystem;
import ru.epoch.magicworld.rpg.CraftingSystem;
import ru.epoch.magicworld.rpg.Item;
import ru.epoch.magicworld.rpg.ItemCatalog;
import ru.epoch.magicworld.rpg.ItemUseService;
import ru.epoch.magicworld.rpg.LootTable;
import ru.epoch.magicworld.rpg.MagicSystem;
import ru.epoch.magicworld.rpg.RpgCharacter;
import ru.epoch.magicworld.rpg.RpgProfile;
import ru.epoch.magicworld.rpg.StatusEffectSystem;
import ru.epoch.magicworld.rpg.WorldSaveData;
import ru.epoch.magicworld.rpg.WorldSaveRepository;

/** Small playable encounter used to exercise the RPG systems from the first-person preview. */
final class RpgPlaySession {
    private final WorldSaveRepository saves;
    private final CombatSystem combat = new CombatSystem(new Random(20261225L));
    private final ItemUseService itemUse = new ItemUseService();
    private final LootTable trainingLoot = new LootTable(Arrays.asList(
            new LootTable.DropRule("berries", 2, 4, 100),
            new LootTable.DropRule("crystal_shard", 1, 2, 65)));
    private final Random lootRandom = new Random(4122026L);

    private RpgProfile profile;
    private RpgCharacter target;
    private CombatSystem.Fighter targetFighter;
    private String lastMessage = "Персонаж готов. Рядом находится тренировочная цель.";

    RpgPlaySession(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(
                "1000_lives_rpg_preview", Context.MODE_PRIVATE);
        saves = new WorldSaveRepository(new WorldSaveRepository.Storage() {
            @Override public String read(String key) {
                return preferences.getString(key, null);
            }
            @Override public void writeAtomically(String key, String value) {
                if (!preferences.edit().putString(key, value).commit())
                    throw new IllegalStateException("Не удалось записать сохранение RPG");
            }
            @Override public void delete(String key) {
                if (!preferences.edit().remove(key).commit())
                    throw new IllegalStateException("Не удалось удалить сохранение RPG");
            }
        });

        WorldSaveRepository.LoadResult loaded = saves.load();
        if (loaded.isSuccess()) {
            try {
                profile = RpgProfile.restore("player-preview", loaded.data, 24, 80.0);
                lastMessage = loaded.warning == null
                        ? "Сохранение персонажа загружено."
                        : loaded.warning;
            } catch (RuntimeException invalidProfile) {
                createNewProfile();
                lastMessage = "Старый профиль несовместим. Создан новый тестовый персонаж.";
            }
        } else {
            createNewProfile();
        }
        resetTrainingTarget();
    }

    private void createNewProfile() {
        profile = new RpgProfile("player-preview", 24, 80.0);
        RpgCharacter character = profile.getCharacter();
        character.restoreProgress(1, 0, 0, 3, 2, 2, 2, 3, 0,
                3, 1, 142, 72);
        profile.getInventory().add(ItemCatalog.get("berries"), 10);
        profile.getInventory().add(ItemCatalog.get("crystal_shard"), 8);
        profile.getInventory().add(ItemCatalog.get("wood"), 10);
        profile.getInventory().add(ItemCatalog.get("iron_ore"), 20);
        profile.getInventory().add(ItemCatalog.get("healing_potion"), 2);
        profile.getInventory().add(ItemCatalog.get("mana_potion"), 2);
        profile.getInventory().add(ItemCatalog.get("iron_sword"), 1);
        profile.getInventory().add(ItemCatalog.get("leather_armor"), 1);
        profile.getEquipment().equip("iron_sword", profile.getInventory());
        profile.getEquipment().equip("leather_armor", profile.getInventory());
        profile.getMagic().restoreRank(MagicSystem.Skill.WIND_SPIRIT, 1);
        profile.getMagic().restoreRank(MagicSystem.Skill.EARTHEN_RIFT, 1);
        profile.getMagic().restoreRank(MagicSystem.Skill.CHAIN_LIGHTNING, 1);
    }

    private void resetTrainingTarget() {
        target = new RpgCharacter();
        target.restoreProgress(1, 0, 0, 1, 0, 0, 0, 1, 0,
                2, 0, 126, 0);
        targetFighter = new CombatSystem.Fighter("training-creature", target, 0, 0);
    }

    private long now() {
        return SystemClock.elapsedRealtime();
    }

    String attack() {
        if (!profile.getCharacter().isAlive()) return "Персонаж повержен. Восстановите здоровье.";
        if (!target.isAlive()) resetTrainingTarget();
        long time = now();
        profile.advanceEffects(time);
        CombatSystem.Result result = combat.attack(profile.asFighter(), targetFighter,
                profile.getStatusEffects(), time);
        if (result.dodged) {
            lastMessage = "Цель уклонилась от удара.";
        } else {
            lastMessage = (result.critical ? "Критический удар! " : "Удар! ")
                    + result.damage + " урона.";
        }
        if (result.defeated) finishEncounter(result);
        return lastMessage;
    }

    String cast(MagicSystem.Skill skill) {
        if (!profile.getCharacter().isAlive()) return "Персонаж повержен. Восстановите здоровье.";
        if (!target.isAlive()) resetTrainingTarget();
        long time = now();
        profile.advanceEffects(time);
        CombatSystem.SpellCombatResult result = combat.castSpell(profile.getMagic(), skill,
                profile.asFighter(), Collections.singletonList(targetFighter), time,
                profile.getStatusEffects());
        if (!result.success) {
            lastMessage = result.reason;
            return lastMessage;
        }
        lastMessage = MagicSystem.getSpell(skill).name + ": " + result.totalDamage + " урона.";
        for (CombatSystem.Result hit : result.targetResults) {
            if (hit.defeated) {
                finishEncounter(hit);
                break;
            }
        }
        return lastMessage;
    }

    private void finishEncounter(CombatSystem.Result result) {
        combat.awardExperienceForDefeat(profile.asFighter(), result, 80);
        LootTable.GrantResult drops = LootTable.grant(
                trainingLoot.roll(lootRandom), profile.getInventory());
        lastMessage += " Цель побеждена: +80 опыта, добыча принята: "
                + drops.acceptedQuantity + ".";
        if (!drops.remainder.isEmpty()) lastMessage += " Часть добычи не поместилась.";
        resetTrainingTarget();
    }

    String useHealingPotion() {
        ItemUseService.UseResult result = itemUse.use(
                "healing_potion", profile.getInventory(), profile.getCharacter());
        lastMessage = result.used
                ? "Зелье использовано: +" + result.healthRestored + " HP."
                : result.reason;
        return lastMessage;
    }

    String useManaPotion() {
        ItemUseService.UseResult result = itemUse.use(
                "mana_potion", profile.getInventory(), profile.getCharacter());
        lastMessage = result.used
                ? "Зелье маны использовано: +" + result.manaRestored + " MP."
                : result.reason;
        return lastMessage;
    }

    String craftHealingPotion() {
        CraftingSystem.CraftResult result = CraftingSystem.craft(
                "healing_potion", profile.getInventory(), profile.getCharacter());
        lastMessage = result.success ? "Создано: " + result.output.getName() + "."
                : result.reason;
        return lastMessage;
    }

    String applyFocus() {
        boolean applied = profile.getStatusEffects().apply(profile.getCharacter(),
                StatusEffectSystem.Type.FOCUS, 3, 15000L, 0L, now());
        lastMessage = applied ? "Фокус активирован на 15 секунд." : "Не удалось применить эффект.";
        return lastMessage;
    }

    String damagePlayerForTest() {
        RpgCharacter character = profile.getCharacter();
        if (!character.isAlive() || character.getCurrentHealth() <= 1) {
            lastMessage = "Здоровье слишком низкое для тестового урона.";
        } else {
            int damage = Math.min(25, character.getCurrentHealth() - 1);
            character.damage(damage);
            lastMessage = "Тренировочный урон: -" + damage + " HP.";
        }
        return lastMessage;
    }

    String spendStrengthPoint() {
        boolean spent = profile.getCharacter().spendAttributePoint("strength");
        lastMessage = spent ? "Сила увеличена на 1." : "Нет свободных очков характеристик.";
        return lastMessage;
    }

    String upgradeSkill(MagicSystem.Skill skill) {
        boolean upgraded = profile.getMagic().upgrade(skill, profile.getCharacter());
        lastMessage = upgraded ? "Ранг навыка повышен до "
                + profile.getMagic().getRank(skill) + "." : "Нет очков навыков или достигнут максимум.";
        return lastMessage;
    }

    String inventorySummary() {
        StringBuilder text = new StringBuilder("ИНВЕНТАРЬ");
        for (ru.epoch.magicworld.rpg.Inventory.Stack stack : profile.getInventory().getStacks()) {
            text.append("\n").append(stack.getItem().getName())
                    .append(" ×").append(stack.getQuantity());
        }
        text.append("\nОружие: ").append(profile.getEquipment().getWeapon() == null
                ? "нет" : profile.getEquipment().getWeapon().getName());
        text.append("\nБроня: ").append(profile.getEquipment().getArmor() == null
                ? "нет" : profile.getEquipment().getArmor().getName());
        text.append("\nВес: ").append(String.format(java.util.Locale.US, "%.1f / %.1f",
                profile.getInventory().getCurrentWeight(), profile.getInventory().getWeightLimit()));
        return text.toString();
    }

    String hudText() {
        RpgCharacter c = profile.getCharacter();
        return "УРОВЕНЬ " + c.getLevel() + "   HP " + c.getCurrentHealth() + "/" + c.maxHealth()
                + "\nМАНА " + c.getCurrentMana() + "/" + c.maxMana()
                + "   ОПЫТ " + c.getExperience() + "/" + c.getExperienceToNextLevel()
                + "\nАТК " + (c.physicalDamage() + profile.getEquipment().getAttackBonus())
                + "   ЗАЩ " + (c.armor() + profile.getEquipment().getDefenseBonus())
                + "   ЦЕЛЬ " + target.getCurrentHealth() + "/" + target.maxHealth()
                + (profile.getStatusEffects().has(c, StatusEffectSystem.Type.FOCUS, now())
                    ? "\nФОКУС АКТИВЕН" : "");
    }

    String lastMessage() {
        profile.advanceEffects(now());
        return lastMessage;
    }

    void save() {
        try {
            WorldSaveData data = profile.toSaveData(System.currentTimeMillis(),
                    1, 0f, 0f, 0f, 650f);
            saves.save(data);
        } catch (Exception error) {
            lastMessage = "Ошибка сохранения: " + error.getMessage();
        }
    }
}
