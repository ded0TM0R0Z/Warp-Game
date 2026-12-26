package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

import ru.epoch.magicworld.rpg.Inventory;
import ru.epoch.magicworld.rpg.Item;
import ru.epoch.magicworld.rpg.MagicSystem;
import ru.epoch.magicworld.rpg.ResidentRpgProfile;
import ru.epoch.magicworld.rpg.RpgCharacter;

/** Compact RPG-style resident sheet backed by that resident's own runtime profile. */
public final class ResidentInfoPanel extends LinearLayout {
    public interface CloseListener { void onClose(); }

    private final TextView title;
    private final TextView subtitle;
    private final TextView content;
    private final TextView[] tabs = new TextView[4];
    private ResidentProfile resident;
    private ResidentDecisionEngine.Goal goal;
    private float relationship;
    private int selectedTab;
    private CloseListener closeListener;

    public ResidentInfoPanel(Context context) {
        super(context);
        setOrientation(VERTICAL);
        int p = dp(12);
        setPadding(p, p, p, p);
        setBackground(background(0xf018211b, 0xff71866e));
        setElevation(dp(12));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        addView(header, new LayoutParams(LayoutParams.MATCH_PARENT, dp(36)));

        LinearLayout heading = new LinearLayout(context);
        heading.setOrientation(VERTICAL);
        title = text(context, "ЖИТЕЛЬ", 15, 0xfff0f3e9, true);
        subtitle = text(context, "", 10, 0xffaebca8, false);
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
        refresh();
    }

    public void setCloseListener(CloseListener listener) { closeListener = listener; }

    public void bind(ResidentProfile value, ResidentDecisionEngine.Goal currentGoal,
                     float relationValue) {
        resident = value;
        goal = currentGoal;
        relationship = relationValue;
        selectedTab = 0;
        refresh();
    }

    private void refresh() {
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i == selectedTab;
            tabs[i].setBackground(background(active ? 0xff405b43 : 0xff26342b,
                active ? 0xff9bb78a : 0xff455849));
            tabs[i].setTextColor(active ? 0xffffffff : 0xffc7d2c2);
        }
        if (resident == null) {
            title.setText("ЖИТЕЛЬ");
            subtitle.setText("Выберите жителя на карте");
            content.setText("");
            return;
        }
        title.setText("Житель #" + resident.id());
        subtitle.setText(sexName(resident.sex()) + " · " + professionName(resident.profession())
            + " · " + String.format(Locale.getDefault(), "%.1f лет", resident.ageYears()));
        switch (selectedTab) {
            case 1: content.setText(attributes()); break;
            case 2: content.setText(inventory()); break;
            case 3: content.setText(skills()); break;
            default: content.setText(overview()); break;
        }
    }

    private String overview() {
        ResidentRpgProfile profile = resident.rpgProfile();
        RpgCharacter c = profile.getCharacter();
        StringBuilder s = new StringBuilder();
        s.append("УРОВЕНЬ ").append(c.getLevel()).append("    ОПЫТ ")
            .append(c.getExperience()).append(" / ").append(c.getExperienceToNextLevel()).append("\n\n");
        s.append("ЗДОРОВЬЕ  ").append(c.getCurrentHealth()).append(" / ").append(c.maxHealth()).append("\n");
        s.append("МАНА      ").append(c.getCurrentMana()).append(" / ").append(c.maxMana()).append("\n");
        s.append("АТАКА     ").append(c.physicalDamage() + profile.getEquipment().getAttackBonus()).append("\n");
        s.append("ЗАЩИТА    ").append(c.armor() + profile.getEquipment().getDefenseBonus()).append("\n\n");
        s.append("СОСТОЯНИЕ\n");
        s.append("Голод: ").append(percent(resident.hunger())).append("\n");
        s.append("Жажда: ").append(percent(resident.thirst())).append("\n");
        s.append("Усталость: ").append(percent(resident.fatigue())).append("\n");
        s.append("Общение: ").append(percent(resident.socialNeed())).append("\n\n");
        s.append("ЗАНЯТИЕ  ").append(resident.activity() == ResidentProfile.Activity.IDLE
            ? goalName(goal) : activityName(resident.activity())).append("\n");
        s.append("ЗДОРОВЬЕ СИМУЛЯЦИИ  ").append(percent(resident.health())).append("\n");
        s.append("ПАРТНЁР  ").append(resident.partnerId() < 0 ? "нет" : "#" + resident.partnerId())
            .append(" · связь ").append(Math.round(relationship * 100f)).append("%\n");
        s.append("СЕМЬЯ  ");
        if (resident.hasParents()) s.append("мать #").append(resident.motherId())
            .append(", отец #").append(resident.fatherId());
        else s.append("родители не указаны");
        s.append("\n\nЭКИПИРОВКА\n");
        Item weapon = profile.getEquipment().getWeapon();
        Item armor = profile.getEquipment().getArmor();
        s.append("Оружие: ").append(weapon == null ? "нет" : weapon.getName()).append("\n");
        s.append("Броня: ").append(armor == null ? "нет" : armor.getName());
        return s.toString();
    }

    private String attributes() {
        RpgCharacter c = resident.rpgProfile().getCharacter();
        return "ХАРАКТЕРИСТИКИ ПЕРСОНАЖА\n\n"
            + row("Сила", c.getStrength()) + row("Интеллект", c.getIntelligence())
            + row("Магия", c.getMagic()) + row("Мудрость", c.getWisdom())
            + row("Ловкость", c.getDexterity()) + row("Выносливость", c.getEndurance())
            + row("Харизма", c.getCharisma()) + "\n"
            + "Свободные очки характеристик: " + c.getUnspentAttributePoints() + "\n"
            + "Свободные очки навыков: " + c.getUnspentSkillPoints() + "\n\n"
            + "ЧЕРТЫ ХАРАКТЕРА\n"
            + row("Общительность", Math.round(resident.sociability() * 100f))
            + row("Трудолюбие", Math.round(resident.diligence() * 100f))
            + row("Любознательность", Math.round(resident.curiosity() * 100f))
            + row("Смелость", Math.round(resident.courage() * 100f));
    }

    private String inventory() {
        ResidentRpgProfile p = resident.rpgProfile();
        Inventory inv = p.getInventory();
        StringBuilder s = new StringBuilder("ИНВЕНТАРЬ ЖИТЕЛЯ\n\n");
        s.append("Ячейки: ").append(inv.getUsedSlots()).append(" / ").append(inv.getSlotLimit()).append("\n");
        s.append(String.format(Locale.getDefault(), "Вес: %.1f / %.1f кг\n\n",
            inv.getCurrentWeight(), inv.getWeightLimit()));
        if (inv.getStacks().isEmpty()) s.append("Инвентарь пока пуст.\n");
        for (Inventory.Stack stack : inv.getStacks()) {
            s.append(stack.getItem().getName()).append("  ×").append(stack.getQuantity())
                .append("  · ").append(String.format(Locale.getDefault(), "%.1f кг",
                    stack.getItem().getWeight() * stack.getQuantity())).append("\n");
        }
        s.append("\nРЕСУРСЫ СИМУЛЯЦИИ\n");
        s.append("Еда: ").append(amount(resident.food())).append("\n");
        s.append("Вода: ").append(amount(resident.water())).append("\n");
        s.append("Древесина: ").append(amount(resident.wood())).append("\n");
        s.append("Камень: ").append(amount(resident.stone())).append("\n");
        s.append("Руда: ").append(amount(resident.ore())).append("\n");
        return s.toString();
    }

    private String skills() {
        ResidentRpgProfile p = resident.rpgProfile();
        RpgCharacter c = p.getCharacter();
        StringBuilder s = new StringBuilder("МАГИЧЕСКИЕ НАВЫКИ\n\n");
        for (MagicSystem.Skill skill : MagicSystem.Skill.values()) {
            MagicSystem.Spell spell = MagicSystem.getSpell(skill);
            int rank = p.getMagic().getRank(skill);
            s.append(spell.name).append("  · ");
            s.append(rank == 0 ? "не изучено" : "уровень " + rank);
            s.append("  · мана ").append(spell.manaCost).append("\n");
        }
        s.append("\nОчки навыков: ").append(c.getUnspentSkillPoints()).append("\n");
        s.append("\nАКТИВНЫЕ ЭФФЕКТЫ\n");
        s.append("Эффекты состояния учитываются боевой системой персонажа.\n");
        return s.toString();
    }

    private static String row(String name, int value) { return name + ": " + value + "\n"; }
    private static String percent(float value) { return Math.round(value) + " / 100"; }
    private static String amount(float value) { return String.format(Locale.getDefault(), "%.1f", value); }
    private static String sexName(ResidentProfile.Sex sex) {
        return sex == ResidentProfile.Sex.MALE ? "Мужчина" : "Женщина";
    }
    private static String professionName(ResidentProfile.Profession p) {
        switch (p) {
            case GATHERER: return "Собиратель";
            case FARMER: return "Фермер";
            case HUNTER: return "Охотник";
            case WOODCUTTER: return "Лесоруб";
            case STONECUTTER: return "Каменотёс";
            case MINER: return "Шахтёр";
            case CRAFTSMAN: return "Ремесленник";
            case BUILDER: return "Строитель";
            case GUARD: return "Страж";
            case SCHOLAR: return "Учёный";
            default: return "Без профессии";
        }
    }
    private static String activityName(ResidentProfile.Activity activity) {
        if (activity == null) return "Не определено";
        switch (activity) {
            case WALKING: return "Идёт";
            case FLEEING: return "Убегает от опасности";
            case EATING: return "Ест";
            case DRINKING: return "Пьёт";
            case COLLECTING_WATER: return "Набирает воду";
            case RESTING: return "Отдыхает";
            case SOCIALIZING: return "Общается";
            case CHOPPING_TREE: return "Рубит дерево";
            case GATHERING_BERRIES: return "Собирает ягоды";
            case MINING_STONE: return "Добывает камень";
            case MINING_ORE: return "Добывает руду";
            default: return "Без дела";
        }
    }

    private static String goalName(ResidentDecisionEngine.Goal goal) {
        if (goal == null) return "Не определено";
        switch (goal) {
            case FLEE: return "Убегает от опасности";
            case DRINK: return "Пьёт";
            case EAT: return "Ест";
            case SEEK_WATER: return "Ищет воду";
            case SEEK_FOOD: return "Ищет пищу";
            case REST: return "Отдыхает";
            case SOCIALIZE: return "Общается";
            case WORK: return "Работает";
            case PLAY: return "Играет";
            case IDLE: return "Без дела";
            default: return "Исследует местность";
        }
    }
    private TextView text(Context c, String value, int size, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(value);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return v;
    }
    private GradientDrawable background(int color, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(12));
        d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }
    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
