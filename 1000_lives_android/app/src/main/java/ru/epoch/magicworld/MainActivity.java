package ru.epoch.magicworld;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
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

import ru.epoch.magicworld.rpg.MagicSystem;
import ru.epoch.magicworld.rpg.RpgCharacter;
import ru.epoch.magicworld.rpg.RpgProfile;
import ru.epoch.magicworld.rpg.WorldSaveData;
import ru.epoch.magicworld.rpg.WorldSaveRepository;

/** Map-only entry point with a real map-generation loading screen. */
public final class MainActivity extends Activity {
    private static final long MIN_LOADING_MS = 750L;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable autosave = new Runnable() {
        @Override public void run() {
            savePlayerProfile();
            uiHandler.postDelayed(this, 30_000L);
        }
    };
    private FrameLayout root;
    private TerrainMapView mapView;
    private LinearLayout mapButtons;
    private LinearLayout topRow;
    private LoadingOverlay loadingOverlay;
    private LinearLayout menuDock;
    private LinearLayout menuPanel;
    private LinearLayout timePanel;
    private ResidentInfoPanel residentInfoPanel;
    private PlayerInfoPanel playerInfoPanel;
    private FirstPersonHandsView firstPersonHandsView;
    private final TextView[] spellSlotViews = new TextView[2];
    private final MagicSystem.Skill[] equippedSpells = new MagicSystem.Skill[2];
    private SharedPreferences spellSlotPreferences;
    private TextView progressionStatus;
    private TextView meditationToggle;
    private PlayerHudView playerHudView;
    private float currentStamina = 100f;
    private boolean movementActive;
    private long nextStrike, nextHarvest;
    private FrameLayout deathOverlay;
    private boolean meditating;
    private boolean deathShown;
    private long lastMeditationManaTickMs = Long.MIN_VALUE;
    private long lastMeditationWisdomTickMs = Long.MIN_VALUE;
    private final Runnable hideProgressionNotification = () -> {
        if (progressionStatus != null) progressionStatus.setVisibility(View.GONE);
    };
    private final Runnable progressionTick = new Runnable() {
        @Override public void run() {
            if (playerProfile != null && !playerProfile.getCharacter().isAlive()) showDeathScreen();
            long now = SystemClock.elapsedRealtime();
            if (mapView != null && mapView.isFirstPersonEnabled()) {
                currentStamina = Math.max(0f, Math.min(100f,
                    currentStamina + (movementActive ? -16f : 12f)));
                if (currentStamina <= 0f && movementActive) {
                    movementActive = false;
                    mapView.setFirstPersonMove(0f, 0f);
                }
                if (playerHudView != null) playerHudView.update(playerProfile, currentStamina);
            }
            if (meditating && playerProfile != null && playerProfile.getCharacter().isAlive()) {
                if (lastMeditationManaTickMs == Long.MIN_VALUE) lastMeditationManaTickMs = now;
                if (lastMeditationWisdomTickMs == Long.MIN_VALUE) lastMeditationWisdomTickMs = now;
                RpgCharacter character = playerProfile.getCharacter();
                boolean profileChanged = false;
                if (now - lastMeditationManaTickMs >= 2_000L) {
                    character.restoreMana(3);
                    lastMeditationManaTickMs = now;
                    profileChanged = true;
                }
                if (now - lastMeditationWisdomTickMs >= 1_000L) {
                    int gained = character.gainMeditationAttributes();
                    lastMeditationWisdomTickMs = now;
                    if ((gained & 1) != 0 && (gained & 2) != 0) {
                        showProgressionMessage("+1 Мудрость   +1 Интеллект");
                    } else if ((gained & 1) != 0) {
                        showProgressionMessage("+1 Мудрость");
                    } else if ((gained & 2) != 0) {
                        showProgressionMessage("+1 Интеллект");
                    }
                    profileChanged = gained != 0 || profileChanged;

                }
                if (profileChanged && playerInfoPanel != null
                        && playerInfoPanel.getVisibility() == View.VISIBLE)
                    playerInfoPanel.refreshContent();
            } else {
                lastMeditationManaTickMs = Long.MIN_VALUE;
                lastMeditationWisdomTickMs = Long.MIN_VALUE;
            }
            uiHandler.postDelayed(this, 1_000L);
        }
    };
    private RpgProfile playerProfile;
    private WorldSaveRepository saveRepository;
    private LinearLayout firstPersonControls;
    private TextView firstPersonToggle;
    private TextView playerProfileToggle;
    private TextView[] speedOptions;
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
        initializePlayerProfile();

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
        MapLabelView labels = new MapLabelView(this);
        root.addView(labels, 1, new FrameLayout.LayoutParams(-1, -1));
        mapView.setLabelView(labels, this::showProgressionMessage);
        addMenuControls();
        addResidentInfoPanel();
        addPlayerControls();
        loadingOverlay.setElevation(dp(32));
        loadingOverlay.setClickable(true);
        loadingOverlay.bringToFront();
        if (playerProfile != null) {
            mapView.setPlayerTraining(playerProfile.getCharacter(), status -> {
                if (playerInfoPanel != null) playerInfoPanel.setTrainingStatus(status);
            });
        }
        if (playerProfile != null && saveRepository != null) {
            WorldSaveRepository.LoadResult saved = saveRepository.load();
            if (saved.isSuccess()) {
                mapView.restoreSavedCamera(saved.data.cameraX, saved.data.cameraZ,
                    saved.data.cameraYaw, saved.data.cameraDistance, saved.data.playerX,
                    saved.data.playerZ, saved.data.playerYaw, saved.data.playerPositionInitialized);
            }
        }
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

    private void addResidentInfoPanel() {
        residentInfoPanel = new ResidentInfoPanel(this);
        residentInfoPanel.setVisibility(View.GONE);
        residentInfoPanel.setCloseListener(() -> residentInfoPanel.setVisibility(View.GONE));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            dp(350), dp(360), Gravity.BOTTOM | Gravity.END);
        params.rightMargin = dp(12);
        params.bottomMargin = dp(12);
        root.addView(residentInfoPanel, params);
        mapView.setResidentSelectionListener(new TerrainMapView.ResidentSelectionListener() {
            @Override
            public void onResidentSelected(ResidentProfile resident,
                                           ResidentDecisionEngine.Goal goal,
                                           float relationship) {
                if (mapView.isFirstPersonEnabled()) return;
                residentInfoPanel.bind(resident, goal, relationship);
                residentInfoPanel.setVisibility(View.VISIBLE);
            }

            @Override
            public void onSelectionCleared() {
                residentInfoPanel.setVisibility(View.GONE);
            }
        });
    }

    private void initializePlayerProfile() {
        SharedPreferences preferences = getSharedPreferences("1000_lives_saves", MODE_PRIVATE);
        saveRepository = new WorldSaveRepository(new WorldSaveRepository.Storage() {
            @Override public String read(String key) {
                return preferences.getString(key, null);
            }

            @Override public void writeAtomically(String key, String value) throws Exception {
                SharedPreferences.Editor editor=preferences.edit().putString(key,value);
                if (mapView!=null) mapView.stageWorld(editor);
                editor.apply();
            }

            @Override public void delete(String key) throws Exception {
                if (!preferences.edit().remove(key).commit()) {
                    throw new Exception("Android SharedPreferences delete failed");
                }
            }
        });
        WorldSaveRepository.LoadResult loaded = saveRepository.load();
        if (loaded.isSuccess()) {
            try {
                playerProfile = RpgProfile.restore("player:local", loaded.data, 24, 120.0);
            } catch (RuntimeException invalidProfile) {
                playerProfile = new RpgProfile("player:local", 24, 120.0);
            }
        } else {
            playerProfile = new RpgProfile("player:local", 24, 120.0);
        }
    }

    private void savePlayerProfile() {
        if (saveRepository == null || playerProfile == null) return;
        try {
            float x = mapView == null ? 0f : mapView.getSaveCameraX();
            float z = mapView == null ? 0f : mapView.getSaveCameraZ();
            float yaw = mapView == null ? 0f : mapView.getSaveCameraYaw();
            float distance = mapView == null ? 650f : mapView.getSaveCameraDistance();
            float playerX = mapView == null ? x : mapView.getSavePlayerX();
            float playerZ = mapView == null ? z : mapView.getSavePlayerZ();
            float playerYaw = mapView == null ? yaw : mapView.getSavePlayerYaw();
            boolean playerPositionInitialized = mapView != null && mapView.hasPlayerPosition();
            WorldSaveData data = playerProfile.toSaveData(
                Math.max(0L, System.currentTimeMillis()), 0, x, z, yaw, distance,
                playerX, playerZ, playerYaw, playerPositionInitialized);
            saveRepository.save(data);
        } catch (Exception error) {
            showProgressionMessage("Не удалось сохранить игру");
        }
    }

    private TextView layerButton(String name, boolean locations) {
        TextView button = createMenuAction(name);
        button.setTextSize(12f);
        button.setContentDescription(name + ", выключено");
        button.setOnClickListener(v -> {
            boolean on = !v.isSelected();
            v.setSelected(on);
            button.setContentDescription(name + (on ? ", включено" : ", выключено"));
            int accent = locations ? 0xffffda8c : 0xff8ff8d8;
            button.setTextColor(on ? 0xff11261e : 0xffe6eee2);
            button.setBackground(pillBackground(on ? accent : 0xff203027,
                on ? accent : 0xff354b3c, 23f));
            mapView.setLayer(locations, on);
            if (!on && locations) showProgressionMessage("");
            if (!on && !locations) residentInfoPanel.setVisibility(View.GONE);
        });
        return button;
    }

    private void addPlayerControls() {
        topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        firstPersonToggle = createMenuAction("В ПЕРВОЕ ЛИЦО");
        firstPersonToggle.setOnClickListener(v -> toggleFirstPerson());
        topRow.addView(firstPersonToggle, new LinearLayout.LayoutParams(dp(132), dp(42)));

        playerProfileToggle = createMenuAction("ПЕРСОНАЖ");
        playerProfileToggle.setVisibility(View.VISIBLE);
        playerProfileToggle.setOnClickListener(v -> togglePlayerInfoPanel());
        LinearLayout.LayoutParams profileButtonParams =
            new LinearLayout.LayoutParams(dp(102), dp(42));
        profileButtonParams.leftMargin = dp(7);
        topRow.addView(playerProfileToggle, profileButtonParams);

        FrameLayout.LayoutParams topParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.START);
        topParams.leftMargin = dp(12);
        topParams.topMargin = dp(12);
        root.addView(topRow, topParams);

        mapButtons = new LinearLayout(this);
        mapButtons.addView(layerButton("Локации", true), new LinearLayout.LayoutParams(dp(88), dp(42)));
        LinearLayout.LayoutParams people = new LinearLayout.LayoutParams(dp(84), dp(42));
        people.leftMargin = dp(6);
        mapButtons.addView(layerButton("Жители", false), people);
        FrameLayout.LayoutParams layers = new FrameLayout.LayoutParams(-2,-2,Gravity.TOP | Gravity.END);
        layers.rightMargin = layers.topMargin = dp(12);
        root.addView(mapButtons, layers);

        firstPersonHandsView = new FirstPersonHandsView(this, playerProfile);
        firstPersonHandsView.setVisibility(View.GONE);
        root.addView(firstPersonHandsView, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        progressionStatus = createMenuAction("");
        progressionStatus.setTextSize(11f);
        progressionStatus.setPadding(dp(12), dp(6), dp(12), dp(6));
        progressionStatus.setVisibility(View.GONE);
        FrameLayout.LayoutParams statusParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        statusParams.topMargin = dp(102);
        root.addView(progressionStatus, statusParams);

        firstPersonControls = new LinearLayout(this);
        firstPersonControls.setOrientation(LinearLayout.HORIZONTAL);
        firstPersonControls.setGravity(Gravity.BOTTOM | Gravity.CENTER_VERTICAL);
        firstPersonControls.setVisibility(View.GONE);

        VirtualJoystickView joystick = new VirtualJoystickView(this, (forward, strafe) -> {
            boolean moving = Math.abs(forward) + Math.abs(strafe) > 0.08f;
            if (moving) stopMeditationForAction();
            movementActive = moving && currentStamina > 0f;
            if (mapView != null) mapView.setFirstPersonMove(
                movementActive ? forward : 0f, movementActive ? strafe : 0f);
        });
        firstPersonControls.addView(joystick, new LinearLayout.LayoutParams(dp(154), dp(154)));

        FrameLayout.LayoutParams movementParams = new FrameLayout.LayoutParams(
            dp(154), dp(154), Gravity.BOTTOM | Gravity.START);
        movementParams.leftMargin = dp(14);
        movementParams.bottomMargin = dp(14);
        root.addView(firstPersonControls, movementParams);

        FrameLayout actionPad = new FrameLayout(this);
        loadSpellSlots();
        for (int i = 0; i < spellSlotViews.length; i++) {
            final int slot = i;
            TextView spellSlot = createRoundAction("✦", 56, 20, 0xff236b83);
            spellSlotViews[i] = spellSlot;
            spellSlot.setContentDescription("Заклинание " + (i + 1));
            spellSlot.setOnClickListener(v -> {
                if (equippedSpells[slot] == null) showSpellSelection(slot);
                else castEquippedSpell(slot);
            });
            spellSlot.setOnLongClickListener(v -> {
                showSpellSelection(slot);
                return true;
            });
            FrameLayout.LayoutParams slotParams = new FrameLayout.LayoutParams(dp(56), dp(56),
                Gravity.BOTTOM | Gravity.END);
            slotParams.rightMargin = dp(i == 0 ? 72 : 8);
            slotParams.bottomMargin = dp(78);
            actionPad.addView(spellSlot, slotParams);
        }
        updateSpellSlotLabels();

        TextView harvest = createRoundAction("⛏", 48, 19, 0xff8a3434);
        harvest.setContentDescription("Сбор ресурсов");
        harvest.setOnClickListener(v -> {
            long now=SystemClock.elapsedRealtime();
            if (now<nextHarvest || currentStamina<5) return;
            nextHarvest=now+450;
            stopMeditationForAction();
            if (firstPersonHandsView != null) firstPersonHandsView.playAction();
            if (mapView != null && playerProfile != null) {
                mapView.harvestNearestResource(playerProfile, (message, success) -> {
                    showProgressionMessage(message);
                    if (success && playerInfoPanel != null
                            && playerInfoPanel.getVisibility() == View.VISIBLE)
                        playerInfoPanel.refreshContent();
                    if (success) currentStamina=Math.max(0,currentStamina-5);
                });
            }
        });
        FrameLayout.LayoutParams harvestParams = new FrameLayout.LayoutParams(dp(48), dp(48),
            Gravity.BOTTOM | Gravity.START);
        harvestParams.leftMargin = dp(4);
        harvestParams.bottomMargin = dp(5);
        actionPad.addView(harvest, harvestParams);

        TextView strike = createRoundAction("⚔", 76, 30, 0xff30343a);
        strike.setContentDescription("Основная атака");
        strike.setOnClickListener(v -> performTrainingStrike());
        FrameLayout.LayoutParams strikeParams = new FrameLayout.LayoutParams(dp(76), dp(76),
            Gravity.BOTTOM | Gravity.END);
        actionPad.addView(strike, strikeParams);

        meditationToggle = createRoundAction("✧", 48, 22, 0xff315c43);
        meditationToggle.setContentDescription("Медитация");
        meditationToggle.setOnClickListener(v -> toggleMeditation());
        FrameLayout.LayoutParams meditationParams = new FrameLayout.LayoutParams(dp(48), dp(48),
            Gravity.TOP | Gravity.START);
        meditationParams.leftMargin = dp(4);
        meditationParams.topMargin = dp(2);
        actionPad.addView(meditationToggle, meditationParams);

        TextView jump = createRoundAction("↑", 50, 26, 0xff4b4d58);
        jump.setContentDescription("Прыжок");
        jump.setOnClickListener(v -> {
            stopMeditationForAction();
            if (mapView != null) mapView.requestJump();
        });
        FrameLayout.LayoutParams jumpParams = new FrameLayout.LayoutParams(dp(50), dp(50),
            Gravity.TOP | Gravity.END);
        jumpParams.rightMargin = dp(5);
        jumpParams.topMargin = dp(2);
        actionPad.addView(jump, jumpParams);

        FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(
            dp(190), dp(190), Gravity.BOTTOM | Gravity.END);
        actionParams.rightMargin = dp(12);
        actionParams.bottomMargin = dp(14);
        root.addView(actionPad, actionParams);
        actionPad.setVisibility(View.GONE);
        firstPersonControls.setTag(actionPad);

        playerHudView = new PlayerHudView(this);
        playerHudView.setVisibility(View.GONE);
        FrameLayout.LayoutParams hudParams = new FrameLayout.LayoutParams(dp(214), dp(88),
            Gravity.TOP | Gravity.START);
        hudParams.leftMargin = dp(10);
        hudParams.topMargin = dp(8);
        root.addView(playerHudView, hudParams);
        playerHudView.update(playerProfile, currentStamina);

        playerInfoPanel = new PlayerInfoPanel(this, playerProfile);
        playerInfoPanel.setEquipmentChangedListener(() -> {
            if (firstPersonHandsView != null) firstPersonHandsView.invalidate();
        });
        playerInfoPanel.setProfileChangedListener(() -> {
            updateSpellSlotLabels();
            savePlayerProfile();
        });
        playerInfoPanel.setVisibility(View.GONE);
        playerInfoPanel.setCloseListener(() -> playerInfoPanel.setVisibility(View.GONE));
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int panelWidth = Math.max(dp(240), Math.min(dp(520), metrics.widthPixels - dp(24)));
        int panelHeight = Math.max(dp(300), Math.min(dp(620), metrics.heightPixels - dp(80)));
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
            panelWidth, panelHeight, Gravity.CENTER);
        root.addView(playerInfoPanel, panelParams);

        deathOverlay = new FrameLayout(this);
        deathOverlay.setBackgroundColor(0xb9000000);
        LinearLayout deathCard = createMenuPanel();
        deathCard.setGravity(Gravity.CENTER);
        TextView deathTitle = createMenuHeading("ВЫ ПОГИБЛИ");
        deathTitle.setTextSize(22f);
        deathCard.addView(deathTitle, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(54)));
        TextView deathDescription = new TextView(this);
        deathDescription.setText("Ваш путь временно окончен.\nВозрождение вернёт вас в лес.");
        deathDescription.setTextColor(0xffcbd6c8);
        deathDescription.setTextSize(13f);
        deathDescription.setGravity(Gravity.CENTER);
        deathCard.addView(deathDescription, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(70)));
        TextView respawn = createMenuAction("ВОЗРОДИТЬСЯ");
        LinearLayout.LayoutParams respawnParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        respawnParams.topMargin = dp(12);
        deathCard.addView(respawn, respawnParams);
        respawn.setOnClickListener(v -> respawnPlayer());
        FrameLayout.LayoutParams deathCardParams = new FrameLayout.LayoutParams(
            dp(300), dp(240), Gravity.CENTER);
        deathOverlay.addView(deathCard, deathCardParams);
        deathOverlay.setVisibility(View.GONE);
        root.addView(deathOverlay, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private TextView createHoldButton(String label, Runnable onDown, Runnable onUp) {
        TextView button = createMenuAction(label);
        button.setTextSize(10f);
        button.setOnTouchListener((view, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                onDown.run();
                return true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                onUp.run();
                return true;
            }
            return true;
        });
        return button;
    }

    private void toggleFirstPerson() {
        if (mapView == null) return;
        boolean enable = !mapView.isFirstPersonEnabled();
        mapView.setFirstPersonEnabled(enable);
        firstPersonToggle.setText(enable ? "НА КАРТУ" : "В ПЕРВОЕ ЛИЦО");
        firstPersonControls.setVisibility(enable ? View.VISIBLE : View.GONE);
        movementActive = false;
        if (!enable && mapView != null) mapView.setFirstPersonMove(0f, 0f);
        if (playerHudView != null) {
            playerHudView.setVisibility(enable ? View.VISIBLE : View.GONE);
            playerHudView.update(playerProfile, currentStamina);
        }
        mapButtons.setVisibility(enable ? View.GONE : View.VISIBLE);
        FrameLayout.LayoutParams bar = (FrameLayout.LayoutParams) topRow.getLayoutParams();
        bar.gravity = Gravity.TOP | (enable ? Gravity.END : Gravity.START);
        bar.rightMargin = dp(12);
        topRow.setLayoutParams(bar);
        if (firstPersonHandsView != null)
            firstPersonHandsView.setVisibility(enable ? View.VISIBLE : View.GONE);
        View actionPad = (View) firstPersonControls.getTag();
        if (actionPad != null) actionPad.setVisibility(enable ? View.VISIBLE : View.GONE);
        if (!enable) {
            meditating = false;
            if (meditationToggle != null) meditationToggle.setText("✧");
        }
        playerProfileToggle.setVisibility(View.VISIBLE);
        if (menuDock != null) menuDock.setVisibility(enable ? View.GONE : View.VISIBLE);
        if (residentInfoPanel != null) residentInfoPanel.setVisibility(View.GONE);
        if (playerInfoPanel != null) playerInfoPanel.setVisibility(View.GONE);
    }

    private void togglePlayerInfoPanel() {
        if (playerInfoPanel == null) return;
        if (playerInfoPanel.getVisibility() == View.VISIBLE) {
            playerInfoPanel.animate().alpha(0f).scaleX(0.94f).scaleY(0.94f)
                .setDuration(140L).withEndAction(() -> {
                    playerInfoPanel.setVisibility(View.GONE);
                    playerInfoPanel.setAlpha(1f);
                    playerInfoPanel.setScaleX(1f);
                    playerInfoPanel.setScaleY(1f);
                }).start();
        } else {
            playerInfoPanel.refreshContent();
            playerInfoPanel.setAlpha(0f);
            playerInfoPanel.setScaleX(0.94f);
            playerInfoPanel.setScaleY(0.94f);
            playerInfoPanel.setVisibility(View.VISIBLE);
            playerInfoPanel.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(180L).start();
        }
    }

    private void loadSpellSlots() {
        spellSlotPreferences = getSharedPreferences("1000_lives_spell_slots", MODE_PRIVATE);
        for (int i = 0; i < equippedSpells.length; i++) {
            String value = spellSlotPreferences.getString("slot_" + i, "");
            try {
                MagicSystem.Skill skill = value.isEmpty() ? null : MagicSystem.Skill.valueOf(value);
                equippedSpells[i] = skill != null && playerProfile.getMagic().getRank(skill) > 0
                    ? skill : null;
            } catch (IllegalArgumentException invalid) {
                equippedSpells[i] = null;
            }
        }
        if (equippedSpells[0] != null && equippedSpells[0] == equippedSpells[1])
            equippedSpells[1] = null;
    }

    private void saveSpellSlots() {
        if (spellSlotPreferences == null) return;
        SharedPreferences.Editor editor = spellSlotPreferences.edit();
        for (int i = 0; i < equippedSpells.length; i++) {
            editor.putString("slot_" + i, equippedSpells[i] == null ? "" : equippedSpells[i].name());
        }
        editor.apply();
    }

    private void updateSpellSlotLabels() {
        for (int i = 0; i < spellSlotViews.length; i++) {
            if (spellSlotViews[i] == null) continue;
            MagicSystem.Skill skill = equippedSpells[i];
            if (skill == null) {
                spellSlotViews[i].setText("+");
                spellSlotViews[i].setContentDescription("Пустой слот заклинания");
            } else {
                spellSlotViews[i].setText("✦\n" + playerProfile.getMagic().getRank(skill));
                spellSlotViews[i].setContentDescription(MagicSystem.getSpell(skill).name);
            }
        }
    }

    private void showSpellSelection(int slot) {
        if (playerProfile == null) return;
        java.util.ArrayList<MagicSystem.Skill> learned = new java.util.ArrayList<>();
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        MagicSystem.Skill other = equippedSpells[1 - slot];
        for (MagicSystem.Skill skill : MagicSystem.Skill.values()) {
            if (skill == other || playerProfile.getMagic().getRank(skill) <= 0) continue;
            learned.add(skill);
            labels.add(MagicSystem.getSpell(skill).name + " · ур. "
                + playerProfile.getMagic().getRank(skill));
        }
        if (learned.isEmpty()) {
            showProgressionMessage("Сначала изучите заклинание в меню навыков.");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Выбрать заклинание")
            .setItems(labels.toArray(new String[0]), (dialog, which) -> {
                equippedSpells[slot] = learned.get(which);
                saveSpellSlots();
                updateSpellSlotLabels();
            }).setNegativeButton("ОТМЕНА", null).show();
    }

    private void castEquippedSpell(int slot) {
        if (playerProfile == null || slot < 0 || slot >= equippedSpells.length) return;
        MagicSystem.Skill skill = equippedSpells[slot];
        if (skill == null) {
            showSpellSelection(slot);
            return;
        }
        MagicSystem.Spell spell = MagicSystem.getSpell(skill);
        MagicSystem.CastResult result = playerProfile.getMagic().cast(skill,
            playerProfile.getCharacter(), 1, SystemClock.elapsedRealtime());
        showProgressionMessage(result.success
            ? spell.name + " · " + mapView.attack(playerProfile,result.damage,24f)
            : result.reason);
        if (result.success) {
            if (playerInfoPanel != null && playerInfoPanel.getVisibility() == View.VISIBLE)
                playerInfoPanel.refreshContent();
            savePlayerProfile();
        }
    }

    private void stopMeditationForAction() {
        if (!meditating) return;
        meditating = false;
        lastMeditationManaTickMs = Long.MIN_VALUE;
        lastMeditationWisdomTickMs = Long.MIN_VALUE;
        if (meditationToggle != null) meditationToggle.setText("✧");
    }

    private void toggleMeditation() {
        if (mapView == null || !mapView.isFirstPersonEnabled() || playerProfile == null) return;
        meditating = !meditating;
        lastMeditationManaTickMs = Long.MIN_VALUE;
        lastMeditationWisdomTickMs = Long.MIN_VALUE;
        if (meditating) {
            movementActive = false;
            mapView.setFirstPersonMove(0f, 0f);
        }
        if (meditationToggle != null)
            meditationToggle.setText(meditating ? "Ⅱ" : "✧");
        showProgressionMessage(meditating
            ? "Медитация: +1 Мудрость и +1 Интеллект в секунду."
            : "Медитация завершена");
    }

    private void performTrainingStrike() {
        if (mapView == null || !mapView.isFirstPersonEnabled() || playerProfile == null) return;
        long now=SystemClock.elapsedRealtime();
        if (now<nextStrike || currentStamina<4f) return;
        stopMeditationForAction();
        RpgCharacter c=playerProfile.getCharacter();
        nextStrike=now+Math.max(240,540-c.getDexterity()*4);
        currentStamina-=4;
        firstPersonHandsView.playAction();
        ru.epoch.magicworld.rpg.Item weapon=playerProfile.getEquipment().getWeapon();
        float reach=weapon!=null && "hunter_bow".equals(weapon.getId()) ? 22 : 3.4f;
        showProgressionMessage(mapView.attack(playerProfile,
            c.physicalDamage()+playerProfile.getEquipment().getAttackBonus(),reach));
    }

    private void showProgressionMessage(String message) {
        if (progressionStatus == null) return;
        progressionStatus.removeCallbacks(hideProgressionNotification);
        if (message == null || message.isEmpty()) {
            progressionStatus.setVisibility(View.GONE);
        } else {
            progressionStatus.setText(message);
            progressionStatus.setVisibility(View.VISIBLE);
            progressionStatus.postDelayed(hideProgressionNotification, 1_150L);
        }
    }

    private void showDeathScreen() {
        if (deathShown) return;
        deathShown = true;
        meditating = false;

        if (meditationToggle != null) meditationToggle.setText("✧");
        if (mapView != null) mapView.setFirstPersonMove(0f, 0f);
        if (firstPersonControls != null) firstPersonControls.setVisibility(View.GONE);
        if (firstPersonHandsView != null) firstPersonHandsView.setVisibility(View.GONE);
        if (firstPersonControls != null) {
            View actionPad = (View) firstPersonControls.getTag();
            if (actionPad != null) actionPad.setVisibility(View.GONE);
        }
        if (playerInfoPanel != null) playerInfoPanel.setVisibility(View.GONE);
        if (residentInfoPanel != null) residentInfoPanel.setVisibility(View.GONE);
        if (menuDock != null) menuDock.setVisibility(View.GONE);
        if (deathOverlay != null) deathOverlay.setVisibility(View.VISIBLE);
        showProgressionMessage("");
        savePlayerProfile();
    }

    private void respawnPlayer() {
        if (playerProfile == null || mapView == null) return;
        playerProfile.getCharacter().respawn();
        deathShown = false;
        meditating = false;

        mapView.respawnAtForest();
        if (firstPersonToggle != null) firstPersonToggle.setText("ВЕРНУТЬ КАРТУ");
        if (firstPersonControls != null) firstPersonControls.setVisibility(View.VISIBLE);
        if (firstPersonHandsView != null) firstPersonHandsView.setVisibility(View.VISIBLE);
        if (firstPersonControls != null) {
            View actionPad = (View) firstPersonControls.getTag();
            if (actionPad != null) actionPad.setVisibility(View.VISIBLE);
        }
        if (playerProfileToggle != null) playerProfileToggle.setVisibility(View.VISIBLE);
        if (menuDock != null) menuDock.setVisibility(View.GONE);
        if (deathOverlay != null) deathOverlay.setVisibility(View.GONE);
        if (playerInfoPanel != null && playerInfoPanel.getVisibility() == View.VISIBLE)
            playerInfoPanel.refreshContent();
        showProgressionMessage("Вы возродились в лесу.");
        uiHandler.postDelayed(this::savePlayerProfile, 250L);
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

    private TextView createRoundAction(String label, int sizeDp, int textSize, int fillColor) {
        TextView action = new TextView(this);
        action.setText(label);
        action.setTextColor(Color.WHITE);
        action.setTextSize(textSize);
        action.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        action.setGravity(Gravity.CENTER);
        action.setIncludeFontPadding(false);
        GradientDrawable background = new GradientDrawable();
        background.setShape(GradientDrawable.OVAL);
        background.setColor(0xd91a211f);
        background.setStroke(dp(2), fillColor);
        action.setBackground(background);
        action.setElevation(dp(5));
        return action;
    }

    private TextView createMenuAction(String label) {
        TextView action = new TextView(this);
        action.setText(label);
        action.setTextColor(0xffe6eee2);
        action.setTextSize(13f);
        action.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        action.setGravity(Gravity.CENTER);
        action.setBackground(pillBackground(0xff203027, 0xff354b3c, 23f));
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

    private GradientDrawable pillBackground(int color, int strokeColor, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(Math.max(1, dp(1)), strokeColor);
        return drawable;
    }

    private GradientDrawable roundedBackground(int color, int strokeColor) {
        return pillBackground(color, strokeColor, 11f);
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
        uiHandler.removeCallbacks(autosave);
        uiHandler.removeCallbacks(progressionTick);
        meditating = false;
        if (mapView != null) mapView.onPause();
        savePlayerProfile();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        uiHandler.removeCallbacks(progressionTick);
        uiHandler.post(progressionTick);
        uiHandler.removeCallbacks(autosave);
        uiHandler.postDelayed(autosave, 30_000L);
        if (mapView != null) {
            mapView.onResume();
            applyImmersiveMode();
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

    private final class PlayerHudView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density = getResources().getDisplayMetrics().density;
        private RpgProfile profile;
        private float stamina = 100f;

        PlayerHudView(Context context) { super(context); }

        void update(RpgProfile value, float staminaValue) {
            profile = value;
            stamina = Math.max(0f, Math.min(100f, staminaValue));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float d = density;
            float left = 2f * d, top = 2f * d;
            float width = getWidth() - 4f * d, height = getHeight() - 4f * d;
            paint.setColor(0xc9101716);
            canvas.drawRoundRect(left, top, left + width, top + height, 13f * d, 13f * d, paint);
            paint.setColor(0xff68756e);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1f * d);
            canvas.drawRoundRect(left, top, left + width, top + height, 13f * d, 13f * d, paint);
            paint.setStyle(Paint.Style.FILL);
            RpgCharacter character = profile == null ? null : profile.getCharacter();
            int level = character == null ? 1 : character.getLevel();
            paint.setColor(0xff252f2c);
            canvas.drawCircle(25f * d, 25f * d, 19f * d, paint);
            paint.setColor(0xffe6ece5);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTypeface(Typeface.create("sans-serif-bold", Typeface.NORMAL));
            paint.setTextSize(13f * d);
            canvas.drawText(String.valueOf(level), 25f * d, 29.5f * d, paint);

            float barLeft = 52f * d, barRight = width - 10f * d;
            float[] values = {
                character == null ? 100f : character.getCurrentHealth(),
                character == null ? 100f : character.getCurrentMana(),
                stamina
            };
            float[] maximums = {
                character == null ? 100f : character.maxHealth(),
                character == null ? 100f : character.maxMana(),
                100f
            };
            int[] colors = {0xffbd3d43, 0xff3396d2, 0xffd5a43a};
            String[] labels = {"HP", "MP", "STA"};
            for (int i = 0; i < values.length; i++) {
                float y = (12f + i * 23f) * d;
                float barHeight = 8f * d;
                paint.setColor(0xff303b37);
                canvas.drawRoundRect(barLeft, y, barRight, y + barHeight, 4f * d, 4f * d, paint);
                float ratio = maximums[i] <= 0f ? 0f
                    : Math.max(0f, Math.min(1f, values[i] / maximums[i]));
                paint.setColor(colors[i]);
                if (ratio > 0f) canvas.drawRoundRect(barLeft, y,
                    barLeft + (barRight - barLeft) * ratio, y + barHeight,
                    4f * d, 4f * d, paint);
                paint.setColor(0xfff0f3ef);
                paint.setTextAlign(Paint.Align.LEFT);
                paint.setTypeface(Typeface.create("sans-serif-bold", Typeface.NORMAL));
                paint.setTextSize(7f * d);
                canvas.drawText(labels[i], barLeft + 3f * d, y + 6.5f * d, paint);
                paint.setTextAlign(Paint.Align.RIGHT);
                canvas.drawText(Math.round(values[i]) + "/" + Math.round(maximums[i]),
                    barRight - 3f * d, y + 6.5f * d, paint);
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
