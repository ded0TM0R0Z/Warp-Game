package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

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
    private final LinearLayout attributeActions;
    private final TextView[] tabs = new TextView[4];
    private final RpgProfile profile;
    private int selectedTab;
    private CloseListener closeListener;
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

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        LayoutParams scrollParams = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        scrollParams.topMargin = dp(8);
        addView(scroll, scrollParams);
        content = text(context, "", 12, 0xffe4eadf, false);
        content.setGravity(Gravity.TOP | Gravity.LEFT);
        content.setPadding(dp(4), dp(5), dp(4), dp(8));
        content.setLineSpacing(dp(3), 1f);
        scroll.addView(content, new android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));

        attributeActions = new LinearLayout(context);
        attributeActions.setOrientation(HORIZONTAL);
        attributeActions.setGravity(Gravity.CENTER);
        LayoutParams actionsParams = new LayoutParams(LayoutParams.MATCH_PARENT, dp(36));
        actionsParams.topMargin = dp(6);
        addView(attributeActions, actionsParams);
        addAttributeAction(context, "СИЛА +", "strength");
        addAttributeAction(context, "ВЫНОСЛИВОСТЬ +", "endurance");
        addAttributeAction(context, "МУДРОСТЬ +", "wisdom");
        attributeActions.setVisibility(GONE);
        refresh();
    }

    private void addAttributeAction(Context context, String label, String attribute) {
        TextView action = text(context, label, 9, 0xffe6eee2, true);
        action.setGravity(Gravity.CENTER);
        action.setBackground(background(0xff304535, 0xff78916d));
        LayoutParams params = new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f);
        params.leftMargin = dp(3);
        params.rightMargin = dp(3);
        attributeActions.addView(action, params);
        action.setOnClickListener(v -> {
            if (profile.getCharacter().spendAttributePoint(attribute)) refresh();
        });
    }

    public void setCloseListener(CloseListener listener) { closeListener = listener; }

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
        RpgCharacter c = profile.getCharacter();
        attributeActions.setVisibility(selectedTab == 1 && c.getUnspentAttributePoints() > 0
            ? VISIBLE : GONE);
        subtitle.setText("Игрок · уровень " + c.getLevel() + " · " + c.getExperience()
            + " / " + c.getExperienceToNextLevel() + " XP");
        switch (selectedTab) {
            case 1: content.setText(attributes(c)); break;
            case 2: content.setText(inventory(profile.getInventory(), profile.getEquipment())); break;
            case 3: content.setText(skills(profile.getMagic())); break;
            default: content.setText(overview(c, profile.getEquipment())); break;
        }
        content.setText(content.getText() + "\n\nТРЕНИРОВКА\n" + trainingStatus);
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
