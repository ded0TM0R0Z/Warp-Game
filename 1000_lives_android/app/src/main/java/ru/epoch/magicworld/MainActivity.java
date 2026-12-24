package ru.epoch.magicworld;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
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
    private Button speedButton;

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
        FrameLayout.LayoutParams statsParams = new FrameLayout.LayoutParams(
            dp(270), dp(72), Gravity.TOP | Gravity.START
        );
        statsParams.setMargins(dp(14), dp(14), dp(8), dp(8));
        root.addView(statsView, statsParams);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        pauseButton = makeButton("Пауза");
        speedButton = makeButton("Скорость x1");
        controls.addView(pauseButton, new LinearLayout.LayoutParams(dp(96), dp(44)));
        LinearLayout.LayoutParams speedParams = new LinearLayout.LayoutParams(dp(118), dp(44));
        speedParams.leftMargin = dp(8);
        controls.addView(speedButton, speedParams);

        FrameLayout.LayoutParams controlsParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, dp(48), Gravity.TOP | Gravity.END
        );
        controlsParams.setMargins(dp(8), dp(14), dp(14), dp(8));
        root.addView(controls, controlsParams);

        hintView = panelText("1 палец — перемещение  •  2 пальца — вращение и масштаб", 11, 10);
        FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(
            dp(370), dp(42), Gravity.TOP | Gravity.CENTER_HORIZONTAL
        );
        hintParams.setMargins(dp(8), dp(14), dp(8), dp(8));
        root.addView(hintView, hintParams);

        eventView = panelText("ЛЕТОПИСЬ\nСто жителей начинают жизнь в нетронутом мире.", 12, 12);
        FrameLayout.LayoutParams eventParams = new FrameLayout.LayoutParams(
            dp(300), dp(82), Gravity.BOTTOM | Gravity.START
        );
        eventParams.setMargins(dp(14), dp(8), dp(8), dp(14));
        root.addView(eventView, eventParams);

        selectedView = panelText("НАБЛЮДЕНИЕ\nКоснись жителя, чтобы открыть профиль и его потребности.", 12, 10);
        FrameLayout.LayoutParams selectedParams = new FrameLayout.LayoutParams(
            dp(290), dp(154), Gravity.BOTTOM | Gravity.END
        );
        selectedParams.setMargins(dp(8), dp(8), dp(14), dp(14));
        root.addView(selectedView, selectedParams);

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

    @Override
    public void onWorldChanged(long day, int population, String event, String selected) {
        runOnUiThread(() -> {
            if (statsView != null) {
                statsView.setText("1000 ЖИЗНЕЙ\nДень " + day + "  •  Население: " + population);
            }
            if (eventView != null && event != null && !event.isEmpty()) {
                eventView.setText("ЛЕТОПИСЬ\n" + event);
            }
            if (selectedView != null && selected != null) {
                selectedView.setText(selected);
            }
            if (pauseButton != null && world != null) {
                pauseButton.setText(world.isPaused() ? "Продолжить" : "Пауза");
                speedButton.setText("Скорость x" + world.getSpeed());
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
