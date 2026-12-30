package com.yourname.radaraddon.eventplatform.client;

import org.junit.Test;
import static org.junit.Assert.*;

public final class EventLayoutTest {
    @Test public void spectatorAndSwitchRespectTheDepartingSeat() {
        assertTrue(EventLayout.joinReason(true,true,"","red",5,5,8,true).isEmpty());
        assertFalse(EventLayout.joinReason(true,true,"blue","red",5,5,8,true).isEmpty());
        assertTrue(EventLayout.joinReason(true,true,"blue","red",4,5,8,true).isEmpty());
        assertFalse(EventLayout.joinReason(true,true,"","red",8,8,8,false).isEmpty());
        assertFalse(EventLayout.joinReason(true,false,"","red",0,0,8,false).isEmpty());
        assertFalse(EventLayout.joinReason(false,true,"","red",0,0,8,false).isEmpty());
    }

    @Test public void checkedPoseExpiresOnRotationMovementOrSelection() {
        int yaw=0;
        for (int i=0;i<24;i++) {
            assertEquals(i*15,yaw);
            assertTrue(EventLayout.current(-7,64,11,yaw,-7,64,11,yaw));
            assertFalse(EventLayout.current(-7,64,11,yaw,-7,64,11,EventLayout.rotate(yaw,false)));
            assertFalse(EventLayout.current(-7,64,11,yaw,-7,64,11,EventLayout.rotate(yaw,true)));
            assertFalse(EventLayout.current(-7,64,11,yaw,-7,64,10.75,yaw));
            assertFalse(EventLayout.current(-7,64,11,yaw,-7,63.75,11,yaw));
            assertFalse(EventLayout.current(-7,64,11,yaw,Double.NaN,64,11,yaw));
            yaw=EventLayout.rotate(yaw,true);
        }
        assertEquals(0,yaw);
        assertEquals(75,EventLayout.rotate(345,false));
    }

    @Test public void guiScaleKeepsEverySupplySlotAddressable() {
        for (int[] size:new int[][]{{320,180},{427,240},{854,480},{1920,1080}}) {
            float scale=EventLayout.scale(size[0],size[1]);
            int x=Math.round((size[0]-460*scale)/2), y=Math.round((size[1]-302*scale)/2);
            assertTrue(x>=2 && y>=2 && x+460*scale<=size[0]-2 && y+302*scale<=size[1]-2);
            for (int i=0;i<54;i++) {
                int mx=Math.round(x+(18+22*(i%9)+11)*scale);
                int my=Math.round(y+(77+22*(i/9)+11)*scale);
                assertEquals(i,EventLayout.slot((mx-x)/scale,(my-y)/scale,18,77,22,6));
            }
        }
        assertEquals(-1,EventLayout.slot(216,77,18,77,22,6));
        assertEquals(-1,EventLayout.slot(18,209,18,77,22,6));
        assertEquals(-1,EventLayout.slot(17.99,77,18,77,22,6));
        assertEquals(35,EventLayout.slot(439,164,242,77,22,4));
    }
}
