package ru.epoch.magicworld;

import org.junit.Test;
import static org.junit.Assert.*;

public class MapLabelsTest {
    private final MapLabels frame = new MapLabels();
    private final float[] projection = {1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1};

    @Test public void visibleNamesFollowCameraAndOldFramesClear() {
        frame.begin(projection,800,400,false);
        frame.project("Мира",null,5,.25f,.5f,0);
        frame.project("край",null,6,1.01f,0,0);
        frame.project("за экраном",null,7,0,0,2);
        frame.project("сбой",null,8,Float.NaN,0,0);
        assertEquals(1,frame.count);
        assertEquals(500,frame.get(0).x,0);
        assertEquals(100,frame.get(0).y,0);
        frame.begin(projection,800,400,false);
        assertEquals(0,frame.count);
        projection[15]=-1;
        frame.project("сзади",null,9,0,0,0);
        assertEquals(0,frame.count);
    }

    @Test public void allTenSitesReadableAtOverviewEvenOnSmallScreen() {
        for(int width : new int[]{480,640,800}) {
            frame.begin(projection,width,300,false);
            for (AttributeTrainingZones.Zone site: AttributeTrainingZones.all())
                frame.project(site.name,null,-1,site.x/400f,site.z/350f,0);
            frame.startLayout();
            assertEquals(10,frame.count);
            for(int i=0;i<frame.count;i++) {
                MapLabels.Label a=frame.get(i);
                frame.place(a,100);
                assertTrue(a.text,a.placed);
                assertTrue(a.left>=0 && a.right<=width && a.top>54 && a.bottom<=300);
                for (int j=0;j<i;j++) {
                    MapLabels.Label b=frame.get(j);
                    assertTrue(a.left>b.right || a.right<b.left || a.bottom<b.top || b.bottom<a.top);
                }
            }
        }
    }

    @Test public void closeResidentsKeepSeparateHitBoxesAndNoPopulationCutoff() {
        frame.begin(projection,640,360,false);
        frame.startLayout();
        for(int i=0;i<500;i++) {
            frame.project("Ива",null,i,0,0,0);
            frame.place(frame.get(i),48);
        }
        assertEquals(500,frame.count);
        for(int i=0;i<6;i++) {
            MapLabels.Label a=frame.get(i);
            assertTrue(a.contains(a.left+1,a.top+1));
            assertEquals(i,a.resident);
            for(int j=0;j<i;j++) assertFalse(frame.get(j).contains(a.left+1,a.top+1));
        }
    }
}
