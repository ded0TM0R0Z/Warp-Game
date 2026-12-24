package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Lightweight first-person arms overlay; empty hands remain visible without equipment. */
public final class FirstPersonHandsView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean actionPose;
    private long actionToken;

    public FirstPersonHandsView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    public void playAction() {
        actionPose = true;
        long token = ++actionToken;
        invalidate();
        postDelayed(() -> {
            if (token == actionToken) {
                actionPose = false;
                invalidate();
            }
        }, 190L);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float unit = Math.min(w / 420f, h / 780f);
        canvas.save();
        canvas.scale(unit, unit);
        if (actionPose) canvas.translate(0f, -16f);
        float width = w / unit;
        float height = h / unit;

        drawSleeve(canvas, width, height, false);
        drawSleeve(canvas, width, height, true);
        drawHand(canvas, width * 0.355f, height * 0.875f, false);
        drawHand(canvas, width * 0.645f, height * 0.875f, true);
        canvas.restore();
    }

    private void drawSleeve(Canvas canvas, float w, float h, boolean right) {
        float mirror = right ? -1f : 1f;
        float origin = right ? w : 0f;
        path.reset();
        path.moveTo(origin, h + 8f);
        path.lineTo(origin + mirror * w * 0.155f, h + 8f);
        path.lineTo(origin + mirror * w * 0.305f, h * 0.805f);
        path.lineTo(origin + mirror * w * 0.365f, h * 0.865f);
        path.lineTo(origin + mirror * w * 0.285f, h + 8f);
        path.close();
        paint.setShader(new LinearGradient(0f, h * 0.80f, 0f, h,
            new int[]{0xff52664d, 0xff26372b, 0xff18231d}, null, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(path, paint);
        paint.setShader(null);

        float cuffX = right ? w - w * 0.285f : w * 0.285f;
        RectF cuff = new RectF(cuffX - 18f, h * 0.858f, cuffX + 18f, h * 0.895f);
        paint.setColor(0xff26372b);
        canvas.drawRoundRect(cuff, 7f, 7f, paint);
        paint.setColor(0xff71836a);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        canvas.drawRoundRect(cuff, 7f, 7f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void drawHand(Canvas canvas, float cx, float cy, boolean right) {
        canvas.save();
        canvas.translate(cx, cy);
        if (right) canvas.scale(-1f, 1f);

        paint.setShader(new LinearGradient(-13f, -20f, 16f, 30f,
            new int[]{0xffe0b28c, 0xffbd8965, 0xff98694e}, null, Shader.TileMode.CLAMP));
        RectF palm = new RectF(-17f, -20f, 18f, 23f);
        canvas.drawRoundRect(palm, 12f, 12f, paint);
        paint.setShader(null);

        paint.setColor(0xffc99570);
        canvas.drawRoundRect(new RectF(-20f, -25f, -8f, 3f), 6f, 6f, paint);
        canvas.drawRoundRect(new RectF(-8f, -31f, 3f, 1f), 6f, 6f, paint);
        canvas.drawRoundRect(new RectF(3f, -29f, 14f, 2f), 6f, 6f, paint);
        canvas.drawRoundRect(new RectF(13f, -23f, 22f, 6f), 5f, 5f, paint);
        paint.setColor(0xffa97758);
        canvas.drawRoundRect(new RectF(-17f, 14f, 18f, 25f), 6f, 6f, paint);
        paint.setColor(0xffe6bc98);
        paint.setStrokeWidth(1.4f);
        canvas.drawLine(-10f, -13f, -8f, -3f, paint);
        canvas.drawLine(1f, -16f, 2f, -4f, paint);
        canvas.drawLine(11f, -13f, 12f, -3f, paint);
        canvas.restore();
    }
}
