package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Fixed-base mobile joystick with normalized forward/strafe output. */
public final class VirtualJoystickView extends View {
    public interface MoveListener {
        void onMove(float forward, float strafe);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private MoveListener listener;
    private float centerX;
    private float centerY;
    private float knobX;
    private float knobY;
    private float radius;
    private boolean pressed;

    public VirtualJoystickView(Context context, MoveListener listener) {
        super(context);
        this.listener = listener;
        density = getResources().getDisplayMetrics().density;
        setClickable(true);
        setFocusable(false);
    }

    public void setMoveListener(MoveListener value) {
        listener = value;
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        centerX = width * 0.5f;
        centerY = height * 0.5f;
        radius = Math.max(1f, Math.min(width, height) * 0.38f);
        knobX = centerX;
        knobY = centerY;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float baseRadius = radius + 8f * density;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55202b24);
        canvas.drawCircle(centerX, centerY, baseRadius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * density);
        paint.setColor(0x997d927d);
        canvas.drawCircle(centerX, centerY, baseRadius, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(pressed ? 0xdd879b7a : 0xbb63775f);
        canvas.drawCircle(knobX, knobY, radius * 0.42f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * density);
        paint.setColor(0xffc1d0b4);
        canvas.drawCircle(knobX, knobY, radius * 0.42f, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                pressed = true;
                float dx = event.getX() - centerX;
                float dy = event.getY() - centerY;
                float length = (float)Math.sqrt(dx * dx + dy * dy);
                if (length > radius && length > 0f) {
                    float scale = radius / length;
                    dx *= scale;
                    dy *= scale;
                }
                knobX = centerX + dx;
                knobY = centerY + dy;
                if (listener != null) {
                    listener.onMove(clamp(-dy / radius), clamp(dx / radius));
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                pressed = false;
                knobX = centerX;
                knobY = centerY;
                if (listener != null) listener.onMove(0f, 0f);
                invalidate();
                return true;
            default:
                return true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (listener != null) listener.onMove(0f, 0f);
        super.onDetachedFromWindow();
    }

    private static float clamp(float value) {
        return Math.max(-1f, Math.min(1f, value));
    }
}
