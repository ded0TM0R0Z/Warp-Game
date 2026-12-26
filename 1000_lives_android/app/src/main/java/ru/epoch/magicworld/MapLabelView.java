package ru.epoch.magicworld;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** Non-intercepting overlay. The GL thread writes its own buffer, then publishes it. */
final class MapLabelView extends View {
    private static final int GOLD = 0xffffda8c, MINT = 0xff8ff8d8;
    private final float density = getResources().getDisplayMetrics().density;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private MapLabels pending = new MapLabels(), shown = new MapLabels();
    private boolean fresh;

    MapLabelView(Context context) {
        super(context);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
    }

    synchronized MapLabels publish(MapLabels frame) {
        MapLabels spare = pending;
        pending = frame;
        fresh = true;
        postInvalidateOnAnimation();
        return spare;
    }

    // Called by the map only after a short tap, never during a pinch or drag.
    MapLabels.Label hit(float x, float y) {
        if (!shown.firstPerson)
            for (int i=0; i<shown.count; i++)
                if (shown.get(i).contains(x/density,y/density)) return shown.get(i);
        return null;
    }

    @Override protected void onDraw(Canvas c) {
        synchronized (this) {
            if (fresh) {
                MapLabels old = shown;
                shown = pending;
                pending = old;
                fresh = false;
            }
        }
        c.save();
        c.scale(density, density);
        if (shown.firstPerson) {
            float x=getWidth()/(2*density), y=getHeight()/(2*density);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f);
            paint.setColor(0x90001818);
            c.drawCircle(x,y,3.5f,paint);
            paint.setStrokeWidth(1.2f);
            paint.setColor(0xfffcf6dc);
            c.drawCircle(x,y,3.5f,paint);
        }
        shown.startLayout();
        paint.setTextSize(10.5f);
        for (int i=0; i<shown.count; i++) {
            MapLabels.Label a=shown.get(i);
            float w=paint.measureText(a.text);
            if (a.detail!=null) w=Math.max(w,paint.measureText(a.detail));
            shown.place(a,w);
            boolean person=a.resident>=0;
            paint.setStrokeWidth(1);
            paint.setColor(person ? 0xbe8ff8d8 : 0xe6ffda8c);
            if (a.placed) c.drawLine(a.x,a.y,(a.left+a.right)/2,(a.top+a.bottom)/2,paint);
            if (person) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2);
                paint.setColor(0xef082d2b);
                c.drawCircle(a.x,a.y,4,paint);
                paint.setStrokeWidth(1.25f);
                paint.setColor(MINT);
                c.drawCircle(a.x,a.y,4,paint);
            }
        }
        for (int i=0; i<shown.count; i++) {
            MapLabels.Label a=shown.get(i);
            if (!a.placed) continue;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(a.resident>=0 ? 0xee092e2c : 0xf129281c);
            c.drawRoundRect(a.left,a.top,a.right,a.bottom,5,5,paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(.75f);
            paint.setColor(a.resident>=0 ? 0xbe60c8ac : 0xd8d0aa61);
            c.drawRoundRect(a.left,a.top,a.right,a.bottom,5,5,paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(a.resident>=0 ? MINT : GOLD);
            c.drawText(a.text,(a.left+a.right)/2,a.top+12,paint);
            if (a.detail!=null) c.drawText(a.detail,(a.left+a.right)/2,a.top+26,paint);
        }
        c.restore();
    }
}
