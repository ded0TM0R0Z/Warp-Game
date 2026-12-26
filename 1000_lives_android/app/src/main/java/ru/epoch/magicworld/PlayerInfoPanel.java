package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import android.widget.Toast;
import java.util.Locale;
import java.util.Map;
import ru.epoch.magicworld.rpg.CraftingSystem;
import ru.epoch.magicworld.rpg.ItemCatalog;
import ru.epoch.magicworld.rpg.ItemUseService;

import ru.epoch.magicworld.rpg.Equipment;
import ru.epoch.magicworld.rpg.Inventory;
import ru.epoch.magicworld.rpg.Item;
import ru.epoch.magicworld.rpg.MagicSystem;
import ru.epoch.magicworld.rpg.RpgCharacter;
import ru.epoch.magicworld.rpg.RpgProfile;

/** Player-facing RPG sheet backed by the player's own RpgProfile runtime. */
public final class PlayerInfoPanel extends LinearLayout {
    public interface CloseListener { void onClose(); }

    private final TextView title;
    private final TextView subtitle;
    private final TextView content;
    private final LinearLayout actionControls;
    private final TextView[] tabs = new TextView[4];
    private final PlayerModelPreview modelPreview;
    private final RpgProfile profile;
    private int selectedTab;
    private CloseListener closeListener;
    private Runnable equipmentChangedListener;
    private Runnable profileChangedListener;
    private String trainingStatus = "Тренировка: войдите в одну из специальных зон.";

    public PlayerInfoPanel(Context context, RpgProfile playerProfile) {
        super(context);
        if (playerProfile == null) throw new IllegalArgumentException("Player profile is required");
        profile = playerProfile;
        setOrientation(VERTICAL);
        int p = dp(12);
        setPadding(p, p, p, p);
        setBackground(background(0xf018211b, 0xff9aab7c));
        setElevation(dp(12));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, dp(36)));
        LinearLayout heading = new LinearLayout(context);
        heading.setOrientation(VERTICAL);
        title = text(context, "ПЕРСОНАЖ", 15, 0xfff0f3e9, true);
        subtitle = text(context, "Игрок · уровень 1", 10, 0xffaebca8, false);
        heading.addView(title);
        heading.addView(subtitle);
        header.addView(heading, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        TextView close = text(context, "×", 24, 0xffe6ecdf, true);
        close.setGravity(Gravity.CENTER);
        close.setBackground(background(0xff29372d, 0xff536c55));
        header.addView(close, new LayoutParams(dp(34), dp(32)));
        close.setOnClickListener(v -> { if (closeListener != null) closeListener.onClose(); });

        LinearLayout tabRow = new LinearLayout(context);
        tabRow.setGravity(Gravity.CENTER);
        LayoutParams tabParams = new LayoutParams(LayoutParams.MATCH_PARENT, dp(34));
        tabParams.topMargin = dp(8);
        addView(tabRow, tabParams);
        String[] labels = {"ОБЗОР", "СТАТЫ", "СУМКА", "НАВЫКИ"};
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView tab = text(context, labels[i], 9, 0xffdce6d7, true);
            tab.setGravity(Gravity.CENTER);
            LayoutParams lp = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
            if (i > 0) lp.leftMargin = dp(4);
            tabRow.addView(tab, lp);
            tabs[i] = tab;
            tab.setOnClickListener(v -> { selectedTab = index; refresh(); });
        }

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(HORIZONTAL);
        LayoutParams bodyParams = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        bodyParams.topMargin = dp(8);
        addView(body, bodyParams);
        modelPreview = new PlayerModelPreview(context, profile);
        LayoutParams modelParams = new LayoutParams(0, LayoutParams.MATCH_PARENT, 0.42f);
        modelParams.rightMargin = dp(7);
        body.addView(modelPreview, modelParams);
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        body.addView(scroll, new LayoutParams(0, LayoutParams.MATCH_PARENT, 0.58f));
        LinearLayout contentColumn = new LinearLayout(context);
        contentColumn.setOrientation(VERTICAL);
        scroll.addView(contentColumn, new android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        content = text(context, "", 12, 0xffe4eadf, false);
        content.setGravity(Gravity.TOP | Gravity.LEFT);
        content.setPadding(dp(4), dp(5), dp(4), dp(8));
        content.setLineSpacing(dp(3), 1f);
        contentColumn.addView(content, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        actionControls = new LinearLayout(context);
        actionControls.setOrientation(VERTICAL);
        actionControls.setPadding(dp(3), dp(4), dp(3), dp(8));
        actionControls.setVisibility(GONE);
        contentColumn.addView(actionControls, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        refresh();
    }

    public void setCloseListener(CloseListener listener) { closeListener = listener; }
    public void setEquipmentChangedListener(Runnable listener) { equipmentChangedListener = listener; }
    public void setProfileChangedListener(Runnable listener) { profileChangedListener = listener; }
    public void refreshContent() { refresh(); }
    public void setTrainingStatus(String status) {
        if (status == null || status.equals(trainingStatus)) return;
        trainingStatus = status;
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i == selectedTab;
            tabs[i].setBackground(background(active ? 0xff405b43 : 0xff26342b,
                active ? 0xff9bb78a : 0xff455849));
            tabs[i].setTextColor(active ? 0xffffffff : 0xffc7d2c2);
        }
        modelPreview.invalidate();
        RpgCharacter c = profile.getCharacter();
        subtitle.setText("Игрок · уровень " + c.getLevel() + " · " + c.getExperience()
            + " / " + c.getExperienceToNextLevel() + " XP");
        actionControls.removeAllViews();
        actionControls.setVisibility(GONE);
        switch (selectedTab) {
            case 1:
                content.setText(attributes(c));
                updateAttributeControls(c);
                break;
            case 2:
                content.setText(inventory(profile.getInventory(), profile.getEquipment()));
                updateInventoryControls();
                break;
            case 3:
                content.setText(skills(profile.getMagic()));
                updateSkillControls();
                break;
            default: content.setText(overview(c, profile.getEquipment())); break;
        }
        content.setText(content.getText() + "\n\nТРЕНИРОВКА\n" + trainingStatus);
    }

    private void updateAttributeControls(RpgCharacter character) {
        actionControls.setVisibility(VISIBLE);
        actionControls.addView(text(getContext(), "РАСПРЕДЕЛЕНИЕ ОЧКОВ", 10,
            0xffaebca8, true), new LayoutParams(LayoutParams.MATCH_PARENT, dp(28)));
        String[][] attributes = {
            {"strength", "Сила"}, {"intelligence", "Интеллект"},
            {"magic", "Магия"}, {"wisdom", "Мудрость"},
            {"dexterity", "Ловкость"}, {"endurance", "Выносливость"},
            {"charisma", "Харизма"}
        };
        for (String[] attribute : attributes) {
            LinearLayout row = new LinearLayout(getContext());
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = text(getContext(), attribute[1], 11, 0xffe4eadf, false);
            row.addView(label, new LayoutParams(0, dp(34), 1f));
            TextView add = text(getContext(), "+1", 11, 0xffffffff, true);
            add.setGravity(Gravity.CENTER);
            add.setBackground(background(0xff405b43, 0xff9bb78a));
            boolean enabled = character.getUnspentAttributePoints() > 0;
            add.setEnabled(enabled);
            add.setAlpha(enabled ? 1f : 0.35f);
            row.addView(add, new LayoutParams(dp(42), dp(30)));
            add.setOnClickListener(v -> {
                if (character.spendAttributePoint(attribute[0])) refresh();
            });
            actionControls.addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, dp(36)));
        }
        actionControls.addView(text(getContext(),
            "Осталось очков: " + character.getUnspentAttributePoints(), 10, 0xffaebca8, false),
            new LayoutParams(LayoutParams.MATCH_PARENT, dp(24)));
    }

    private void updateSkillControls() {
        actionControls.setVisibility(VISIBLE);
        RpgCharacter character = profile.getCharacter();
        MagicSystem magic = profile.getMagic();
        actionControls.addView(text(getContext(),
            "Очки навыков: " + character.getUnspentSkillPoints(), 10, 0xffaebca8, true),
            new LayoutParams(LayoutParams.MATCH_PARENT, dp(28)));
        for (MagicSystem.Skill skill : MagicSystem.Skill.values()) {
            int rank = magic.getRank(skill);
            if (rank >= 5) continue;
            final MagicSystem.Skill selected = skill;
            String label = rank == 0 ? "ИЗУЧИТЬ: " : "УЛУЧШИТЬ: ";
            TextView button = actionButton(label + MagicSystem.getSpell(skill).name
                + (rank == 0 ? "" : " · " + rank + " → " + (rank + 1)), () -> {
                    boolean changed = rank == 0
                        ? magic.learn(selected, character) : magic.upgrade(selected, character);
                    if (changed) {
                        refresh();
                        if (profileChangedListener != null) profileChangedListener.run();
                    }
                });
            boolean enabled = character.getUnspentSkillPoints() > 0;
            button.setEnabled(enabled);
            button.setAlpha(enabled ? 1f : 0.35f);
            actionControls.addView(button, new LayoutParams(LayoutParams.MATCH_PARENT, dp(38)));
        }
    }

    private void updateInventoryControls() {
        Inventory inventory = profile.getInventory();
        Equipment equipment = profile.getEquipment();
        java.util.Set<String> shown = new java.util.HashSet<>();
        for (Inventory.Stack stack : inventory.getStacks()) {
            Item item = stack.getItem();
            if (!shown.add(item.getId())) continue;
            if (item.getType() == Item.Type.FOOD || item.getType() == Item.Type.POTION) {
                String verb = item.getType() == Item.Type.FOOD ? "СЪЕСТЬ" : "ВЫПИТЬ";
                actionControls.addView(actionButton(verb + " · " + item.getName(), () -> {
                    ItemUseService.UseResult result = new ItemUseService().use(
                        item.getId(), inventory, profile.getCharacter());
                    String effect = result.healthRestored > 0
                        ? "Здоровье +" + result.healthRestored : "Мана +" + result.manaRestored;
                    inventoryFeedback(result.used, result.used ? effect : result.reason);
                }), new LayoutParams(LayoutParams.MATCH_PARENT, dp(44)));
                continue;
            }
            if (item.getType() != Item.Type.WEAPON && item.getType() != Item.Type.ARMOR) continue;
            TextView equip = actionButton("НАДЕТЬ: " + item.getName(), () -> {
                if (equipment.equip(item.getId(), inventory)) {
                    refresh();
                    if (equipmentChangedListener != null) equipmentChangedListener.run();
                }
            });
            actionControls.addView(equip, new LayoutParams(LayoutParams.MATCH_PARENT, dp(38)));
        }
        if (equipment.getWeapon() != null) {
            TextView unequip = actionButton("СНЯТЬ ОРУЖИЕ", () -> {
                if (equipment.unequip(Item.Type.WEAPON, inventory)) {
                    refresh();
                    if (equipmentChangedListener != null) equipmentChangedListener.run();
                }
            });
            actionControls.addView(unequip, new LayoutParams(LayoutParams.MATCH_PARENT, dp(38)));
        }
        if (equipment.getArmor() != null) {
            TextView unequip = actionButton("СНЯТЬ БРОНЮ", () -> {
                if (equipment.unequip(Item.Type.ARMOR, inventory)) {
                    refresh();
                    if (equipmentChangedListener != null) equipmentChangedListener.run();
                }
            });
            actionControls.addView(unequip, new LayoutParams(LayoutParams.MATCH_PARENT, dp(38)));
        }
        actionControls.setVisibility(VISIBLE);
        for (CraftingSystem.Recipe recipe : CraftingSystem.getRecipes().values()) {
            boolean trade = recipe.id.startsWith("trade_");
            boolean ready = profile.getCharacter().getLevel() >= recipe.requiredLevel;
            StringBuilder label = new StringBuilder(trade ? "ОБМЕН → " : "СОЗДАТЬ · ");
            label.append(recipe.name);
            if (recipe.requiredLevel > 1) label.append(" · ур. ").append(recipe.requiredLevel);
            for (Map.Entry<String,Integer> cost : recipe.ingredients.entrySet()) {
                int owned = inventory.count(cost.getKey());
                ready &= owned >= cost.getValue();
                label.append("\n").append(ItemCatalog.get(cost.getKey()).getName())
                    .append("  ").append(owned).append("/").append(cost.getValue());
            }
            TextView button = actionButton(label.toString(), () -> {
                CraftingSystem.CraftResult result = CraftingSystem.craft(
                    recipe.id, inventory, profile.getCharacter());
                inventoryFeedback(result.success, result.success
                    ? (trade ? "Получено: " : "Создано: ") + recipe.name : result.reason);
            });
            button.setEnabled(ready);
            if (!ready) button.setBackground(background(0xff34383d, 0xff61666b));
            button.setMinHeight(dp(64));
            button.setPadding(dp(4), dp(6), dp(4), dp(6));
            actionControls.addView(button, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    private void inventoryFeedback(boolean changed, String message) {
        Toast.makeText(getContext(), message, Toast.LENGTH_SHORT).show();
        if (changed) {
            refresh();
            if (profileChangedListener != null) profileChangedListener.run();
        }
    }

    private TextView actionButton(String label, Runnable action) {
        TextView button = text(getContext(), label, 10, 0xffffffff, true);
        button.setGravity(Gravity.CENTER);
        button.setBackground(background(0xff405b43, 0xff9bb78a));
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private String overview(RpgCharacter c, Equipment equipment) {
        Item weapon = equipment.getWeapon();
        Item armor = equipment.getArmor();
        return "УРОВЕНЬ " + c.getLevel() + "\nОПЫТ " + c.getExperience()
            + " / " + c.getExperienceToNextLevel() + "\n\n"
            + "ЗДОРОВЬЕ  " + c.getCurrentHealth() + " / " + c.maxHealth() + "\n"
            + "МАНА      " + c.getCurrentMana() + " / " + c.maxMana() + "\n"
            + "АТАКА     " + (c.physicalDamage() + equipment.getAttackBonus()) + "\n"
            + "ЗАЩИТА    " + (c.armor() + equipment.getDefenseBonus()) + "\n"
            + "КРИТИЧЕСКИЙ ШАНС  " + c.criticalChancePercent() + "%\n"
            + "УКЛОНЕНИЕ         " + c.evasionPercent() + "%\n\n"
            + "ЭКИПИРОВКА\nОружие: " + (weapon == null ? "нет" : weapon.getName())
            + "\nБроня: " + (armor == null ? "нет" : armor.getName())
            + "\n\nСвободные очки характеристик: " + c.getUnspentAttributePoints()
            + "\nСвободные очки навыков: " + c.getUnspentSkillPoints();
    }

    private String attributes(RpgCharacter c) {
        return "ХАРАКТЕРИСТИКИ ПЕРСОНАЖА\n\n"
            + row("Сила", c.getStrength()) + row("Интеллект", c.getIntelligence())
            + row("Магия", c.getMagic()) + row("Мудрость", c.getWisdom())
            + row("Ловкость", c.getDexterity()) + row("Выносливость", c.getEndurance())
            + row("Харизма", c.getCharisma())
            + "\nСвободные очки: " + c.getUnspentAttributePoints()
            + "\n\nПроизводные параметры\n"
            + row("Физический урон", c.physicalDamage())
            + row("Сила заклинаний", c.spellPower())
            + row("Броня", c.armor())
            + row("Шанс крит. удара", c.criticalChancePercent() + "%")
            + row("Уклонение", c.evasionPercent() + "%");
    }

    private String inventory(Inventory inventory, Equipment equipment) {
        StringBuilder s = new StringBuilder("ИНВЕНТАРЬ ИГРОКА\n\n");
        s.append("Ячейки: ").append(inventory.getUsedSlots()).append(" / ")
            .append(inventory.getSlotLimit()).append("\n");
        s.append(String.format(Locale.getDefault(), "Вес: %.1f / %.1f кг\n\n",
            inventory.getCurrentWeight(), inventory.getWeightLimit()));
        if (inventory.getStacks().isEmpty()) s.append("Инвентарь пока пуст.\n");
        for (Inventory.Stack stack : inventory.getStacks()) {
            s.append(stack.getItem().getName()).append(" ×").append(stack.getQuantity())
                .append(" · ").append(String.format(Locale.getDefault(), "%.1f кг",
                    stack.getItem().getWeight() * stack.getQuantity())).append("\n");
        }
        Item weapon = equipment.getWeapon();
        Item armor = equipment.getArmor();
        s.append("\nЭКИПИРОВКА\nОружие: ").append(weapon == null ? "нет" : weapon.getName());
        s.append("\nБроня: ").append(armor == null ? "нет" : armor.getName());
        return s.toString();
    }

    private String skills(MagicSystem magic) {
        StringBuilder s = new StringBuilder("МАГИЧЕСКИЕ НАВЫКИ\n\n");
        for (MagicSystem.Skill skill : MagicSystem.Skill.values()) {
            MagicSystem.Spell spell = MagicSystem.getSpell(skill);
            int rank = magic.getRank(skill);
            s.append(spell.name).append(" · ")
                .append(rank == 0 ? "не изучено" : "уровень " + rank)
                .append(" · мана ").append(spell.manaCost).append("\n");
        }
        return s.toString();
    }

    private static String row(String name, Object value) { return name + ": " + value + "\n"; }

    private TextView text(Context context, String value, int size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return view;
    }

    private GradientDrawable background(int color, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(9));
        d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
