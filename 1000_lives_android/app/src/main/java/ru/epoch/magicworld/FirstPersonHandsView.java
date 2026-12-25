package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import ru.epoch.magicworld.rpg.RpgProfile;

/** Two simple low-poly forearms anchored to the lower corners of the first-person view. */
public final class FirstPersonHandsView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private long actionUntilMs;

    public FirstPersonHandsView(Context context, RpgProfile ignoredProfile) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
    }

    public void playAction() {
        actionUntilMs = android.os.SystemClock.elapsedRealtime() + 140L;
        invalidate();
        postInvalidateDelayed(145L);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float density = getResources().getDisplayMetrics().density;
        float kick = android.os.SystemClock.elapsedRealtime() < actionUntilMs ? 7f * density : 0f;
        drawRod(canvas, w, h, false, kick, density);
        drawRod(canvas, w, h, true, kick, density);
    }

    private void drawRod(Canvas canvas, float w, float h, boolean right, float kick, float density) {
        float startX = right ? w * 0.99f : w * 0.01f;
        float startY = h * 1.04f;
        float endX = right ? w * 0.78f : w * 0.22f;
        float endY = h * 0.84f + kick;
        float dx = endX - startX, dy = endY - startY;
        float len = (float)Math.sqrt(dx * dx + dy * dy);
        float nx = -dy / Math.max(1f, len), ny = dx / Math.max(1f, len);
        float thick = Math.max(8f * density, Math.min(17f * density, w * 0.016f));
        path.reset();
        path.moveTo(startX + nx * thick, startY + ny * thick);
        path.lineTo(startX - nx * thick, startY - ny * thick);
        path.lineTo(endX - nx * thick * 0.72f, endY - ny * thick * 0.72f);
        path.lineTo(endX + nx * thick * 0.72f, endY + ny * thick * 0.72f);
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff3d4d3d);
        canvas.drawPath(path, paint);
        path.reset();
        path.moveTo(startX + nx * thick, startY + ny * thick);
        path.lineTo(startX - nx * thick, startY - ny * thick);
        path.lineTo(endX - nx * thick * 0.72f, endY - ny * thick * 0.72f);
        path.lineTo(endX, endY);
        path.close();
        paint.setColor(0xff66765a);
        canvas.drawPath(path, paint);
        paint.setColor(0xff202c23);
        paint.setStrokeWidth(Math.max(1f, density));
        canvas.drawLine(startX, startY, endX, endY, paint);
    }
}
