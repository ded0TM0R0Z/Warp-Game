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
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity implements WorldView.Listener {
    private WorldView world;
    private TextView statsView;
    private TextView eventView;
    private TextView selectedView;
    private TextView hintView;
    private Button pauseButton;
    private Button inventoryButton;
    private Button speedButton;
    private Button statsToggle;
    private Button eventToggle;
    private Button selectedToggle;
    private boolean profileWasSelected = false;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN |
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        );

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(13, 19, 25));

        world = new WorldView(this);
        world.setListener(this);
        root.addView(world, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ));

        statsView = panelText("1000 ЖИЗНЕЙ\nДень 1  •  Население: 100", 15, 12);
        boolean compactUi = getResources().getDisplayMetrics().widthPixels /
            getResources().getDisplayMetrics().density < 450f;
        FrameLayout.LayoutParams statsParams = new FrameLayout.LayoutParams(
            dp(compactUi ? 122 : 164), dp(40), Gravity.TOP | Gravity.START
        );
        statsParams.setMargins(dp(9), dp(10), 0, 0);
        FrameLayout statsPanel = collapsiblePanel(statsView, "МИР", 110, true);
        root.addView(statsPanel, statsParams);
        statsToggle = (Button)statsPanel.getTag();

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        inventoryButton = makeButton("Инвентарь");
        pauseButton = makeButton("Пауза");
        speedButton = makeButton("Скорость ×1");
        int inventoryWidth = compactUi ? 76 : 88;
        int pauseWidth = compactUi ? 58 : 68;
        int speedWidth = compactUi ? 76 : 88;
        controls.addView(inventoryButton, new LinearLayout.LayoutParams(dp(inventoryWidth), dp(40)));
        LinearLayout.LayoutParams pauseParams = new LinearLayout.LayoutParams(dp(pauseWidth), dp(40));
        pauseParams.leftMargin = dp(4);
        controls.addView(pauseButton, pauseParams);
        LinearLayout.LayoutParams speedParams = new LinearLayout.LayoutParams(dp(speedWidth), dp(40));
        speedParams.leftMargin = dp(4);
        controls.addView(speedButton, speedParams);

        FrameLayout.LayoutParams controlsParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, dp(42), Gravity.TOP | Gravity.END
        );
        controlsParams.setMargins(0, dp(10), dp(9), 0);
        root.addView(controls, controlsParams);

        hintView = panelText("1 палец — перемещение  •  2 пальца — вращение и масштаб", 11, 10);
        FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(
            dp(370), dp(42), Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        hintParams.setMargins(dp(8), dp(14), dp(8), dp(8));
        hintView.setVisibility(View.GONE);

        eventView = panelText("ЛЕТОПИСЬ\nСто жителей начинают жизнь в нетронутом мире.", 12, 12);
        FrameLayout.LayoutParams eventParams = new FrameLayout.LayoutParams(
            dp(164), dp(40), Gravity.BOTTOM | Gravity.START
        );
        eventParams.setMargins(dp(9), 0, 0, dp(10));
        FrameLayout eventPanel = collapsiblePanel(eventView, "ЛЕТОПИСЬ", 136, true);
        root.addView(eventPanel, eventParams);
        eventToggle = (Button)eventPanel.getTag();

        selectedView = panelText("НАБЛЮДЕНИЕ\nКоснись жителя, чтобы открыть профиль и его потребности.", 12, 10);
        FrameLayout.LayoutParams selectedParams = new FrameLayout.LayoutParams(
            dp(176), dp(40), Gravity.BOTTOM | Gravity.END
        );
        selectedParams.setMargins(0, 0, dp(9), dp(10));
        FrameLayout selectedPanel = collapsiblePanel(selectedView, "НАБЛЮДЕНИЕ", 205, true);
        root.addView(selectedPanel, selectedParams);
        selectedToggle = (Button)selectedPanel.getTag();

        inventoryButton.setOnClickListener(v -> showInventoryMenu());
        pauseButton.setOnClickListener(v -> {
            world.togglePause();
            pauseButton.setText(world.isPaused() ? "Продолжить" : "Пауза");
        });
        speedButton.setOnClickListener(v -> {
            world.cycleSpeed();
            speedButton.setText("Скорость x" + world.getSpeed());
        });

        setContentView(root);
    }

    private FrameLayout collapsiblePanel(TextView content, String title, int expandedHeight, boolean collapsed) {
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
        content.setGravity(Gravity.TOP | Gravity.START);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(Math.max(42, expandedHeight - 40))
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

    private TextView panelText(String text, int titleSize, int bodySize) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.rgb(232, 238, 242));
        view.setTextSize(bodySize);
        view.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        view.setLineSpacing(dp(3), 1f);
        view.setPadding(dp(14), dp(10), dp(14), dp(10));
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
        bg.setColor(Color.argb(232, 22, 32, 40));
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

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showInventoryMenu() {
        world.requestInventoryData((residentLabels, residentIds, resourceSummary) -> runOnUiThread(() -> {
            if (isFinishing()) return;

            LinearLayout menu = new LinearLayout(this);
            menu.setOrientation(LinearLayout.VERTICAL);
            menu.setPadding(dp(18), dp(10), dp(18), dp(6));

            Button residentsButton = makeButton("Жители мира  (" + residentLabels.length + ")");
            Button resourcesButton = makeButton("Запасы ресурсов");
            menu.addView(residentsButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            LinearLayout.LayoutParams resourcesParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
            resourcesParams.topMargin = dp(8);
            menu.addView(resourcesButton, resourcesParams);

            AlertDialog inventoryDialog = new AlertDialog.Builder(this)
                .setTitle("Инвентарь")
                .setView(menu)
                .setNegativeButton("Закрыть", null)
                .create();

            residentsButton.setOnClickListener(v -> {
                inventoryDialog.dismiss();
                new AlertDialog.Builder(this)
                    .setTitle("Жители мира")
                    .setItems(residentLabels, (residentDialog, index) ->
                        world.selectResident(residentIds[index]))
                    .setNegativeButton("Закрыть", null)
                    .show();
            });

            resourcesButton.setOnClickListener(v -> {
                inventoryDialog.dismiss();
                new AlertDialog.Builder(this)
                    .setTitle("Запасы мира")
                    .setMessage(resourceSummary)
                    .setPositiveButton("Закрыть", null)
                    .show();
            });

            inventoryDialog.show();
        }));
    }

    @Override
    public void onWorldChanged(long day, int population, String event, String selected) {
        runOnUiThread(() -> {
            if (statsView != null) {
                statsView.setText("День " + day + "\nНаселение: " + population + " жителей");
            }
            if (eventView != null && event != null && !event.isEmpty()) {
                eventView.setText("ЛЕТОПИСЬ\n" + event);
            }
            if (selectedView != null && selected != null) {
                selectedView.setText(selected);
                boolean hasProfile = selected.startsWith("ЖИТЕЛЬ #");
                if (hasProfile && !profileWasSelected && selectedToggle != null) {
                    selectedToggle.performClick();
                }
                profileWasSelected = hasProfile;
            }
            if (pauseButton != null && world != null) {
                pauseButton.setText(world.isPaused() ? "Продолжить" : "Пауза");
                speedButton.setText("Скорость ×" + world.getSpeed());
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
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            );
        }
    }
}
