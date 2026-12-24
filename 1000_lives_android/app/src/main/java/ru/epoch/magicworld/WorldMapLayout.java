package ru.epoch.magicworld;

final class WorldMapLayout {
    static final float PIXEL_WIDTH = 1024f;
    static final float PIXEL_HEIGHT = 576f;
    static final float WORLD_HALF_X = 256f;
    static final float WORLD_HALF_Z = 144f;

    static final float[][][] RIVER_LINES = {
        {{-8f,78f},{60f,99f},{132f,119f},{205f,134f},{279f,140f},{343f,133f},{388f,124f},{414f,151f},{442f,188f},{477f,239f},{520f,300f}},
        {{1032f,58f},{970f,98f},{917f,141f},{858f,181f},{805f,207f},{755f,226f},{708f,249f},{670f,282f},{634f,309f},{594f,329f},{555f,348f},{520f,365f},{478f,391f},{437f,417f},{390f,447f},{345f,476f},{294f,502f},{244f,526f},{190f,546f},{130f,562f},{62f,580f}},
        {{520f,365f},{559f,385f},{602f,405f},{647f,426f},{690f,450f},{735f,470f},{781f,491f},{826f,516f},{872f,540f},{924f,560f},{982f,577f},{1032f,594f}}
    };
    static final float[][] LAKES = {{405f,151f,83f,39f},{693f,426f,84f,55f}};
    static final float[][] FOREST_PATCHES = {
        {206f,36f,138f,58f},{626f,28f,112f,48f},{354f,238f,96f,64f},{54f,310f,88f,70f},
        {739f,164f,82f,59f},{950f,318f,112f,78f},{423f,482f,80f,58f},{866f,548f,116f,58f}
    };
    static final float[][] BERRY_PATCHES = {
        {224f,91f,50f,25f},{335f,71f,30f,20f},{674f,91f,46f,25f},{758f,111f,29f,20f},
        {862f,231f,46f,25f},{940f,286f,44f,28f},{447f,421f,40f,25f},{384f,487f,38f,27f},
        {697f,536f,48f,26f},{893f,518f,48f,25f},{988f,374f,34f,30f}
    };
    static final float[][] SWAMP_PATCHES = {{781f,486f,62f,34f},{314f,177f,40f,22f}};
    static final float[][][] MOUNTAIN_POLYGONS = {
        {{700f,-8f},{1028f,-8f},{1028f,236f},{978f,252f},{936f,230f},{886f,204f},{842f,178f},{806f,140f},{768f,104f},{735f,60f}},
        {{-12f,448f},{40f,432f},{86f,466f},{130f,487f},{182f,514f},{232f,548f},{284f,584f},{-12f,584f}}
    };

    private WorldMapLayout() { }

    static float worldXFromPixel(float px) { return (px/PIXEL_WIDTH-0.5f)*WORLD_HALF_X*2f; }
    static float worldZFromPixel(float py) { return (py/PIXEL_HEIGHT-0.5f)*WORLD_HALF_Z*2f; }
    static float pixelXFromWorld(float x) { return (x/(WORLD_HALF_X*2f)+0.5f)*PIXEL_WIDTH; }
    static float pixelYFromWorld(float z) { return (z/(WORLD_HALF_Z*2f)+0.5f)*PIXEL_HEIGHT; }
    static boolean withinWorld(float x,float z) {
        return x>=-WORLD_HALF_X && x<=WORLD_HALF_X && z>=-WORLD_HALF_Z && z<=WORLD_HALF_Z;
    }
    static boolean isWaterWorld(float x,float z) { return isWaterPixel(pixelXFromWorld(x),pixelYFromWorld(z)); }

    static boolean isWaterPixel(float x,float y) {
        for(float[][] line:RIVER_LINES) for(int i=0;i<line.length-1;i++) {
            if(distanceToSegment(x,y,line[i][0],line[i][1],line[i+1][0],line[i+1][1])<9.5f) return true;
        }
        for(float[] lake:LAKES) {
            float dx=(x-lake[0])/(lake[2]-4f), dy=(y-lake[1])/(lake[3]-4f);
            if(dx*dx+dy*dy<1f) return true;
        }
        return false;
    }

    static boolean isForestWorld(float x,float z) {
        return insideAnyEllipse(pixelXFromWorld(x),pixelYFromWorld(z),FOREST_PATCHES);
    }
    static boolean isBerryFieldWorld(float x,float z) {
        return insideAnyEllipse(pixelXFromWorld(x),pixelYFromWorld(z),BERRY_PATCHES);
    }
    static boolean isMountainWorld(float x,float z) {
        float px=pixelXFromWorld(x), py=pixelYFromWorld(z);
        for(float[][] poly:MOUNTAIN_POLYGONS) if(insidePolygon(px,py,poly)) return true;
        return false;
    }
    static BiomeMap.Biome biomeAtWorld(float x,float z) {
        float px=pixelXFromWorld(x), py=pixelYFromWorld(z);
        if(isWaterPixel(px,py)||distanceToWaterPixel(px,py)<19f) return BiomeMap.Biome.RIVERBANK;
        if(isMountainWorld(x,z)) return BiomeMap.Biome.MOUNTAINS;
        if(insideAnyEllipse(px,py,SWAMP_PATCHES)) return BiomeMap.Biome.SWAMP;
        if(isForestWorld(x,z)) return BiomeMap.Biome.FOREST;
        return BiomeMap.Biome.PLAINS;
    }

    static float terrainHeight(float x,float z) {
        float px=pixelXFromWorld(x), py=pixelYFromWorld(z);
        float h=0.20f*(float)Math.sin(px*0.027f+py*0.013f)+0.16f*(float)Math.cos(py*0.031f-px*0.018f);
        h+=mountainHeight(px,py,890f,76f,205f,190f,19f);
        h+=mountainHeight(px,py,102f,546f,182f,112f,15f);
        return h;
    }
    private static float mountainHeight(float x,float y,float cx,float cy,float rx,float ry,float peak) {
        float dx=(x-cx)/rx,dy=(y-cy)/ry,d=dx*dx+dy*dy;
        if(d>=1.35f) return 0f;
        float strength=Math.max(0f,1f-d/1.35f);
        float ridge=0.66f+0.34f*(float)Math.abs(Math.sin(x*0.035f+y*0.021f));
        return peak*strength*strength*ridge;
    }
    static float distanceToWaterPixel(float x,float y) {
        float best=Float.MAX_VALUE;
        for(float[][] line:RIVER_LINES) for(int i=0;i<line.length-1;i++)
            best=Math.min(best,distanceToSegment(x,y,line[i][0],line[i][1],line[i+1][0],line[i+1][1]));
        for(float[] lake:LAKES) {
            float dx=Math.max(0f,Math.abs(x-lake[0])-lake[2]);
            float dy=Math.max(0f,Math.abs(y-lake[1])-lake[3]);
            best=Math.min(best,(float)Math.sqrt(dx*dx+dy*dy));
        }
        return best;
    }
    static int fillWaterSpots(float[] outX,float[] outZ,boolean[] valid) {
        int count=0;
        for(float[][] line:RIVER_LINES) for(int i=0;i<line.length-1 && count<outX.length;i++) {
            float dx=line[i+1][0]-line[i][0],dy=line[i+1][1]-line[i][1];
            float len=Math.max(1f,(float)Math.sqrt(dx*dx+dy*dy));
            int steps=Math.max(1,(int)Math.ceil(len/58f));
            float nx=-dy/len,ny=dx/len;
            for(int s=1;s<steps && count<outX.length;s++) {
                float t=s/(float)steps,px=line[i][0]+dx*t,py=line[i][1]+dy*t;
                for(int side:new int[]{-1,1}) {
                    if(count>=outX.length) break;
                    count=addWaterSpot(outX,outZ,valid,count,px+nx*21f*side,py+ny*21f*side);
                }
            }
        }
        for(float[] lake:LAKES) for(int i=0;i<16 && count<outX.length;i++) {
            double a=Math.PI*2.0*i/16.0;
            count=addWaterSpot(outX,outZ,valid,count,
                lake[0]+(float)Math.cos(a)*(lake[2]+20f),
                lake[1]+(float)Math.sin(a)*(lake[3]+20f));
        }
        return count;
    }
    static int waterLineCount() { return RIVER_LINES.length; }
    static int forestPatchCount() { return FOREST_PATCHES.length; }
    private static int addWaterSpot(float[] x,float[] z,boolean[] valid,int count,float px,float py) {
        if(px<3f||px>PIXEL_WIDTH-3f||py<3f||py>PIXEL_HEIGHT-3f||isWaterPixel(px,py)) return count;
        x[count]=worldXFromPixel(px); z[count]=worldZFromPixel(py); valid[count]=true; return count+1;
    }
    private static boolean insideAnyEllipse(float x,float y,float[][] ellipses) {
        for(float[] e:ellipses) {
            float dx=(x-e[0])/e[2],dy=(y-e[1])/e[3];
            if(dx*dx+dy*dy<=1f) return true;
        }
        return false;
    }
    private static boolean insidePolygon(float x,float y,float[][] points) {
        boolean inside=false;
        for(int i=0,j=points.length-1;i<points.length;j=i++) {
            float xi=points[i][0],yi=points[i][1],xj=points[j][0],yj=points[j][1];
            boolean crosses=((yi>y)!=(yj>y))&&(x<(xj-xi)*(y-yi)/((yj-yi)==0f?0.0001f:(yj-yi))+xi);
            if(crosses) inside=!inside;
        }
        return inside;
    }
    private static float distanceToSegment(float px,float py,float ax,float ay,float bx,float by) {
        float dx=bx-ax,dy=by-ay,length2=dx*dx+dy*dy;
        float t=length2<=0.0001f?0f:Math.max(0f,Math.min(1f,((px-ax)*dx+(py-ay)*dy)/length2));
        float sx=ax+dx*t,sy=ay+dy*t,ex=px-sx,ey=py-sy;
        return (float)Math.sqrt(ex*ex+ey*ey);
    }
}
