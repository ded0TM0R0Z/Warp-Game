package ru.epoch.magicworld;

import android.app.Activity;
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
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Map-only entry point with a real map-generation loading screen. */
public final class MainActivity extends Activity {
    private static final long MIN_LOADING_MS = 750L;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private TerrainMapView mapView;
    private LoadingOverlay loadingOverlay;
    private LinearLayout timeControlsDock;
    private LinearLayout timeSpeedPanel;
    private TextView[] timeSpeedOptions;
    private static final float[] TIME_SPEEDS = {0f, 0.5f, 1f, 2f, 4f, 8f};
    private static final String[] TIME_SPEED_LABELS = {
        "Пауза", "0,5×", "1×", "2×", "4×", "8×"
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
        root.setBackgroundColor(Color.rgb(13, 23, 19));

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
        addTimeControls();
        setContentView(root);
    }

    private void addTimeControls() {
        timeControlsDock = new LinearLayout(this);
        timeControlsDock.setOrientation(LinearLayout.HORIZONTAL);
        timeControlsDock.setGravity(Gravity.CENTER_VERTICAL);
        timeControlsDock.setVisibility(View.INVISIBLE);

        timeSpeedPanel = new LinearLayout(this);
        timeSpeedPanel.setOrientation(LinearLayout.VERTICAL);
        timeSpeedPanel.setPadding(dp(9), dp(9), dp(9), dp(7));
        timeSpeedPanel.setBackground(roundedBackground(0xee142019, 0xff48604b));
        timeSpeedPanel.setVisibility(View.GONE);
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(dp(116),
            LinearLayout.LayoutParams.WRAP_CONTENT);
        panelParams.rightMargin = dp(7);
        timeControlsDock.addView(timeSpeedPanel, panelParams);

        TextView heading = new TextView(this);
        heading.setText("СКОРОСТЬ ВРЕМЕНИ");
        heading.setTextColor(0xffc5d5c1);
        heading.setTextSize(10f);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, 0, 0, dp(7));
        timeSpeedPanel.addView(heading, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(25)));

        timeSpeedOptions = new TextView[TIME_SPEEDS.length];
        for (int i = 0; i < TIME_SPEEDS.length; i++) {
            final int option = i;
            TextView speed = new TextView(this);
            speed.setText(TIME_SPEED_LABELS[i]);
            speed.setTextSize(13f);
            speed.setGravity(Gravity.CENTER);
            speed.setMinHeight(dp(34));
            speed.setTextColor(0xffe6eee2);
            speed.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            speed.setBackground(roundedBackground(0xff203027, 0xff354b3c));
            speed.setOnClickListener(v -> {
                if (mapView != null) mapView.setTimeSpeed(TIME_SPEEDS[option]);
                updateTimeSpeedSelection(TIME_SPEEDS[option]);
            });
            LinearLayout.LayoutParams optionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(34));
            optionParams.bottomMargin = dp(5);
            timeSpeedPanel.addView(speed, optionParams);
            timeSpeedOptions[i] = speed;
        }

        TextView toggle = new TextView(this);
        toggle.setText("◷\nВРЕМЯ");
        toggle.setTextSize(11f);
        toggle.setGravity(Gravity.CENTER);
        toggle.setTextColor(0xffe7eee2);
        toggle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        toggle.setBackground(roundedBackground(0xee1b2a21, 0xff526b54));
        toggle.setContentDescription("Настройки скорости времени");
        timeControlsDock.addView(toggle, new LinearLayout.LayoutParams(dp(48), dp(58)));
        toggle.setOnClickListener(v -> toggleTimeSpeedPanel());

        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.END | Gravity.CENTER_VERTICAL);
        dockParams.rightMargin = dp(5);
        root.addView(timeControlsDock, dockParams);
        updateTimeSpeedSelection(1f);
    }

    private void toggleTimeSpeedPanel() {
        if (timeSpeedPanel == null) return;
        if (timeSpeedPanel.getVisibility() == View.VISIBLE) {
            timeSpeedPanel.animate().translationX(dp(14)).alpha(0f).setDuration(140L)
                .withEndAction(() -> timeSpeedPanel.setVisibility(View.GONE)).start();
        } else {
            timeSpeedPanel.setVisibility(View.VISIBLE);
            timeSpeedPanel.setTranslationX(dp(14));
            timeSpeedPanel.setAlpha(0f);
            timeSpeedPanel.animate().translationX(0f).alpha(1f).setDuration(170L).start();
        }
    }

    private void updateTimeSpeedSelection(float selectedSpeed) {
        if (timeSpeedOptions == null) return;
        for (int i = 0; i < timeSpeedOptions.length; i++) {
            boolean selected = Math.abs(TIME_SPEEDS[i] - selectedSpeed) < 0.001f;
            timeSpeedOptions[i].setBackground(roundedBackground(
                selected ? 0xff36533d : 0xff203027,
                selected ? 0xff8eae7a : 0xff354b3c));
            timeSpeedOptions[i].setTextColor(selected ? 0xffffffff : 0xffe0e9dd);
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
                    if (timeControlsDock != null) timeControlsDock.setVisibility(View.VISIBLE);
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
        if (mapView != null) mapView.onPause();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mapView != null) {
            mapView.onResume();
            applyImmersiveMode();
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
