package ru.epoch.magicworld;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity implements WorldView.Listener {
    private WorldView world;
    private TextView selectedView;
    private Button pauseButton;
    private Button speedButton;
    private Button zoomOutButton;
    private Button zoomInButton;
    private TextView zoomLabel;
    private Button selectedToggle;
    private Button infoButton;
    private Button worldMenuButton;
    private boolean profileWasSelected = false;
    private int selectedResidentId = -1;
    private String latestEvent = "Сто жителей начинают жизнь в нетронутом мире.";
    private long currentDay = 1L;
    private int currentPopulation = 100;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyImmersiveMode();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(13, 19, 25));

        world = new WorldView(this);
        world.setListener(this);
        root.addView(world, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        pauseButton = makeButton("Пауза");
        speedButton = makeButton("×1");
        zoomOutButton = makeButton("−");
        zoomInButton = makeButton("+");
        zoomOutButton.setTextSize(18);
        zoomInButton.setTextSize(18);
        zoomLabel = new TextView(this);
        zoomLabel.setText("100%");
        zoomLabel.setTextColor(Color.WHITE);
        zoomLabel.setTextSize(11);
        zoomLabel.setGravity(Gravity.CENTER);
        zoomLabel.setMinWidth(dp(42));
        controls.addView(pauseButton, new LinearLayout.LayoutParams(dp(72), dp(40)));
        LinearLayout.LayoutParams speedParams = new LinearLayout.LayoutParams(dp(58), dp(40));
        speedParams.leftMargin = dp(5);
        controls.addView(speedButton, speedParams);
        LinearLayout.LayoutParams zoomOutParams = new LinearLayout.LayoutParams(dp(36), dp(40));
        zoomOutParams.leftMargin = dp(5);
        controls.addView(zoomOutButton, zoomOutParams);
        LinearLayout.LayoutParams zoomInParams = new LinearLayout.LayoutParams(dp(36), dp(40));
        zoomInParams.leftMargin = dp(3);
        controls.addView(zoomInButton, zoomInParams);
        LinearLayout.LayoutParams zoomLabelParams = new LinearLayout.LayoutParams(dp(42), dp(40));
        zoomLabelParams.leftMargin = dp(2);
        controls.addView(zoomLabel, zoomLabelParams);
        FrameLayout.LayoutParams controlsParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, dp(42), Gravity.TOP | Gravity.END
        );
        controlsParams.setMargins(0, dp(10), dp(9), 0);
        root.addView(controls, controlsParams);

        selectedView = panelText("НАБЛЮДЕНИЕ\nКоснись жителя, чтобы открыть его профиль.", 12);
        LinearLayout selectedContent = new LinearLayout(this);
        selectedContent.setOrientation(LinearLayout.VERTICAL);
        selectedContent.addView(selectedView, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(100)));
        infoButton = makeButton("Информация и инвентарь");
        infoButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        infoParams.topMargin = dp(4);
        selectedContent.addView(infoButton, infoParams);
        FrameLayout selectedPanel = collapsiblePanel(selectedContent, "ЖИТЕЛЬ", 190, true);
        FrameLayout.LayoutParams selectedParams = new FrameLayout.LayoutParams(
            dp(190), dp(40), Gravity.BOTTOM | Gravity.END
        );
        selectedParams.setMargins(0, 0, dp(9), dp(10));
        root.addView(selectedPanel, selectedParams);
        selectedToggle = (Button)selectedPanel.getTag();

        worldMenuButton = makeButton("≡");
        worldMenuButton.setTextSize(22);
        worldMenuButton.setPadding(0, 0, 0, 0);
        GradientDrawable floating = new GradientDrawable();
        floating.setShape(GradientDrawable.OVAL);
        floating.setColor(Color.rgb(37, 57, 69));
        floating.setStroke(dp(1), Color.rgb(115, 145, 159));
        worldMenuButton.setBackground(floating);
        FrameLayout.LayoutParams menuParams = new FrameLayout.LayoutParams(
            dp(48), dp(48), Gravity.BOTTOM | Gravity.START
        );
        menuParams.setMargins(dp(10), 0, 0, dp(12));
        root.addView(worldMenuButton, menuParams);

        pauseButton.setOnClickListener(v -> {
            world.togglePause();
            pauseButton.setText(world.isPaused() ? "Продолжить" : "Пауза");
        });
        speedButton.setOnClickListener(v -> {
            world.cycleSpeed();
            speedButton.setText("×" + world.getSpeed());
        });
        zoomOutButton.setOnClickListener(v -> {
            world.zoomOut();
            zoomLabel.setText(world.getZoomPercent() + "%");
        });
        zoomInButton.setOnClickListener(v -> {
            world.zoomIn();
            zoomLabel.setText(world.getZoomPercent() + "%");
        });
        worldMenuButton.setOnClickListener(v -> showWorldMenu());
        infoButton.setOnClickListener(v -> showResidentInfo(selectedResidentId));

        setContentView(root);
    }

    private void applyImmersiveMode() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN |
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        );
    }

    private FrameLayout collapsiblePanel(View content, String title, int expandedHeight, boolean collapsed) {
        FrameLayout panel = new FrameLayout(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        panel.addView(column, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ));
        Button toggle = makeButton((collapsed ? "+  " : "−  ") + title);
        toggle.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        toggle.setTextSize(10);
        column.addView(toggle, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(38)
        ));
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(Math.max(42, expandedHeight - 42))
        );
        bodyParams.topMargin = dp(3);
        column.addView(content, bodyParams);
        content.setVisibility(collapsed ? View.GONE : View.VISIBLE);
        panel.setTag(toggle);
        toggle.setOnClickListener(v -> {
            boolean open = content.getVisibility() != View.VISIBLE;
            content.setVisibility(open ? View.VISIBLE : View.GONE);
            toggle.setText((open ? "−  " : "+  ") + title);
            ViewGroup.LayoutParams params = panel.getLayoutParams();
            if (params != null) {
                params.height = dp(open ? expandedHeight : 40);
                panel.setLayoutParams(params);
            }
        });
        return panel;
    }

    private TextView panelText(String text, int bodySize) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.rgb(232, 238, 242));
        view.setTextSize(bodySize);
        view.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        view.setLineSpacing(dp(3), 1f);
        view.setPadding(dp(12), dp(7), dp(12), dp(7));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setBackground(panelBackground());
        return view;
    }

    private Button makeButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(Color.WHITE);
        button.setTextSize(12);
        button.setAllCaps(false);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        button.setPadding(dp(5), 0, dp(5), 0);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setBackground(buttonBackground());
        return button;
    }

    private GradientDrawable panelBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(238, 22, 32, 40));
        bg.setCornerRadius(dp(13));
        bg.setStroke(dp(1), Color.rgb(57, 72, 82));
        return bg;
    }

    private GradientDrawable buttonBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(51, 72, 87));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.rgb(92, 116, 130));
        return bg;
    }

    private TextView sectionTitle(String text) {
        TextView title = panelText(text, 13);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextColor(Color.rgb(225, 190, 122));
        return title;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showWorldMenu() {
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(14), dp(8), dp(14), dp(8));

        TextView summary = panelText(
            "День " + currentDay + "  •  Население " + currentPopulation, 13);
        menu.addView(summary, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        addMenuButton(menu, "Ресурсы мира", this::showWorldResources);
        addMenuButton(menu, "Жители мира", this::showResidents);
        addMenuButton(menu, "Летопись мира", this::showChronicle);
        addMenuButton(menu, "Состояние мира", this::showWorldStatus);

        new AlertDialog.Builder(this)
            .setTitle("Мир")
            .setView(menu)
            .setNegativeButton("Закрыть", null)
            .show();
    }

    private void addMenuButton(LinearLayout menu, String title, Runnable action) {
        Button button = makeButton(title);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        params.topMargin = dp(7);
        menu.addView(button, params);
        button.setOnClickListener(v -> action.run());
    }

    private void showWorldResources() {
        world.requestInventoryData((residentLabels, residentIds, resourceSummary) -> runOnUiThread(() -> {
            if (isFinishing()) return;
            new AlertDialog.Builder(this)
                .setTitle("Ресурсы мира")
                .setMessage(resourceSummary)
                .setPositiveButton("Закрыть", null)
                .show();
        }));
    }

    private void showResidents() {
        world.requestInventoryData((residentLabels, residentIds, resourceSummary) -> runOnUiThread(() -> {
            if (isFinishing()) return;
            new AlertDialog.Builder(this)
                .setTitle("Жители мира")
                .setItems(residentLabels, (dialog, index) -> world.selectResident(residentIds[index]))
                .setNegativeButton("Закрыть", null)
                .show();
        }));
    }

    private void showChronicle() {
        new AlertDialog.Builder(this)
            .setTitle("Летопись мира")
            .setMessage(latestEvent)
            .setPositiveButton("Закрыть", null)
            .show();
    }

    private void showWorldStatus() {
        world.requestInventoryData((residentLabels, residentIds, resourceSummary) -> runOnUiThread(() -> {
            String message = "День: " + currentDay +
                "\nЖителей: " + currentPopulation +
                "\nСкорость симуляции: ×" + world.getSpeed() +
                "\nСостояние: " + (world.isPaused() ? "Пауза" : "Мир живёт") +
                "\n\n" + resourceSummary;
            new AlertDialog.Builder(this)
                .setTitle("Состояние мира")
                .setMessage(message)
                .setPositiveButton("Закрыть", null)
                .show();
        }));
    }

    private void showResidentInfo(int residentId) {
        if (residentId < 0 || isFinishing()) return;
        world.requestResidentProfile(residentId, (heading, characteristics, inventorySlots) ->
            runOnUiThread(() -> {
                if (isFinishing()) return;

                LinearLayout content = new LinearLayout(this);
                content.setOrientation(LinearLayout.HORIZONTAL);
                content.setPadding(dp(7), dp(5), dp(7), dp(5));

                LinearLayout statsColumn = new LinearLayout(this);
                statsColumn.setOrientation(LinearLayout.VERTICAL);
                TextView statsTitle = sectionTitle("ХАРАКТЕРИСТИКИ");
                statsColumn.addView(statsTitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
                ScrollView statsScroll = new ScrollView(this);
                LinearLayout stats = new LinearLayout(this);
                stats.setOrientation(LinearLayout.VERTICAL);
                for (String line : characteristics) {
                    TextView value = panelText(line, 12);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(36));
                    p.topMargin = dp(3);
                    stats.addView(value, p);
                }
                statsScroll.addView(stats);
                statsColumn.addView(statsScroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(270)));

                LinearLayout inventoryColumn = new LinearLayout(this);
                inventoryColumn.setOrientation(LinearLayout.VERTICAL);
                TextView inventoryTitle = sectionTitle("ИНВЕНТАРЬ");
                inventoryColumn.addView(inventoryTitle, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
                GridLayout grid = new GridLayout(this);
                grid.setColumnCount(2);
                for (int i = 0; i < inventorySlots.length; i++) {
                    TextView slot = panelText(inventorySlots[i], 11);
                    slot.setGravity(Gravity.CENTER);
                    slot.setPadding(dp(3), dp(4), dp(3), dp(4));
                    slot.setBackground(slotBackground());
                    GridLayout.LayoutParams p = new GridLayout.LayoutParams();
                    p.width = 0;
                    p.height = dp(74);
                    p.columnSpec = GridLayout.spec(i % 2, 1f);
                    p.rowSpec = GridLayout.spec(i / 2);
                    p.setMargins(dp(2), dp(2), dp(2), dp(2));
                    grid.addView(slot, p);
                }
                inventoryColumn.addView(grid, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                content.addView(statsColumn, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                View separator = new View(this);
                separator.setBackgroundColor(Color.rgb(70, 88, 98));
                LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(dp(1),
                    ViewGroup.LayoutParams.MATCH_PARENT);
                separatorParams.setMargins(dp(5), dp(2), dp(5), dp(2));
                content.addView(separator, separatorParams);
                content.addView(inventoryColumn, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                new AlertDialog.Builder(this)
                    .setTitle(heading)
                    .setView(content)
                    .setPositiveButton("Закрыть", null)
                    .show();
            }));
    }

    private GradientDrawable slotBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(27, 40, 49));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.rgb(78, 99, 110));
        return bg;
    }

    @Override
    public void onWorldChanged(long day, int population, String event, String selected) {
        runOnUiThread(() -> {
            currentDay = day;
            currentPopulation = population;
            if (event != null && !event.isEmpty()) latestEvent = event;
            if (selectedView != null && selected != null) {
                selectedView.setText(selected);
                boolean hasProfile = selected.startsWith("ЖИТЕЛЬ #");
                selectedResidentId = hasProfile && world != null ? world.getSelectedResidentId() : -1;
                infoButton.setVisibility(hasProfile ? View.VISIBLE : View.GONE);
                if (hasProfile && !profileWasSelected && selectedToggle != null) {
                    selectedToggle.performClick();
                }
                profileWasSelected = hasProfile;
            }
            if (pauseButton != null && world != null) {
                pauseButton.setText(world.isPaused() ? "Продолжить" : "Пауза");
                speedButton.setText("×" + world.getSpeed());
                zoomLabel.setText(world.getZoomPercent() + "%");
            }
        });
    }

    @Override
    protected void onPause() {
        if (world != null) {
            world.saveWorld();
            world.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (world != null) {
            world.onResume();
            applyImmersiveMode();
        }
    }
}
