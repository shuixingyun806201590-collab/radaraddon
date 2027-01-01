package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.siege.*;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class SiegeRearTest {
    @Test public void noCentreOrOpposingSpawnAtAnyPoint(){
        var sec=SiegeSectors.circles(List.of(new SiegeZone(0,"",100,100,64),
                new SiegeZone(1,"",-100,-100,64)));
        for(int x=-12;x<=12;x++)for(int z=-12;z<=12;z++){
            assertFalse(SiegeRear.clear(sec,100+x,100+z));
            assertFalse(SiegeRear.clear(sec,-100+x,-100+z));
        }
        assertTrue(SiegeRear.clear(sec,113,100));
        var at=List.of(new Vec3(.5,80,.5));
        for(int min:new int[]{SiegeRear.SAFE,SiegeRear.MIN,SiegeRear.SEPARATION}){
            assertTrue(SiegeRear.away(at,-min,0,min));
            assertFalse(SiegeRear.away(at,min-1,0,min));
        }
    }

    @Test public void savedTimersRescaleAndLastPointHasDefenders(){
        var wave=new SiegeStrength();
        wave.restore(new long[]{1500,0,15,1500});
        assertEquals(0,wave.due(0,10));
        assertEquals(0,wave.due(1199,10));
        assertEquals(5,wave.due(1200,10));
        assertEquals(15,SiegeStrength.enemyLimit(4,1));
        assertEquals(0,SiegeStrength.enemyLimit(5,0));
        assertEquals(4,wave.snapshot().length);
    }
}
