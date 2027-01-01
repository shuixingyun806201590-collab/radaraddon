package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import java.util.BitSet;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class SiegeRemoteEntryTest {
    @Test public void defencePostWalksFromRearAndResumesBeforeReachingItsSector(){
        var sec=SiegeSectors.circles(List.of(new SiegeZone(SiegeZone.SQUARE,"C",0,0,67)));
        var row=new CompoundTag();
        row.putInt("post92",0);
        row.putDouble("x",-99.5);row.putDouble("z",.5);
        var people=new ListTag();people.add(new CompoundTag());row.put("people",people);
        RemoteSquads.postGoal(row,sec);
        assertEquals(-99.5,row.getDouble("x"),0);
        assertEquals(.5,row.getDouble("gx"),0);
        Vec3 at=new Vec3(-99.5,68,.5);
        for(int beat=0;beat<34;beat++){
            if(beat==14){
                row.remove("gx");row.remove("gz");
                row.putDouble("x",at.x);
                RemoteSquads.postGoal(row,sec);
            }
            Vec3 next=RemoteSquads.marchStep(row,at);
            assertNotNull(next);
            assertTrue(next.x>at.x && next.distanceTo(at)<=3);
            if(beat<20)assertEquals(-1,sec.at((int)Math.floor(next.x),0));
            at=next;
        }
        assertEquals(.5,at.x,0);
        assertEquals(0,sec.at((int)Math.floor(at.x),0));
    }

    @Test public void defenceDoesNotOverwriteFieldOrdersOrMoveArrivedGuards(){
        var sec=SiegeSectors.circles(List.of(new SiegeZone(SiegeZone.HOME,"",9,1,66)));
        var row=new CompoundTag();
        row.putInt("post92",0);row.putDouble("x",11);row.putDouble("z",4);
        RemoteSquads.postGoal(row,sec);
        assertFalse(row.contains("gx"));
        row.putInt("post92",SiegePosts.FIELD_BASE);
        row.putDouble("x",180);row.putDouble("gx",-62);
        RemoteSquads.postGoal(row,sec);
        assertEquals(-62,row.getDouble("gx"),0);
    }

    @Test public void freshMarchAndParkedSaveUseTheExistingMemberData(){
        var member=new CompoundTag();
        var origin=new ListTag();
        Vec3 pad=new Vec3(-80.5,66,15.5);
        for(double n:new double[]{pad.x,pad.y,pad.z})origin.add(DoubleTag.valueOf(n));
        member.put("Pos",origin);
        member.putDouble("dx92",-2);
        assertFalse(RemoteSquads.deployed(member,pad));
        assertFalse(RemoteSquads.deployed(member,pad.add(0,4,0)));
        assertTrue(RemoteSquads.deployed(member,pad.add(3,0,0)));
        member.putInt("poseLod",0);
        assertTrue(RemoteSquads.deployed(member,pad));
    }

    @Test public void oldMissingOffsetsAndSplitSavesUseTheDisplayedPosition(){
        var tag=new CompoundTag();tag.putInt("index74",5);
        assertEquals(-4.5,RemoteSquads.memberOffset(tag,true),0);
        assertEquals(2,RemoteSquads.memberOffset(tag,false),0);
        tag.putDouble("dx92",74);tag.putDouble("dz92",-40);
        assertEquals(24,RemoteSquads.memberOffset(tag,true),0);
        assertEquals(-24,RemoteSquads.memberOffset(tag,false),0);
        var cells=new BitSet();
        for(int i=0;i<SiegeWakeBudget.LOCAL;i++){
            int q=SiegeWakeBudget.localCell(i);
            assertTrue(Math.abs(q%5-2)<=2 && Math.abs(q/5-2)<=2);
            cells.set(q);
        }
        assertEquals(12,SiegeWakeBudget.localCell(0));
        assertEquals(25,cells.cardinality());
    }

    @Test public void citiesReserveBothSidesAndKeepTheOldDefencePool(){
        for(int limit:new int[]{72,112}){
            int half=limit/2;
            assertTrue(SiegeWakeBudget.fits(half-5,half,5,limit,true));
            assertFalse(SiegeWakeBudget.fits(half-4,0,5,limit,true));
            assertTrue(SiegeWakeBudget.fits(half-4,0,5,limit,false));
            assertFalse(SiegeWakeBudget.fits(half-4,half,5,limit,false));
        }
    }

    @Test public void smallerArmyGetsTheNextEligibleWakeThenNearestWins(){
        var budget=new SiegeWakeBudget();
        budget.consider(1,1,20,10,5,112,true);
        budget.consider(2,110*110,10,20,5,112,true);
        budget.consider(3,2,20,10,5,112,true);
        budget.consider(4,121*121,10,20,5,112,true);
        assertEquals(2,budget.selected());
        budget.consider(5,70*70,10,20,5,112,true);
        assertEquals(5,budget.selected());
    }
}
