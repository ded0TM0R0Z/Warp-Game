package ru.epoch.magicworld;

import java.util.ArrayList;
import java.util.BitSet;

/** One projected frame. Coordinates are in dp, computed from the actual OpenGL matrix. */
final class MapLabels {
    static final class Label {
        long resident = -1;
        String text, detail;
        float x, y, left, top, right, bottom;
        boolean placed;
        boolean contains(float px, float py) {
            return placed && px >= left && px <= right && py >= top && py <= bottom;
        }
    }

    private final ArrayList<Label> pool = new ArrayList<>();
    private final BitSet occupied = new BitSet();
    private int columns;
    private float width, height;
    private float[] matrix;
    int count;
    boolean firstPerson;

    void begin(float[] matrix, float width, float height, boolean firstPerson) {
        this.matrix = matrix;
        this.width = width;
        this.height = height;
        this.firstPerson = firstPerson;
        count = 0;
    }

    void project(String text, String detail, long id, float x, float y, float z) {
        float[] m = matrix;
        float w = m[3]*x + m[7]*y + m[11]*z + m[15];
        if (!(w > .001f)) return;
        float nx = (m[0]*x + m[4]*y + m[8]*z + m[12])/w;
        float ny = (m[1]*x + m[5]*y + m[9]*z + m[13])/w;
        float nz = (m[2]*x + m[6]*y + m[10]*z + m[14])/w;
        if (!(Math.abs(nx) <= 1 && Math.abs(ny) <= 1 && Math.abs(nz) <= 1)) return;
        if (count == pool.size()) pool.add(new Label());
        Label a = pool.get(count++);
        a.x = (.5f + nx*.5f)*width;
        a.y = (.5f - ny*.5f)*height;
        a.resident = id;
        a.text = text;
        a.detail = detail;
        a.placed = false;
    }

    Label get(int i) { return pool.get(i); }

    void startLayout() {
        columns = (int)Math.ceil(width/4) + 1;
        occupied.clear();
        // Keep clear of the top controls and menu handle.
        reserve(0, 0, width, 54);
        if (!firstPerson) reserve(Math.max(0,width-60), Math.max(0,height/2-32), width, height/2+32);
        else reserve(0, 0, Math.min(228,width), 98);
    }

    private void reserve(float l, float t, float r, float b) {
        for (int row=(int)t/4; row <= (int)b/4; row++)
            occupied.set(row*columns+(int)l/4, row*columns+(int)r/4+1);
    }

    // Alternate above and below the anchor. Locations are placed first.
    void place(Label a, float textWidth) {
        float w = Math.min(width-6, textWidth+12), h = a.detail == null ? 17 : 32;
        int rows = a.resident < 0 ? (int)(height/21)+1 : 5;
        for (int k=0; k<rows*2; k++) {
            float t = (k%2==0) ? a.y-6-h-(k/2)*(h+5) : a.y+6+(k/2)*(h+5);
            if (t < 3 || t+h > height-3) continue;
            for (int j=0; j<3; j++) {
                float offset = j==0 ? 0 : (j==1 ? -1 : 1)*(w+5);
                float l = Math.max(3,Math.min(width-w-3, a.x-w/2+offset));
                boolean free = true;
                for (int row=(int)t/4; row <= (int)(t+h)/4; row++) {
                    int next = occupied.nextSetBit(row*columns+(int)l/4);
                    if (next >= 0 && next <= row*columns+(int)(l+w)/4) { free=false; break; }
                }
                if (!free) continue;
                a.left=l; a.right=l+w; a.top=t; a.bottom=t+h;
                reserve(l,t,l+w,t+h);
                a.placed=true;
                return;
            }
        }
    }
}
