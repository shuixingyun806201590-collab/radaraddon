package com.yourname.radaraddon.testflight.craft;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class CrashLedgerTest {
    private static final UUID PILOT=new UUID(1,2), OTHER=new UUID(3,4);

    @Test public void anyForeignOwnershipBlocksEvenAConfirmedPilot(){
        UUID[] owners={null,PILOT,OTHER};
        for(UUID claim:owners)for(UUID insured:owners)for(UUID core:owners){
            boolean foreign=claim==OTHER || insured==OTHER || core==OTHER;
            boolean unclaimed=claim==null && insured==null && core==null;
            assertEquals(!foreign,CrashRules.owner(PILOT,true,claim,insured,core));
            assertEquals(!foreign && !unclaimed,CrashRules.owner(PILOT,false,claim,insured,core));
            assertFalse(CrashRules.owner(null,true,claim,insured,core));
        }
    }

    @Test public void deckContactTerrainAndTimeoutProduceOnlyOneImpact(){
        var pos=new Vec3(1,72,3);
        var wreck=new Wreck(8,PILOT,BlockPos.ZERO,10,pos,true);
        wreck.contact=new Vec3(1,70,3);
        assertSame(wreck.contact,wreck.impactPoint(11,69,64,true));
        assertNull(wreck.impactPoint(13,69,64,true));
        assertNull(wreck.impactPoint(14,64,64,false));
        assertEquals(new Vec3(1,64.6,3),wreck.impactPoint(14,64,64,true));
        assertNull(wreck.impactPoint(409,Double.NaN,Double.NaN,true));
        assertSame(pos,wreck.impactPoint(410,Double.NaN,Double.NaN,true));
        wreck.impact=410;
        assertNull(wreck.impactPoint(411,64,64,true));
    }

    @Test public void legacySaveDoesNotAcquireExtraRightsOnReload(){
        for(boolean verified:new boolean[]{false,true}){
            var root=new CompoundTag();
            var list=new ListTag();
            var entry=new CompoundTag();
            entry.putUUID("pilot",PILOT);
            entry.putLong("id",8);
            entry.putLong("seat",64);
            entry.putLong("start",10);
            entry.putLong("impact",32);
            if(verified)entry.putBoolean("protectedHull",true);
            if(verified)entry.putBoolean("confirmedExit",true);
            list.add(entry);
            root.put("wrecks",list);
            var saved=CrashLedger.load(root).save(new CompoundTag()).getList("wrecks",Tag.TAG_COMPOUND);
            assertEquals(1,saved.size());
            assertEquals(verified,saved.getCompound(0).getBoolean("confirmedExit"));
            assertEquals(verified,saved.getCompound(0).getBoolean("protectedHull"));
            assertEquals(32,saved.getCompound(0).getLong("impact"));
            assertEquals(PILOT,saved.getCompound(0).getUUID("pilot"));
        }
    }

    @Test public void observersKeepTheVisualRangeAndReceiveAllAudibleEvents(){
        assertEquals(1800,FlightEffect.FALL_RANGE,0);
        assertEquals(550,FlightEffect.LAUNCH_RANGE,0);
        assertEquals(2800,FlightEffect.IMPACT_RANGE,0);
        assertTrue(FlightEffect.broadcastRange(FlightEffect.FALL)>=FlightEffect.FALL_RANGE);
        assertTrue(FlightEffect.broadcastRange(FlightEffect.LAUNCH)>=FlightEffect.LAUNCH_RANGE);
        assertTrue(FlightEffect.broadcastRange(FlightEffect.IMPACT)>=FlightEffect.IMPACT_RANGE);
        assertEquals(5000,FlightEffect.broadcastRange(FlightEffect.SMOKE),0);
    }
}
