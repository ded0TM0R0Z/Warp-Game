package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

import ru.epoch.magicworld.rpg.Equipment;
import ru.epoch.magicworld.rpg.Item;
import ru.epoch.magicworld.rpg.RpgProfile;

/** Compact character mannequin preview for the centered player sheet. */
public final class PlayerModelPreview extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RpgProfile profile;

    public PlayerModelPreview(Context context, RpgProfile profile) {
        super(context);
        this.profile = profile;
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        if (w <= 0f || h <= 0f) return;
        float unit = Math.min(w / 150f, h / 340f);
        canvas.save();
        canvas.translate((w - 150f * unit) * 0.5f, (h - 340f * unit) * 0.5f);
        canvas.scale(unit, unit);

        paint.setColor(0xff17251d);
        canvas.drawRoundRect(new RectF(2, 2, 148, 338), 12, 12, paint);
        paint.setColor(0xff293a2d);
        canvas.drawOval(new RectF(26, 298, 124, 326), paint);

        Equipment equipment = profile.getEquipment();
        Item armor = equipment.getArmor();
        Item weapon = equipment.getWeapon();
        int armorColor = armor == null ? 0xff586b50 : 0xff59616a;
        int trimColor = armor == null ? 0xff9aa67c : 0xffb6a36f;

        paint.setColor(0xffc99570);
        canvas.drawRoundRect(new RectF(65, 36, 85, 62), 8, 8, paint);
        canvas.drawCircle(75, 26, 18, paint);
        paint.setColor(0xff4b392f);
        canvas.drawArc(new RectF(56, 8, 94, 43), 180, 180, true, paint);

        paint.setColor(armorColor);
        canvas.drawRoundRect(new RectF(48, 62, 102, 166), 14, 14, paint);
        paint.setColor(trimColor);
        paint.setStrokeWidth(3);
        canvas.drawLine(75, 70, 75, 154, paint);
        canvas.drawLine(51, 104, 99, 104, paint);

        paint.setColor(0xffc99570);
        canvas.drawRoundRect(new RectF(29, 70, 48, 153), 9, 9, paint);
        canvas.drawRoundRect(new RectF(102, 70, 121, 153), 9, 9, paint);
        canvas.drawCircle(38, 158, 9, paint);
        canvas.drawCircle(112, 158, 9, paint);

        paint.setColor(armorColor);
        canvas.drawRoundRect(new RectF(50, 160, 73, 276), 8, 8, paint);
        canvas.drawRoundRect(new RectF(77, 160, 100, 276), 8, 8, paint);
        paint.setColor(0xff302e29);
        canvas.drawRoundRect(new RectF(47, 270, 75, 302), 7, 7, paint);
        canvas.drawRoundRect(new RectF(75, 270, 103, 302), 7, 7, paint);
        paint.setColor(trimColor);
        canvas.drawLine(61, 170, 61, 264, paint);
        canvas.drawLine(89, 170, 89, 264, paint);

        if (weapon != null) {
            paint.setColor(0xffaeb8bf);
            paint.setStrokeWidth(5);
            canvas.drawLine(117, 160, 128, 84, paint);
            paint.setColor(0xff8a6944);
            canvas.drawLine(110, 161, 124, 164, paint);
            paint.setColor(0xffd5c18b);
            canvas.drawLine(118, 148, 132, 151, paint);
        } else {
            paint.setColor(0xffd8ad89);
            canvas.drawRoundRect(new RectF(105, 154, 119, 170), 6, 6, paint);
        }

        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(10);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(0xffd7e2d0);
        canvas.drawText("ПЕРСОНАЖ", 75, 321, paint);
        canvas.restore();
    }
}
