package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** Compact floating joystick for first-person movement. */
public final class VirtualJoystickView extends View {
    public interface Listener {
        void onMove(float forward, float strafe);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Listener listener;
    private float centerX;
    private float centerY;
    private float knobX;
    private float knobY;
    private float radius;
    private int activePointerId = MotionEvent.INVALID_POINTER_ID;
    private boolean pressed;

    public VirtualJoystickView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        setContentDescription("Джойстик движения");
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        centerX = w * 0.5f;
        centerY = h * 0.5f;
        radius = Math.max(1f, Math.min(w, h) * 0.39f);
        knobX = centerX;
        knobY = centerY;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x55202b24);
        canvas.drawCircle(centerX, centerY, radius + 8f * density, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f * density);
        paint.setColor(0x997d927d);
        canvas.drawCircle(centerX, centerY, radius + 8f * density, paint);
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
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            activePointerId = event.getPointerId(0);
            pressed = true;
            updateFrom(event.getX(0), event.getY(0));
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && activePointerId != MotionEvent.INVALID_POINTER_ID) {
            int index = event.findPointerIndex(activePointerId);
            if (index >= 0) updateFrom(event.getX(index), event.getY(index));
            return true;
        }
        if (action == MotionEvent.ACTION_POINTER_UP
                && event.getPointerId(event.getActionIndex()) == activePointerId) {
            reset();
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            reset();
            return true;
        }
        return true;
    }

    private void updateFrom(float x, float y) {
        float dx = x - centerX;
        float dy = y - centerY;
        float length = (float)Math.sqrt(dx * dx + dy * dy);
        if (length > radius && length > 0f) {
            float scale = radius / length;
            dx *= scale;
            dy *= scale;
        }
        knobX = centerX + dx;
        knobY = centerY + dy;
        if (listener != null) listener.onMove(clamp(-dy / radius), clamp(dx / radius));
        invalidate();
    }

    public void reset() {
        activePointerId = MotionEvent.INVALID_POINTER_ID;
        pressed = false;
        knobX = centerX;
        knobY = centerY;
        if (listener != null) listener.onMove(0f, 0f);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        reset();
        super.onDetachedFromWindow();
    }

    private static float clamp(float value) {
        return Math.max(-1f, Math.min(1f, value));
    }
}
