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
    private int activePointerId = -1;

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
                activePointerId = event.getPointerId(0);
                updatePosition(event, 0);
                return true;
            case MotionEvent.ACTION_MOVE:
                int index = event.findPointerIndex(activePointerId);
                if (index >= 0) updatePosition(event, index);
                else resetJoystick();
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerId(event.getActionIndex()) == activePointerId) {
                    resetJoystick();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                resetJoystick();
                return true;
            default:
                return true;
        }
    }

    private void updatePosition(MotionEvent event, int index) {
        pressed = true;
        float dx = event.getX(index) - centerX;
        float dy = event.getY(index) - centerY;
        float safeRadius = Math.max(1f, radius);
        float length = (float)Math.sqrt(dx * dx + dy * dy);
        if (length > safeRadius) {
            float scale = safeRadius / length;
            dx *= scale;
            dy *= scale;
        }
        knobX = centerX + dx;
        knobY = centerY + dy;
        if (listener != null) {
            listener.onMove(clamp(-dy / safeRadius), clamp(dx / safeRadius));
        }
        invalidate();
    }

    private void resetJoystick() {
        activePointerId = -1;
        pressed = false;
        knobX = centerX;
        knobY = centerY;
        if (listener != null) listener.onMove(0f, 0f);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        resetJoystick();
        super.onDetachedFromWindow();
    }

    private static float clamp(float value) {
        return Math.max(-1f, Math.min(1f, value));
    }
}
