package com.yourname.radaraddon.company.strike;

import org.junit.Test;
import java.util.UUID;
import static org.junit.Assert.*;

public class StrikeContoursTest {
    @Test public void unloadedPrintHasTargetOutlineAndTerrain() {
        StrikeTarget t=new StrikeTarget(-1,"","", "A",32,32,32,
                new int[]{10,52,52,10},new int[]{10,10,52,52},0,0,64,60,1);
        var in=new StrikePhotoInput(64,0,0);
        in.target=t;
        var job=new StrikePhotoJob(0,UUID.randomUUID(),UUID.randomUUID(),t,in,null,null,65);
        byte[] out=StrikePhotoCodec.decode(StrikeContours.render(null,job));
        assertEquals(4096,out.length);
        assertEquals(15,out[20*64+10]);
        assertNotEquals(15,out[20*64+30]);
    }
}
