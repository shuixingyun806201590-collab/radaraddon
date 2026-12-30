package com.yourname.radaraddon.eventplatform.air;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;
import static org.junit.Assert.*;

public class AirRulesTest {
    @Test public void iffDenyUnknownAndNeverTargetFriendlies() {
        assertNotEquals(0,AirRules.code("blue"));
        assertNotEquals(0,AirRules.code("red"));
        assertNotEquals(AirRules.code("red"),AirRules.code("blue"));
        for (String side : new String[]{"blue","red"}) {
            String enemy=side.equals("blue")?"red":"blue";
            assertTrue(AirRules.hostile(side,enemy));
            assertFalse(AirRules.visible(side,enemy));
            assertFalse(AirRules.hostile(side,side));
            assertTrue(AirRules.visible(side,side));
            for (String invalid : new String[]{"","guest","all",null}) {
                assertFalse(AirRules.visible(side,invalid));
                assertFalse(AirRules.visible(invalid,side));
                assertFalse(AirRules.hostile(side,invalid));
                assertFalse(AirRules.hostile(invalid,side));
            }
        }
    }

    @Test public void speedControlIsScopedToActiveSeats() {
        assertEquals(1000,AirRules.speedLimit(false,"red",120));
        assertEquals(1000,AirRules.speedLimit(true,"",120));
        assertEquals(1000,AirRules.speedLimit(true,"red",0));
        assertEquals(120,AirRules.speedLimit(true,"blue",120));
        assertEquals(400,AirRules.speedLimit(true,"red",400));
    }

    @Test public void oneMinuteBetweenReloadsAndNoOverfill() {
        long first=227;
        int magazine=0;
        for (long tick=first;tick<=first+6000;tick++) {
            if (AirRules.reloadDue(tick,first+magazine*1200,60,magazine)) {
                assertEquals((magazine+1)*1200,tick-first);
                magazine++;
            }
        }
        assertEquals(4,magazine);
        assertFalse(AirRules.reloadDue(first+1199,first,60,0));
        assertFalse(AirRules.reloadDue(first+1200,-1,60,1));
        assertTrue(AirRules.reloadDue(first+400,first,20,3));
    }

    @Test public void serializedBaseNodesRetainSideAndOnlyExposePublicCircle() {
        CompoundTag n=new CompoundTag();
        n.putString("team","red");
        n.putString("dim","minecraft:overworld");
        n.putString("id","fixture");
        n.putLong("pos",new BlockPos(-721,74,-8193).asLong());
        for (boolean close:new boolean[]{true,false}) {
            n.putBoolean("close",close);
            var node=new AirNode(n);
            assertEquals(n,node.write());
            var marker=node.marker(0L);
            assertEquals(close?AirRules.CLOSE_RANGE:AirRules.LONG_RANGE,marker.getInt("range"));
            assertEquals(-721,marker.getInt("x"));
            assertEquals(-8193,marker.getInt("z"));
            assertFalse(marker.contains("id"));
            assertFalse(marker.contains("ammo"));
        }
        assertTrue(AirRules.CLOSE_RANGE<AirRules.LONG_RANGE);
    }

    @Test public void targetIdentitySurvivesLauncherOpening() {
        for (var lock:new AirTarget[]{new AirTarget(219,null),new AirTarget(0,UUID.randomUUID())}) {
            var shot=new CompoundTag();
            lock.write(shot);
            assertEquals(lock,AirTarget.read(shot));
        }
    }
}
