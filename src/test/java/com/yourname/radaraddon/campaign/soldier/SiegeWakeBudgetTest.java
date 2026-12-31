package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.siege.SiegeSectors;
import com.yourname.radaraddon.campaign.siege.SiegeZone;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;

import static org.junit.Assert.*;

public class SiegeWakeBudgetTest {
    @Test public void fortySquadsWakeNearestFirstAndShareTheCityCeiling(){
        int active=0;
        for(int beat=0;beat<40;beat++){
            var pending=new SiegeWakeBudget();
            for(int i=39;i>=beat;i--)pending.consider(i,(1+i)*(1+i),active,5);
            if(beat<14){
                assertEquals(beat,pending.selected());
                active+=5;
            }else assertEquals(-1,pending.selected());
        }
        assertEquals(70,active);
        assertTrue(SiegeWakeBudget.fits(active,2));
        assertFalse(SiegeWakeBudget.fits(active,3));
        assertFalse(SiegeWakeBudget.fits(RemoteSquads.CITY_LIMIT,1));
    }

    @Test public void hysteresisRequiresEverySurvivorToBeFarFromEveryObserver(){
        var viewers=List.of(Vec3.ZERO,new Vec3(320,0,0));
        var pending=new SiegeWakeBudget();
        pending.consider(1,121*121,0,5);
        assertEquals(-1,pending.selected());
        pending.consider(2,120*120,0,5);
        assertEquals(2,pending.selected());
        List<Vec3> team=List.of(new Vec3(146,0,0),new Vec3(192,0,0));
        assertFalse(team.stream().allMatch(at->SiegeWakeBudget.outside(viewers,at)));
        assertTrue(SiegeWakeBudget.outside(viewers,new Vec3(191,0,0)));
    }

    @Test public void autonomousFootFireHoldsTheLineEvenWithAnObjective(){
        assertFalse(SiegeWakeBudget.march(true,false,false));
        assertFalse(SiegeWakeBudget.march(false,true,false));
        assertTrue(SiegeWakeBudget.march(false,false,false));
        assertTrue(SiegeWakeBudget.march(true,false,true));
    }

    @Test public void bothLineTemplatesFitOneFriendlyGroup(){
        for(int n=0;n<2;n++){
            int[] troop=SiegeWakeBudget.roster(SquadTemplate.INFANTRY,n);
            assertEquals(5,troop.length);
            assertTrue(Arrays.stream(troop).anyMatch(kind->kind==SoldierKind.LMG));
            assertTrue(Arrays.stream(troop).anyMatch(kind->kind==SoldierKind.RIFLE));
            if(n==0)assertTrue(Arrays.stream(troop).anyMatch(SoldierKind::antiArmor));
            else assertTrue(Arrays.stream(troop).anyMatch(kind->kind==SoldierKind.SNIPER));
            for(var slot:FriendRules.assign(troop))assertEquals(0,slot[0]);
        }
    }

    @Test public void openSearchCoversBothTheWideGridAndEveryAdjacentCell(){
        for(boolean close:new boolean[]{false,true}){
            int span=close?9:13,n=span*span;
            var seen=new BitSet(n);
            for(int i=0;i<n;i++)seen.set(SiegeWakeBudget.sample(i,close));
            assertEquals(n,seen.cardinality());
            assertEquals(n,seen.nextClearBit(0));
            assertEquals(n/2,SiegeWakeBudget.sample(0,close));
        }
    }

    @Test public void partialHandoffKeepsOnlyTheBlockedMember(){
        var people=new ListTag();
        var joined=new HashSet<UUID>();
        for(int i=0;i<5;i++){
            var tag=new CompoundTag();
            tag.putUUID("UUID",new UUID(0,i));
            if(i!=2)joined.add(tag.getUUID("UUID"));
            people.add(tag);
        }
        RemoteSquads.handoff(people,joined);
        assertEquals(1,people.size());
        assertEquals(new UUID(0,2),people.getCompound(0).getUUID("UUID"));
        RemoteSquads.handoff(people,Set.of(new UUID(0,2)));
        assertTrue(people.isEmpty());
    }

    @Test public void onTheMarchUseTheNearestStreetInsteadOfARoof(){
        var district=SiegeSectors.circles(List.of(new SiegeZone(SiegeZone.SQUARE,"C",0,0,67),
                new SiegeZone(SiegeZone.HOME,"E",180,0,75)));
        assertEquals(67,RemoteSquads.streetGrade(district,0,0,111));
        assertEquals(75,RemoteSquads.streetGrade(district,120,0,111));
    }

    @Test public void ledgerIgnoresPostsForCapacityAndKeepsRidersOutOfTheProxyFeed(){
        var rows=new ListTag();
        for(int n=0;n<161;n++){
            var row=new CompoundTag();
            row.putUUID("owner",new UUID(0,1));
            row.putInt("id",n);
            var members=new ListTag();
            members.add(new CompoundTag());
            row.put("people",members);
            if(n<2)row.putInt("post92",64+n);
            if(n==2)row.putString("carrier76","lift");
            if(n==3)row.putBoolean("aboard76",true);
            rows.add(row);
        }
        var save=new CompoundTag();
        save.put("outside74",rows);
        var ledger=new RemoteSquads();
        ledger.load(save);
        assertFalse(ledger.full());
        var visible=new ArrayList<CompoundTag>();
        ledger.visibleRows(visible::add);
        assertEquals(159,visible.size());
        rows.getCompound(0).remove("post92");
        ledger.load(save);
        assertTrue(ledger.full());
    }
}
