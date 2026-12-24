package ru.epoch.magicworld;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import java.util.Random;

/** Painted base map; live 3D residents, trees and resources are drawn over it. */
final class WorldMapTexture {
    private static final int W=1024,H=576;
    private WorldMapTexture() { }

    static Bitmap create(int width,int height) {
        Bitmap bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);
        canvas.save(); canvas.scale(width/(float)W,height/(float)H);
        Random random=new Random(193721L);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawColor(0xff91aa65);
        for(int i=0;i<1900;i++) {
            float x=random.nextFloat()*W,y=random.nextFloat()*H;
            p.setColor(i%3==0?0x2785a054:i%3==1?0x22b3c374:0x226c8b4d);
            p.setStrokeWidth(0.7f+random.nextFloat()*1.3f);
            canvas.drawLine(x,y,x+2f+random.nextFloat()*4f,y-1f+random.nextFloat()*2f,p);
        }
        for(float[] e:WorldMapLayout.FOREST_PATCHES) {
            p.setColor(0x33728b4f);
            canvas.drawOval(new RectF(e[0]-e[2],e[1]-e[3],e[0]+e[2],e[1]+e[3]),p);
            p.setColor(0x28617b48);
            canvas.drawOval(new RectF(e[0]-e[2]*0.79f,e[1]-e[3]*0.72f,e[0]+e[2]*0.79f,e[1]+e[3]*0.72f),p);
        }
        for(float[] e:WorldMapLayout.SWAMP_PATCHES) {
            p.setColor(0x3e5b7046);
            canvas.drawOval(new RectF(e[0]-e[2],e[1]-e[3],e[0]+e[2],e[1]+e[3]),p);
            p.setColor(0x337e9360);
            for(int i=0;i<18;i++) {
                float x=e[0]+(random.nextFloat()*2f-1f)*e[2]*0.75f;
                float y=e[1]+(random.nextFloat()*2f-1f)*e[3]*0.75f;
                canvas.drawOval(new RectF(x,y,x+8f,y+2.5f),p);
            }
        }
        drawMountains(canvas,p,random);
        drawWaterways(canvas,p);
        for(float[] e:WorldMapLayout.BERRY_PATCHES) {
            p.setColor(0x385b7546);
            canvas.drawOval(new RectF(e[0]-e[2],e[1]-e[3],e[0]+e[2],e[1]+e[3]),p);
            for(int i=0;i<13;i++) {
                float x=e[0]+(random.nextFloat()*2f-1f)*e[2]*0.72f;
                float y=e[1]+(random.nextFloat()*2f-1f)*e[3]*0.72f;
                p.setColor(0x997d3c50); canvas.drawCircle(x,y,2f,p);
                p.setColor(0x99736c9d); canvas.drawCircle(x+4f,y+3f,1.7f,p);
            }
        }
        p.setColor(0xffc7b27c);
        canvas.drawOval(new RectF(468f,310f,493f,321f),p);
        canvas.drawOval(new RectF(564f,370f,589f,381f),p);
        canvas.drawOval(new RectF(358f,442f,385f,454f),p);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1f);
        for(int i=0;i<230;i++) {
            float x=random.nextFloat()*W,y=random.nextFloat()*H;
            if(WorldMapLayout.isWaterPixel(x,y)) continue;
            p.setColor(0x3c617b4e);
            canvas.drawLine(x,y,x+2.5f,y-1.1f,p);
        }
        p.setStyle(Paint.Style.FILL); canvas.restore();
        return bitmap;
    }

    private static void drawWaterways(Canvas c,Paint p) {
        // Use the same coordinates as the simulation's water collision and bank points.
        for(float[][] line:WorldMapLayout.RIVER_LINES) {
            if(line.length<2)continue;
            Path path=new Path();
            path.moveTo(line[0][0],line[0][1]);
            for(int i=1;i<line.length;i++)path.lineTo(line[i][0],line[i][1]);
            river(c,p,path);
        }
        for(float[] lake:WorldMapLayout.LAKES)lake(c,p,lake);
    }
    private static void river(Canvas c,Paint p,Path path) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(0xff8a7654); p.setStrokeWidth(31f); c.drawPath(path,p);
        p.setColor(0xffc4ae7b); p.setStrokeWidth(25f); c.drawPath(path,p);
        p.setColor(0xff4b8caf); p.setStrokeWidth(18f); c.drawPath(path,p);
        p.setColor(0x887db7cb); p.setStrokeWidth(1.7f); c.drawPath(path,p);
        p.setStyle(Paint.Style.FILL);
    }
    private static void lake(Canvas c,Paint p,float[] e) {
        float x=e[0],y=e[1],rx=e[2],ry=e[3];
        p.setStyle(Paint.Style.FILL); p.setColor(0xff887553);
        c.drawOval(new RectF(x-rx-5f,y-ry-5f,x+rx+5f,y+ry+5f),p);
        p.setColor(0xffc7b17f); c.drawOval(new RectF(x-rx,y-ry,x+rx,y+ry),p);
        p.setColor(0xff4c8fb0); c.drawOval(new RectF(x-rx+6f,y-ry+5f,x+rx-6f,y+ry-5f),p);
        p.setStyle(Paint.Style.STROKE); p.setColor(0x557ec1d2); p.setStrokeWidth(2f);
        c.drawOval(new RectF(x-rx+14f,y-ry+12f,x+rx-17f,y+ry-13f),p);
        p.setStyle(Paint.Style.FILL);
    }
    private static void drawMountains(Canvas c,Paint p,Random random) {
        p.setStyle(Paint.Style.FILL);
        Path north=polygon(new float[][]{
            {700f,-8f},{1028f,-8f},{1028f,236f},{978f,252f},{936f,230f},
            {886f,204f},{842f,178f},{806f,140f},{768f,104f},{735f,60f}
        });
        p.setColor(0xff736b5e); c.drawPath(north,p);
        p.setColor(0xff9a907d);
        c.drawPath(polygon(new float[][]{{735f,0f},{900f,0f},{840f,90f},{800f,126f}}),p);
        p.setColor(0xff5d625f);
        c.drawPath(polygon(new float[][]{{860f,0f},{1028f,0f},{1028f,116f},{966f,91f}}),p);
        for(int i=0;i<11;i++) {
            float x=742f+i*27f,y=18f+(i%3)*26f;
            Path peak=new Path(); peak.moveTo(x-25f,y+72f);
            peak.lineTo(x+2f,y-12f-random.nextFloat()*16f);
            peak.lineTo(x+35f,y+72f); peak.close();
            p.setColor(i%2==0?0xffaaa696:0xffc2baa7); c.drawPath(peak,p);
            p.setColor(0xff666960); c.drawLine(x+2f,y+3f,x+15f,y+65f,p);
        }
        Path south=polygon(new float[][]{
            {-12f,448f},{40f,432f},{86f,466f},{130f,487f},{182f,514f},
            {232f,548f},{284f,584f},{-12f,584f}
        });
        p.setColor(0xff71695b); c.drawPath(south,p);
        p.setColor(0xff9a9280);
        c.drawPath(polygon(new float[][]{{0f,468f},{68f,455f},{122f,511f},{168f,576f},{0f,576f}}),p);
        for(int i=0;i<7;i++) {
            float x=16f+i*38f,y=490f+(i%2)*23f;
            Path peak=new Path(); peak.moveTo(x-34f,576f);
            peak.lineTo(x,y-38f); peak.lineTo(x+39f,576f); peak.close();
            p.setColor(0xffbdb6a4); c.drawPath(peak,p);
            p.setColor(0xff5e635d); c.drawLine(x,y-26f,x+13f,568f,p);
        }
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f); p.setColor(0xff5b605a);
        for(int i=0;i<50;i++) {
            float x=random.nextBoolean()?720f+random.nextFloat()*290f:random.nextFloat()*260f;
            float y=x>600f?random.nextFloat()*212f:450f+random.nextFloat()*124f;
            c.drawLine(x,y,x+8f+random.nextFloat()*13f,y+3f+random.nextFloat()*8f,p);
        }
        p.setStyle(Paint.Style.FILL);
    }
    private static Path polygon(float[][] pts) {
        Path path=new Path(); path.moveTo(pts[0][0],pts[0][1]);
        for(int i=1;i<pts.length;i++) path.lineTo(pts[i][0],pts[i][1]);
        path.close(); return path;
    }
}
