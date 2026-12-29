package com.yourname.radaraddon.logistics;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.Test;
import static org.junit.Assert.*;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

public class FobCopTest {
    private final SupplyBook book=new SupplyBook();
    private final UUID owner=UUID.randomUUID();
    private SupplyPost post(boolean front){
        var p=new SupplyPost(UUID.randomUUID(),owner,front);
        if(front)p.core=new BlockPos(520,80,72);else p.barracks=new BlockPos(0,80,0);
        book.posts.put(p.id,p);return p;
    }
    private String submit(SupplyPost p,String cargo,int amount,List<int[]> slots){
        return StockDeposit.transfer(p,cargo,amount,slots,1,s->s[0]==0?MATERIALS:FUEL,s->s[1],(s,n)->s[1]-=n).message();
    }
    @Test public void oldStackPartialFullAndEmpty(){
        for(boolean front:new boolean[]{true,false}){
            var p=post(front);
            var slots=List.of(new int[]{1,1},new int[]{0,5});
            p.add(MATERIALS,STOCK-2);
            assertTrue(submit(p,"industrial_materials",0,slots).contains("×2"));
            assertEquals(3,slots.get(1)[1]);assertEquals(STOCK,p.get(MATERIALS));
            assertEquals("仓位不足",submit(p,MATERIALS,99,slots));assertEquals(3,slots.get(1)[1]);
            assertTrue(submit(p,FUEL,-1,slots).contains("×1"));
            assertEquals("背包内没有可提交的燃料补给",submit(p,FUEL,0,slots));
            assertEquals(1,p.get(FUEL));assertEquals(0,slots.get(0)[1]);
            assertTrue(submit(p,"minecraft:stone",0,slots).startsWith("仅可"));
        }
    }
    @Test public void heldFirstAndOversizedRequest(){
        var p=post(false);
        var slots=List.of(new int[]{1,4},new int[]{1,6},new int[]{0,5});
        submit(p,FUEL,6,slots);
        assertEquals(4,slots.get(0)[1]);assertEquals(0,slots.get(1)[1]);assertEquals(6,p.get(FUEL));
        submit(p,FUEL,Integer.MAX_VALUE,slots);
        assertEquals(10,p.get(FUEL));assertEquals(0,slots.get(0)[1]);assertEquals(5,slots.get(2)[1]);
    }
    @Test public void cooldownAndLegacy(){
        var p=post(false);long now=System.currentTimeMillis();
        Supplies.hired(p,true,now);assertEquals(0,p.nextInfantry);assertEquals(0,p.infantryCycle);
        Supplies.hired(p,false,now+2000);
        var saved=p.save();var restored=SupplyPost.load(saved);
        assertEquals(now+VEHICLE_SECONDS*1000L,restored.nextOffer);
        assertEquals(now+2000+INFANTRY_SECONDS*1000L,restored.nextInfantry);
        assertEquals(1,restored.infantryCycle);assertEquals(1,restored.cycle);
        saved.remove("infantryOffer");saved.putLong("offer",now+28800000L);
        restored=SupplyPost.load(saved);
        assertTrue(restored.nextInfantry<restored.nextOffer&&restored.nextOffer<now+301000L);
        var fast=new FastCd();fast.set(true,1,now);
        assertEquals(now+5000,fast.millisDeadline(p.nextOffer,VEHICLE_SECONDS*1000L));
        assertEquals(now+7000,fast.millisDeadline(p.nextInfantry,INFANTRY_SECONDS*1000L));
    }
    @Test public void groundWithoutRunwayAndFrontWithoutRoad(){
        var rear=post(false);
        assertTrue(PostSites.groundReady(null,rear));assertFalse(rear.airfield());
        rear.ship=9;assertTrue(rear.rearReady());assertEquals(15,ZonePlanner.mask(rear));
        var f=post(true);assertTrue(f.online());assertFalse(f.road);assertFalse(f.airfield());
        assertEquals(256,nominal("ammo"));assertEquals(64,nominal(FUEL));assertEquals(16,nominal(MATERIALS));
        assertEquals(39,shipment(FUEL,25,60,40,0));assertEquals(0,shipment(FUEL,26,60,40,0));
        assertTrue(direct(true,false,90000));assertFalse(direct(true,false,90001));
    }
    @Test public void minimalZonesNeverOverlapAndRespectFacing(){
        var p=post(true);
        for(int i=0;i<4;i++){
            int slot=i;
            p.zone[i]=ZonePlanner.find(p.core,Direction.NORTH,i,z->ZonePlanner.clear(book,p,slot,z));
            assertTrue(p.zone[i].fits(i));assertTrue(p.zone[i].inside(p.core,RADIUS));
            assertFalse(p.zone[i].has(p.core));assertEquals(X[i],1+p.zone[i].max().getX()-p.zone[i].min().getX());
            for(int j=0;j<i;j++)assertFalse(p.zone[i].overlaps(p.zone[j]));
        }
        assertTrue(p.zone[0].max().getZ()<p.core.getZ());
        assertNull(ZonePlanner.find(p.core,Direction.WEST,1,z->false));
        assertFalse(ZonePlanner.clear(book,p,0,SupplyZone.of(p.core,p.core.above())));
    }
    @Test public void ch53NoRoadAndDeployOnlyAtDestination(){
        var from=post(false);var to=post(true);
        from.zone[0]=ZonePlanner.find(from.barracks,Direction.EAST,0,z->true);
        to.zone[0]=ZonePlanner.find(to.core,Direction.EAST,0,z->true);
        var u=new SupplyUnit("infantry",false);var heli=new SupplyUnit("ch53",false);
        from.pool.put(u.id,u);from.pool.put(heli.id,heli);
        String key=to.id+"|"+u.id+"|auto|deploy";
        assertFalse(DispatchRoutes.transfer(null,book,from,key+"|bogus",1).isEmpty());
        assertEquals("",DispatchRoutes.transfer(null,book,from,key,1));
        assertTrue(from.pool.isEmpty());assertEquals(1,book.jobs.size());
        var order=FreightOrder.load(book.jobs.values().iterator().next().save());
        assertEquals("ch53",order.mode);assertTrue(order.autoDeploy);
        var cargo=order.unit;
        assertFalse(DispatchRoutes.shouldDeploy(to,order,cargo));
        assertTrue(DispatchRoutes.unload(to,order));assertTrue(DispatchRoutes.shouldDeploy(to,order,cargo));
        assertSame(cargo,to.pool.get(u.id));assertNull(order.unit);
        order.returning=true;assertFalse(DispatchRoutes.shouldDeploy(to,order,cargo));
        var old=order.save();old.remove("autoDeploy");assertFalse(FreightOrder.load(old).autoDeploy);
    }
    @Test public void multipleBatchesReserveOnlyOnce(){
        var from=post(false);var to=post(true);
        from.zone[0]=ZonePlanner.find(from.barracks,Direction.EAST,0,z->true);
        to.zone[0]=ZonePlanner.find(to.core,Direction.EAST,0,z->true);
        from.add(FUEL,200);from.add(MATERIALS,48);
        for(int i=0;i<3;i++){
            var heli=new SupplyUnit("ch53",false);from.pool.put(heli.id,heli);
        }
        assertTrue(DispatchRoutes.request(null,book,to,false,"").contains("2 批"));
        assertTrue(DispatchRoutes.request(null,book,to,false,"").contains("在途"));
        assertEquals(2,book.jobs.size());assertEquals(136,from.get(FUEL));assertEquals(32,from.get(MATERIALS));
        var copy=SupplyBook.load(book.save(new CompoundTag()));
        assertEquals(2,copy.jobs.size());assertEquals(1,copy.posts.get(from.id).pool.size());
    }
    @Test public void missingAndPaidStockAreDistinct(){
        var p=post(true);var u=new SupplyUnit("attack",false);
        u.state="WAIT_STOCK";
        var cost=new CompoundTag();cost.putInt(FUEL,3);u.roster.put("returnCost",cost);
        p.add(FUEL,2);
        var row=new CompoundTag();UnitReadout.append(null,p,u,row);
        assertEquals("缺补给",row.getString("status"));assertEquals(1,row.getCompound("missing").getInt(FUEL));
        p.add(FUEL,1);UnitReadout.append(null,p,u,row);
        assertEquals("整备中",row.getString("status"));assertTrue(row.getCompound("missing").isEmpty());
    }
    @Test public void loadoutUsesTemplateAndSurvivors(){
        var unit=new SupplyUnit("infantry",false);
        assertEquals(5,UnitReadout.kit(unit).getCompound(0).getInt("count"));
        unit.roster.putInt("squadLot",3);
        var marksman=UnitReadout.kit(unit).getCompound(1);
        assertEquals(2,marksman.getInt("count"));
        assertEquals(com.yourname.radaraddon.campaign.soldier.SoldierKind.RANGE[2],marksman.getDouble("range"),0);
        var survivor=new CompoundTag();survivor.putInt("FsKind",2);
        var list=new net.minecraft.nbt.ListTag();list.add(survivor);unit.roster.put("resting",list);
        assertEquals(1,UnitReadout.kit(unit).getCompound(0).getInt("count"));
    }
}
