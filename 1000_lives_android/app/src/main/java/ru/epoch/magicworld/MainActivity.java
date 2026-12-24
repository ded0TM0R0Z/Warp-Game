package ru.epoch.magicworld;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** World preview entry point with optional first-person RPG testing. */
public final class MainActivity extends Activity {
    private static final long MIN_LOADING_MS = 750L;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable rpgTick = new Runnable() {
        @Override public void run() {
            if (firstPersonOverlay == null || firstPersonOverlay.getVisibility() != View.VISIBLE) return;
            if (rpgSession != null) {
                String event = rpgSession.tick();
                if (event != null && combatLog != null) combatLog.setText(event);
                updateRpgHud();
            }
            uiHandler.postDelayed(this, 250L);
        }
    };
    private FrameLayout root;
    private TerrainMapView mapView;
    private LoadingOverlay loadingOverlay;
    private LinearLayout menuDock;
    private LinearLayout menuPanel;
    private LinearLayout timePanel;
    private TextView[] speedOptions;
    private TextView enterWorldButton;
    private TextView playerStats;
    private TextView combatLog;
    private FrameLayout firstPersonOverlay;
    private JoystickView joystick;
    private RpgPlaySession rpgSession;
    private TextView attackButton;
    private TextView spellSlotOneButton;
    private TextView spellSlotTwoButton;
    private TextView jumpButton;
    private TextView utilityToggle;
    private LinearLayout utilityActions;
    private ru.epoch.magicworld.rpg.MagicSystem.Skill spellSlotOne;
    private ru.epoch.magicworld.rpg.MagicSystem.Skill spellSlotTwo;
    private static final float[] TIME_SPEEDS = {
        0f, 0.5f, 1f, 2f, 4f, 8f, 16f, 32f, 50f, 100f
    };
    private static final String[] TIME_SPEED_LABELS = {
        "ПАУЗА", "0,5×", "1×", "2×", "4×", "8×", "16×", "32×", "50×", "100×"
    };
    private long loadingStartedAt;
    private boolean finishScheduled;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyImmersiveMode();

        loadingStartedAt = SystemClock.elapsedRealtime();
        root = new FrameLayout(this);
        root.setMotionEventSplittingEnabled(true);
        root.setBackgroundColor(Color.rgb(13, 23, 19));
        rpgSession = new RpgPlaySession(this);

        mapView = new TerrainMapView(this, new TerrainMapView.LoadListener() {
            @Override
            public void onProgress(int percentage, String stage) {
                uiHandler.post(() -> {
                    if (loadingOverlay != null) loadingOverlay.setProgress(percentage, stage);
                });
            }

            @Override
            public void onReady() {
                uiHandler.post(MainActivity.this::finishLoading);
            }
        });

        loadingOverlay = new LoadingOverlay(this);
        root.addView(mapView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));
        root.addView(loadingOverlay, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));
        addMenuControls();
        addFirstPersonControls();
        setContentView(root);
    }

    private void addMenuControls() {
        menuDock = new LinearLayout(this);
        menuDock.setOrientation(LinearLayout.HORIZONTAL);
        menuDock.setGravity(Gravity.CENTER_VERTICAL);
        menuDock.setVisibility(View.INVISIBLE);

        menuPanel = createMenuPanel();
        menuPanel.setVisibility(View.GONE);
        timePanel = createMenuPanel();
        timePanel.setVisibility(View.GONE);

        TextView menuHeading = createMenuHeading("МЕНЮ");
        menuPanel.addView(menuHeading, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(30)));

        TextView timeEntry = createMenuAction("ВРЕМЯ");
        timeEntry.setOnClickListener(v -> showTimePanel());
        LinearLayout.LayoutParams entryParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(42));
        entryParams.topMargin = dp(6);
        menuPanel.addView(timeEntry, entryParams);

        TextView back = createMenuAction("← НАЗАД");
        back.setOnClickListener(v -> showMainMenuPanel());
        timePanel.addView(back, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(34)));

        TextView timeHeading = createMenuHeading("СКОРОСТЬ ВРЕМЕНИ");
        timeHeading.setTextSize(11f);
        timePanel.addView(timeHeading, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(30)));

        speedOptions = new TextView[TIME_SPEEDS.length];
        for (int i = 0; i < TIME_SPEEDS.length; i += 2) {
            LinearLayout optionRow = new LinearLayout(this);
            optionRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(35));
            rowParams.bottomMargin = dp(5);
            timePanel.addView(optionRow, rowParams);

            for (int column = 0; column < 2; column++) {
                final int option = i + column;
                if (option >= TIME_SPEEDS.length) break;

                TextView speed = createMenuAction(TIME_SPEED_LABELS[option]);
                speed.setTextSize(12f);
                speed.setOnClickListener(v -> {
                    if (mapView != null) mapView.setTimeSpeed(TIME_SPEEDS[option]);
                    updateTimeSpeedSelection(TIME_SPEEDS[option]);
                });
                LinearLayout.LayoutParams optionParams = new LinearLayout.LayoutParams(
                    0, dp(35), 1f);
                if (column == 0) optionParams.rightMargin = dp(4);
                else optionParams.leftMargin = dp(4);
                optionRow.addView(speed, optionParams);
                speedOptions[option] = speed;
            }
        }

        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(
            dp(190), LinearLayout.LayoutParams.WRAP_CONTENT);
        panelParams.rightMargin = dp(7);
        menuDock.addView(menuPanel, panelParams);
        menuDock.addView(timePanel, new LinearLayout.LayoutParams(
            dp(190), LinearLayout.LayoutParams.WRAP_CONTENT));

        MenuIconButton toggle = new MenuIconButton(this);
        toggle.setBackground(roundedBackground(0xee1b2a21, 0xff526b54));
        toggle.setContentDescription("Открыть меню");
        menuDock.addView(toggle, new LinearLayout.LayoutParams(dp(52), dp(58)));
        toggle.setOnClickListener(v -> toggleMenuPanel());

        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.END | Gravity.CENTER_VERTICAL);
        dockParams.rightMargin = dp(5);
        root.addView(menuDock, dockParams);
        updateTimeSpeedSelection(1f);
    }

    private void addFirstPersonControls() {
        enterWorldButton = createMenuAction("ВОЙТИ В МИР");
        enterWorldButton.setTextSize(15f);
        enterWorldButton.setBackground(roundedBackground(0xee294b35, 0xff8eae7a));
        enterWorldButton.setOnClickListener(v -> setFirstPersonMode(true));
        FrameLayout.LayoutParams enterParams = new FrameLayout.LayoutParams(
                dp(190), dp(52), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        enterParams.bottomMargin = dp(18);
        root.addView(enterWorldButton, enterParams);
        enterWorldButton.setVisibility(View.INVISIBLE);

        firstPersonOverlay = new FrameLayout(this);
        firstPersonOverlay.setMotionEventSplittingEnabled(true);
        firstPersonOverlay.setVisibility(View.GONE);
        root.addView(firstPersonOverlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        playerStats = new TextView(this);
        playerStats.setTextColor(Color.WHITE);
        playerStats.setTextSize(12f);
        playerStats.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        playerStats.setPadding(dp(12), dp(9), dp(12), dp(9));
        playerStats.setBackground(roundedBackground(0xe916211b, 0xff536c54));
        FrameLayout.LayoutParams statsParams = new FrameLayout.LayoutParams(
                dp(250), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        statsParams.setMargins(dp(10), dp(10), dp(8), dp(4));
        firstPersonOverlay.addView(playerStats, statsParams);

        combatLog = new TextView(this);
        combatLog.setTextColor(0xffe6eee2);
        combatLog.setTextSize(11f);
        combatLog.setMaxLines(3);
        combatLog.setPadding(dp(10), dp(8), dp(10), dp(8));
        combatLog.setBackground(roundedBackground(0xe916211b, 0xff536c54));
        FrameLayout.LayoutParams logParams = new FrameLayout.LayoutParams(
                dp(245), dp(66), Gravity.TOP | Gravity.START);
        logParams.setMargins(dp(10), dp(112), dp(8), dp(4));
        firstPersonOverlay.addView(combatLog, logParams);
        combatLog.setText("Стик слева — движение. Свайп справа — обзор. Удерживайте ячейку заклинания, чтобы сменить его.");

        TextView crosshair = new TextView(this);
        crosshair.setText("+");
        crosshair.setTextColor(0xeef4ed);
        crosshair.setTextSize(24f);
        crosshair.setGravity(Gravity.CENTER);
        crosshair.setShadowLayer(dp(2), 0f, 0f, Color.BLACK);
        FrameLayout.LayoutParams crosshairParams = new FrameLayout.LayoutParams(
                dp(34), dp(34), Gravity.CENTER);
        firstPersonOverlay.addView(crosshair, crosshairParams);

        // Fixed-position joystick: its base never follows the finger.
        joystick = new JoystickView(this, (forward, strafe) -> {
            if (mapView != null) mapView.setMovementInput(forward, strafe);
        });
        FrameLayout.LayoutParams joystickParams = new FrameLayout.LayoutParams(
                dp(142), dp(142), Gravity.BOTTOM | Gravity.START);
        joystickParams.setMargins(dp(18), dp(8), dp(8), dp(18));
        firstPersonOverlay.addView(joystick, joystickParams);

        attackButton = createCombatButton("АТАКА", true);
        attackButton.setContentDescription("Физическая атака");
        attackButton.setOnClickListener(v -> runRpgAction(rpgSession.attack()));
        FrameLayout.LayoutParams attackParams = new FrameLayout.LayoutParams(
                dp(88), dp(88), Gravity.BOTTOM | Gravity.END);
        attackParams.setMargins(dp(4), dp(4), dp(18), dp(18));
        firstPersonOverlay.addView(attackButton, attackParams);

        spellSlotOneButton = createCombatButton("+", false);
        spellSlotOneButton.setContentDescription("Выбрать или применить первое заклинание");
        spellSlotOneButton.setOnClickListener(v -> {
            if (spellSlotOne == null) chooseSpellForSlot(0);
            else runRpgAction(rpgSession.cast(spellSlotOne));
        });
        spellSlotOneButton.setOnLongClickListener(v -> {
            chooseSpellForSlot(0);
            return true;
        });
        FrameLayout.LayoutParams spellOneParams = new FrameLayout.LayoutParams(
                dp(62), dp(62), Gravity.BOTTOM | Gravity.END);
        spellOneParams.setMargins(dp(4), dp(4), dp(118), dp(25));
        firstPersonOverlay.addView(spellSlotOneButton, spellOneParams);

        spellSlotTwoButton = createCombatButton("+", false);
        spellSlotTwoButton.setContentDescription("Выбрать или применить второе заклинание");
        spellSlotTwoButton.setOnClickListener(v -> {
            if (spellSlotTwo == null) chooseSpellForSlot(1);
            else runRpgAction(rpgSession.cast(spellSlotTwo));
        });
        spellSlotTwoButton.setOnLongClickListener(v -> {
            chooseSpellForSlot(1);
            return true;
        });
        FrameLayout.LayoutParams spellTwoParams = new FrameLayout.LayoutParams(
                dp(62), dp(62), Gravity.BOTTOM | Gravity.END);
        spellTwoParams.setMargins(dp(4), dp(4), dp(190), dp(25));
        firstPersonOverlay.addView(spellSlotTwoButton, spellTwoParams);

        jumpButton = createCombatButton("ПРЫЖОК", false);
        jumpButton.setTextSize(9f);
        jumpButton.setContentDescription("Прыжок");
        jumpButton.setOnClickListener(v -> {
            if (mapView != null) mapView.requestJump();
        });
        FrameLayout.LayoutParams jumpParams = new FrameLayout.LayoutParams(
                dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        jumpParams.setMargins(dp(4), dp(4), dp(30), dp(116));
        firstPersonOverlay.addView(jumpButton, jumpParams);

        utilityActions = new LinearLayout(this);
        utilityActions.setOrientation(LinearLayout.VERTICAL);
        utilityActions.setPadding(dp(4), dp(4), dp(4), dp(4));
        utilityActions.setBackground(roundedBackground(0xee131d17, 0xff536c54));
        utilityActions.setVisibility(View.GONE);
        String[] labels = {"ЗЕЛЬЕ HP", "ЗЕЛЬЕ MP", "КРАФТ", "ФОКУС", "ОТРАВА",
                "РЕГЕН", "ОРУЖИЕ", "БРОНЯ", "СУМКА", "УРОН", "СИЛА +",
                "ВЕТЕР +", "РАЗЛОМ +", "МОЛНИЯ +", "СОХРАНИТЬ"};
        Runnable[] actionsRun = {
                () -> runRpgAction(rpgSession.useHealingPotion()),
                () -> runRpgAction(rpgSession.useManaPotion()),
                () -> runRpgAction(rpgSession.craftHealingPotion()),
                () -> runRpgAction(rpgSession.applyFocus()),
                () -> runRpgAction(rpgSession.applyPoisonToTarget()),
                () -> runRpgAction(rpgSession.applyRegeneration()),
                () -> runRpgAction(rpgSession.toggleWeapon()),
                () -> runRpgAction(rpgSession.toggleArmor()),
                () -> { combatLog.setText(rpgSession.inventorySummary()); updateRpgHud(); },
                () -> runRpgAction(rpgSession.damagePlayerForTest()),
                () -> runRpgAction(rpgSession.spendStrengthPoint()),
                () -> runRpgAction(rpgSession.upgradeSkill(ru.epoch.magicworld.rpg.MagicSystem.Skill.WIND_SPIRIT)),
                () -> runRpgAction(rpgSession.upgradeSkill(ru.epoch.magicworld.rpg.MagicSystem.Skill.EARTHEN_RIFT)),
                () -> runRpgAction(rpgSession.upgradeSkill(ru.epoch.magicworld.rpg.MagicSystem.Skill.CHAIN_LIGHTNING)),
                () -> { rpgSession.save(); runRpgAction(rpgSession.lastMessage()); }
        };
        for (int i = 0; i < labels.length; i += 3) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
            rowParams.bottomMargin = dp(2);
            utilityActions.addView(row, rowParams);
            for (int column = 0; column < 3; column++) {
                int index = i + column;
                if (index >= labels.length) break;
                TextView button = createMenuAction(labels[index]);
                button.setTextSize(8f);
                LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                        0, dp(32), 1f);
                if (column < 2) buttonParams.rightMargin = dp(2);
                row.addView(button, buttonParams);
                button.setOnClickListener(v -> actionsRun[index].run());
            }
        }
        FrameLayout.LayoutParams utilityParams = new FrameLayout.LayoutParams(
                dp(226), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END | Gravity.CENTER_VERTICAL);
        utilityParams.setMargins(dp(4), dp(4), dp(10), dp(4));
        firstPersonOverlay.addView(utilityActions, utilityParams);

        utilityToggle = createMenuAction("ДЕЙСТВИЯ");
        utilityToggle.setTextSize(10f);
        FrameLayout.LayoutParams utilityToggleParams = new FrameLayout.LayoutParams(
                dp(92), dp(36), Gravity.TOP | Gravity.END);
        utilityToggleParams.setMargins(dp(4), dp(58), dp(10), dp(4));
        firstPersonOverlay.addView(utilityToggle, utilityToggleParams);
        utilityToggle.setOnClickListener(v -> {
            boolean visible = utilityActions.getVisibility() == View.VISIBLE;
            utilityActions.setVisibility(visible ? View.GONE : View.VISIBLE);
            utilityToggle.setText(visible ? "ДЕЙСТВИЯ" : "ЗАКРЫТЬ");
        });

        TextView leave = createMenuAction("КАРТА");
        leave.setTextSize(12f);
        FrameLayout.LayoutParams leaveParams = new FrameLayout.LayoutParams(
                dp(88), dp(40), Gravity.TOP | Gravity.END);
        leaveParams.setMargins(dp(4), dp(10), dp(10), dp(4));
        firstPersonOverlay.addView(leave, leaveParams);
        leave.setOnClickListener(v -> setFirstPersonMode(false));

        loadSpellSlots();
        updateRpgHud();
        updateSpellSlotButtons();
    }

    private TextView createCombatButton(String label, boolean primary) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(0xfff1f5ee);
        button.setTextSize(primary ? 12f : 10f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(primary ? 0xee416b43 : 0xe927382d);
        background.setStroke(Math.max(1, dp(2)), primary ? 0xffb5d19b : 0xff82977b);
        button.setBackground(background);
        button.setElevation(dp(5));
        return button;
    }

    private void loadSpellSlots() {
        android.content.SharedPreferences prefs = getSharedPreferences(
                "1000_lives_combat_layout", MODE_PRIVATE);
        spellSlotOne = readSpellSlot(prefs.getString("slot_one", null));
        spellSlotTwo = readSpellSlot(prefs.getString("slot_two", null));
        if (spellSlotOne != null && spellSlotOne == spellSlotTwo) spellSlotTwo = null;
    }

    private ru.epoch.magicworld.rpg.MagicSystem.Skill readSpellSlot(String name) {
        if (name == null || name.isEmpty()) return null;
        try {
            ru.epoch.magicworld.rpg.MagicSystem.Skill skill =
                    ru.epoch.magicworld.rpg.MagicSystem.Skill.valueOf(name);
            return rpgSession.isSpellUnlocked(skill) ? skill : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    private void saveSpellSlots() {
        getSharedPreferences("1000_lives_combat_layout", MODE_PRIVATE).edit()
                .putString("slot_one", spellSlotOne == null ? "" : spellSlotOne.name())
                .putString("slot_two", spellSlotTwo == null ? "" : spellSlotTwo.name())
                .apply();
    }

    private void chooseSpellForSlot(int slot) {
        java.util.ArrayList<ru.epoch.magicworld.rpg.MagicSystem.Skill> choices =
                new java.util.ArrayList<>();
        java.util.ArrayList<String> names = new java.util.ArrayList<>();
        for (ru.epoch.magicworld.rpg.MagicSystem.Skill skill
                : ru.epoch.magicworld.rpg.MagicSystem.Skill.values()) {
            if (!rpgSession.isSpellUnlocked(skill)) continue;
            choices.add(skill);
            names.add(rpgSession.spellName(skill) + " · ранг " + rpgSession.spellRank(skill));
        }
        if (choices.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Заклинания")
                    .setMessage("Сначала изучите хотя бы одно заклинание.")
                    .setPositiveButton("ПОНЯТНО", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Выбрать заклинание")
                .setItems(names.toArray(new String[0]), (dialog, which) -> {
                    ru.epoch.magicworld.rpg.MagicSystem.Skill selected = choices.get(which);
                    ru.epoch.magicworld.rpg.MagicSystem.Skill other =
                            slot == 0 ? spellSlotTwo : spellSlotOne;
                    if (selected == other) {
                        runRpgAction("Это заклинание уже выбрано в другой ячейке.");
                        return;
                    }
                    if (slot == 0) spellSlotOne = selected;
                    else spellSlotTwo = selected;
                    saveSpellSlots();
                    updateSpellSlotButtons();
                    runRpgAction("В ячейку добавлено: " + rpgSession.spellName(selected) + ".");
                })
                .setNegativeButton("ОТМЕНА", null)
                .show();
    }

    private String spellButtonLabel(ru.epoch.magicworld.rpg.MagicSystem.Skill skill) {
        if (skill == null) return "+";
        switch (skill) {
            case WIND_SPIRIT: return "ВЕТЕР";
            case EARTHEN_RIFT: return "РАЗЛОМ";
            case CHAIN_LIGHTNING: return "МОЛНИЯ";
            default: return "+";
        }
    }

    private void updateSpellSlotButtons() {
        if (spellSlotOneButton != null) {
            spellSlotOneButton.setText(spellButtonLabel(spellSlotOne));
            spellSlotOneButton.setContentDescription(spellSlotOne == null
                    ? "Выбрать первое заклинание"
                    : "Применить " + rpgSession.spellName(spellSlotOne) + "; удерживайте для замены");
        }
        if (spellSlotTwoButton != null) {
            spellSlotTwoButton.setText(spellButtonLabel(spellSlotTwo));
            spellSlotTwoButton.setContentDescription(spellSlotTwo == null
                    ? "Выбрать второе заклинание"
                    : "Применить " + rpgSession.spellName(spellSlotTwo) + "; удерживайте для замены");
        }
    }

    private void setFirstPersonMode(boolean enabled) {
        if (mapView == null || firstPersonOverlay == null) return;
        mapView.setMovementInput(0f, 0f);
        mapView.setFirstPersonMode(enabled);
        firstPersonOverlay.setVisibility(enabled ? View.VISIBLE : View.GONE);
        if (menuDock != null) menuDock.setVisibility(enabled ? View.GONE : View.VISIBLE);
        if (enterWorldButton != null) enterWorldButton.setVisibility(enabled ? View.GONE : View.VISIBLE);
        if (enabled) {
            updateRpgHud();
            uiHandler.removeCallbacks(rpgTick);
            uiHandler.post(rpgTick);
        } else {
            uiHandler.removeCallbacks(rpgTick);
            if (utilityActions != null) utilityActions.setVisibility(View.GONE);
            if (utilityToggle != null) utilityToggle.setText("ДЕЙСТВИЯ");
        }
    }

    private void runRpgAction(String message) {
        if (combatLog != null) combatLog.setText(message);
        updateRpgHud();
    }

    private void updateRpgHud() {
        if (rpgSession == null) return;
        if (playerStats != null) playerStats.setText(rpgSession.hudText());
        if (combatLog != null && combatLog.getText().length() == 0)
            combatLog.setText(rpgSession.lastMessage());
        updateSpellSlotButtons();
    }

    private LinearLayout createMenuPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(10), dp(10), dp(10), dp(8));
        panel.setBackground(roundedBackground(0xee142019, 0xff48604b));
        return panel;
    }

    private TextView createMenuHeading(String label) {
        TextView heading = new TextView(this);
        heading.setText(label);
        heading.setTextColor(0xffedf2e8);
        heading.setTextSize(14f);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setGravity(Gravity.CENTER);
        return heading;
    }

    private TextView createMenuAction(String label) {
        TextView action = new TextView(this);
        action.setText(label);
        action.setTextColor(0xffe6eee2);
        action.setTextSize(13f);
        action.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        action.setGravity(Gravity.CENTER);
        action.setBackground(roundedBackground(0xff203027, 0xff354b3c));
        return action;
    }

    private void showTimePanel() {
        menuPanel.setVisibility(View.GONE);
        timePanel.setVisibility(View.VISIBLE);
    }

    private void showMainMenuPanel() {
        timePanel.setVisibility(View.GONE);
        menuPanel.setVisibility(View.VISIBLE);
    }

    private void toggleMenuPanel() {
        if (menuPanel == null || timePanel == null) return;
        boolean isOpen = menuPanel.getVisibility() == View.VISIBLE
            || timePanel.getVisibility() == View.VISIBLE;
        if (isOpen) {
            menuPanel.setVisibility(View.GONE);
            timePanel.setVisibility(View.GONE);
        } else {
            timePanel.setVisibility(View.GONE);
            menuPanel.setVisibility(View.VISIBLE);
            menuPanel.setTranslationX(dp(14));
            menuPanel.setAlpha(0f);
            menuPanel.animate().translationX(0f).alpha(1f).setDuration(170L).start();
        }
    }

    private void updateTimeSpeedSelection(float selectedSpeed) {
        if (speedOptions == null) return;
        for (int i = 0; i < speedOptions.length; i++) {
            boolean selected = Math.abs(TIME_SPEEDS[i] - selectedSpeed) < 0.001f;
            speedOptions[i].setBackground(roundedBackground(
                selected ? 0xff36533d : 0xff203027,
                selected ? 0xff8eae7a : 0xff354b3c));
            speedOptions[i].setTextColor(selected ? 0xffffffff : 0xffe0e9dd);
        }
    }

    private GradientDrawable roundedBackground(int color, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(11));
        drawable.setStroke(Math.max(1, dp(1)), strokeColor);
        return drawable;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void finishLoading() {
        if (finishScheduled) return;
        finishScheduled = true;
        long elapsed = SystemClock.elapsedRealtime() - loadingStartedAt;
        long delay = Math.max(0L, MIN_LOADING_MS - elapsed);
        uiHandler.postDelayed(() -> {
            if (isFinishing() || loadingOverlay == null) return;
            LoadingOverlay overlay = loadingOverlay;
            overlay.setProgress(100, "Мир готов");
            overlay.setRunning(false);
            overlay.animate()
                .alpha(0f)
                .setDuration(280L)
                .withEndAction(() -> {
                    if (root != null) root.removeView(overlay);
                    if (loadingOverlay == overlay) loadingOverlay = null;
                    if (menuDock != null) menuDock.setVisibility(View.VISIBLE);
                    if (enterWorldButton != null) enterWorldButton.setVisibility(View.VISIBLE);
                })
                .start();
        }, delay);
    }

    private void applyImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        );
    }

    @Override
    protected void onPause() {
        uiHandler.removeCallbacks(rpgTick);
        if (rpgSession != null) rpgSession.save();
        if (mapView != null) {
            mapView.setMovementInput(0f, 0f);
            mapView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) {
            mapView.onResume();
            applyImmersiveMode();
        }
        if (firstPersonOverlay != null && firstPersonOverlay.getVisibility() == View.VISIBLE) {
            uiHandler.removeCallbacks(rpgTick);
            uiHandler.post(rpgTick);
        }
    }

    private final class MenuIconButton extends View {
        private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;

        MenuIconButton(Activity context) {
            super(context);
            density = getResources().getDisplayMetrics().density;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float centerX = getWidth() * 0.5f;
            float top = 14f * density;
            float lineWidth = 25f * density;
            float lineHeight = 2.4f * density;
            iconPaint.setColor(0xffe4ede1);
            iconPaint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 3; i++) {
                float y = top + i * 7f * density;
                canvas.drawRoundRect(centerX - lineWidth * 0.5f, y,
                    centerX + lineWidth * 0.5f, y + lineHeight,
                    lineHeight, lineHeight, iconPaint);
            }
            iconPaint.setTextAlign(Paint.Align.CENTER);
            iconPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            iconPaint.setTextSize(9f * density);
            canvas.drawText("МЕНЮ", centerX, getHeight() - 8f * density, iconPaint);
        }
    }


    private interface JoystickListener {
        void onMove(float forward, float strafe);
    }

    private final class JoystickView extends View {
        private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint knobPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final JoystickListener listener;
        private float centerX, centerY, knobX, knobY, radius;
        private boolean pressed;

        JoystickView(Activity activity, JoystickListener listener) {
            super(activity);
            this.listener = listener;
            basePaint.setColor(0x775d7860);
            basePaint.setStyle(Paint.Style.FILL);
            knobPaint.setColor(0xddc5d8b8);
            knobPaint.setStyle(Paint.Style.FILL);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            centerX = getWidth() * 0.5f;
            centerY = getHeight() * 0.5f;
            radius = Math.min(getWidth(), getHeight()) * 0.43f;
            if (!pressed) { knobX = centerX; knobY = centerY; }
            canvas.drawCircle(centerX, centerY, radius, basePaint);
            canvas.drawCircle(knobX, knobY, radius * 0.43f, knobPaint);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX() - getWidth() * 0.5f;
            float y = event.getY() - getHeight() * 0.5f;
            float max = Math.min(getWidth(), getHeight()) * 0.36f;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    pressed = true;
                    float length = (float)Math.sqrt(x * x + y * y);
                    if (length > max && length > 0f) {
                        x = x / length * max;
                        y = y / length * max;
                    }
                    knobX = getWidth() * 0.5f + x;
                    knobY = getHeight() * 0.5f + y;
                    if (listener != null) listener.onMove(-y / max, x / max);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    pressed = false;
                    knobX = getWidth() * 0.5f;
                    knobY = getHeight() * 0.5f;
                    if (listener != null) listener.onMove(0f, 0f);
                    invalidate();
                    return true;
                default:
                    return true;
            }
        }
    }

    private static final class LoadingOverlay extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;
        private int progress;
        private String stage = "Запуск графики";
        private boolean running = true;

        LoadingOverlay(Activity activity) {
            super(activity);
            density = getResources().getDisplayMetrics().density;
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        }

        void setProgress(int value, String message) {
            progress = Math.max(progress, Math.max(0, Math.min(100, value)));
            if (message != null) stage = message;
            invalidate();
        }

        void setRunning(boolean value) {
            running = value;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();

            paint.setShader(new LinearGradient(
                0f, 0f, w, h,
                new int[] {0xff111e19, 0xff17291f, 0xff0c1512},
                null, Shader.TileMode.CLAMP
            ));
            canvas.drawRect(0f, 0f, w, h, paint);
            paint.setShader(null);

            paint.setColor(0x183f7550);
            canvas.drawCircle(w * 0.13f, h * 0.22f, Math.min(w, h) * 0.34f, paint);
            paint.setColor(0x123f7550);
            canvas.drawCircle(w * 0.88f, h * 0.80f, Math.min(w, h) * 0.42f, paint);

            float centerX = w * 0.5f;
            float titleY = h * 0.405f;

            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            paint.setTextSize(Math.min(42f * density, h * 0.12f));
            paint.setColor(0xffedf2e8);
            canvas.drawText("1000 ЖИЗНЕЙ", centerX, titleY, paint);

            paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            paint.setTextSize(10f * density);
            paint.setColor(0xff91b58b);
            canvas.drawText("ПОДГОТОВКА МИРА", centerX, titleY + 27f * density, paint);

            float barWidth = Math.min(w * 0.66f, 510f * density);
            float barHeight = Math.max(6f * density, Math.min(9f * density, h * 0.025f));
            float left = centerX - barWidth * 0.5f;
            float top = h * 0.585f;
            RectF track = new RectF(left, top, left + barWidth, top + barHeight);
            float radius = barHeight * 0.5f;

            paint.setColor(0xff2b3c32);
            canvas.drawRoundRect(track, radius, radius, paint);

            float filled = barWidth * (progress / 100f);
            if (filled > 0f) {
                RectF fill = new RectF(left, top, left + filled, top + barHeight);
                paint.setShader(new LinearGradient(
                    left, top, left + Math.max(1f, filled), top + barHeight,
                    0xff547f59, 0xffa8c58a, Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(fill, radius, radius, paint);
                paint.setShader(null);
            }

            if (running) {
                float shimmerWidth = Math.min(58f * density, barWidth * 0.18f);
                float travel = (SystemClock.elapsedRealtime() % 1100L) / 1100f;
                float shimmerLeft = left + travel * (barWidth + shimmerWidth) - shimmerWidth;
                RectF shimmer = new RectF(shimmerLeft, top, shimmerLeft + shimmerWidth, top + barHeight);
                paint.setShader(new LinearGradient(
                    shimmer.left, top, shimmer.right, top,
                    new int[] {0x005f9567, 0x995f9567, 0x005f9567},
                    null, Shader.TileMode.CLAMP
                ));
                canvas.drawRoundRect(shimmer, radius, radius, paint);
                paint.setShader(null);
            }

            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            paint.setTextSize(11f * density);
            paint.setColor(0xffbac7b8);
            canvas.drawText(stage, left, top + 31f * density, paint);

            paint.setTextAlign(Paint.Align.RIGHT);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            paint.setColor(0xffe1eadb);
            canvas.drawText(progress + "%", left + barWidth, top + 31f * density, paint);

            if (running) postInvalidateDelayed(16L);
        }
    }
}
