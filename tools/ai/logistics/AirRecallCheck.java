package com.yourname.radaraddon.logistics;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import static com.yourname.radaraddon.logistics.SupplyRules.*;

/** Exercise actual roster NBT and atomic inventory settlement, without a game or live flight. */
public final class AirRecallCheck {
    private static int assertions;
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        assertions++;
    }
    public static void main(String[] args){
        UUID pad=UUID.randomUUID(),other=UUID.randomUUID();
        var heli=new SupplyUnit("rseji",false);
        heli.state="RECALL";heli.stay=false;
        Supplies.airDenied(heli);
        check("ACTIVE".equals(heli.state)&&!Supplies.airPending(heli,pad),"rejected refill locks pilot");
        heli.state="RECALL";
        Supplies.airPaid(heli,pad,REARM);
        Supplies.airPaid(heli,pad,2*REARM);
        heli=new SupplyUnit(heli.save());
        check(Supplies.airPending(heli,pad)&&!Supplies.airPending(heli,other),"stale base payment");
        check(heli.roster.getLong("paidUntil")==REARM,"duplicate debit advanced service deadline");
        check(!Supplies.recordDeparture(heli,pad,Map.of(FUEL,1)),"helicopter skipped real landing");
        for(String model:List.of("ch53","attack","fighter")){
            var post=new SupplyPost(pad,UUID.randomUUID(),false);
            post.airport=new BlockPos(0,64,0);
            var unit=new SupplyUnit(model,false);
            post.pool.put(unit.id,unit);
            unit.stay=false;
            unit.state=model.equals("ch53")?"ACTIVE":"RECALL";
            String rounds="createbigcannons:autocannon_cartridge";
            var debt=Map.of(FUEL,1,MATERIALS,1,rounds,7);
            check(!Supplies.recordDeparture(unit,pad,Map.of()),"accepted zero fuel");
            check(Supplies.recordDeparture(unit,pad,debt),"safe exit missed");
            check(!Supplies.recordDeparture(unit,pad,debt),"duplicate callback");
            check(unit.stay==model.equals("ch53"),"manual versus automatic RTB");
            post.add(FUEL,2);post.add(MATERIALS,2);post.add(rounds,6);
            var snapshot=Map.copyOf(post.stock);
            check(!Supplies.settleDeparture(post,unit,100)&&post.stock.equals(snapshot),"partial withdrawal");
            post=SupplyPost.load(post.save());
            unit=post.pool.get(unit.id);
            check("WAIT_STOCK".equals(unit.state)&&!unit.parked(),"unpaid aircraft became deployable");
            post.add(rounds,1);
            check(Supplies.settleDeparture(post,unit,900),"settlement failed");
            check(unit.readyAt==900+REARM&&unit.state.equals("REARM"),"cooldown started before debit");
            check(post.stock.equals(Map.of(FUEL,1,MATERIALS,1)),"wrong stores deducted");
            check(!Supplies.settleDeparture(post,unit,1200)&&!Supplies.recordDeparture(unit,pad,debt),
                    "duplicate withdrawal or repeat callback");
        }
        for(String model:List.of("rseji-kh38","rseji-tv","ch53","attack","fighter")){
            var post=new SupplyPost(pad,UUID.randomUUID(),false);
            post.airport=BlockPos.ZERO;
            var plane=new SupplyUnit(model,false);
            post.pool.put(plane.id,plane);
            plane.state="ACTIVE";
            plane.roster.putLong("sortie",19);
            String spent="radaraddon:rockets";
            check(!AirReceipts.suspend(new AirSlot(post),plane,false,123,Map.of()),"unpaid timer");
            check(AirReceipts.suspend(new AirSlot(post),plane,true,0,Map.of())&&plane.parked(),"unclaimed launch returns once");
            check(!AirReceipts.suspend(new AirSlot(post),plane,true,0,Map.of()),"duplicate launch return");
            plane.state="ACTIVE";
            var ticket=UUID.randomUUID();
            AirReceipts.record(plane,ticket,other,5000,Map.of(FUEL,1,spent,8));
            post=SupplyPost.load(post.save());plane=post.pool.get(plane.id);
            var receipt=plane.roster.getCompound("lastReceipt");
            check(receipt.getUUID("destination").equals(other)&&receipt.getUUID("order").equals(ticket)
                 &&receipt.getCompound("charged").getInt(spent)==8,"paid at another base");
            check(AirReceipts.unfulfilled(plane,5100)&&AirReceipts.unfulfilled(plane,5000),"pad vanished after debit");
            check(!AirReceipts.unfulfilled(plane,4999)&&!AirReceipts.unfulfilled(plane,0),"stale or fulfilled charge");
            plane.roster.putLong("sortie",20);
            check(!AirReceipts.unfulfilled(plane,5100),"a different sortie reused prepaid fuel");
            plane.roster.putLong("sortie",19);
            check(AirReceipts.suspend(new AirSlot(post),plane,false,5100,Map.of(MATERIALS,1,spent,2)),"purge after new damage");
            post.add(spent,2);
            check(!Supplies.settleDeparture(post,plane,2000)&&post.get(spent)==2,"missing repair parts atomic");
            post.add(MATERIALS,1);post=SupplyPost.load(post.save());plane=post.pool.get(plane.id);
            check(Supplies.settleDeparture(post,plane,2040)&&post.stock.isEmpty()&&plane.readyAt==5100,
                    "only new damage and rounds billed, retained service deadline");
            check(!AirReceipts.flying(plane)&&!AirReceipts.suspend(new AirSlot(post),plane,false,5100,Map.of()),"duplicate suppressed");
            plane.state="RECALL";
            check(AirReceipts.suspend(new AirSlot(post),plane,false,5100,Map.of())&&plane.state.equals("REARM")
                    &&plane.readyAt==5100,"no fuel twice on paid return");
            plane.state="ACTIVE";
            check(AirReceipts.accept(new AirSlot(post),plane,271,model,false,0,Map.of(FUEL,1,spent,3)),"new unpaid flight");
            post=SupplyPost.load(post.save());plane=post.pool.get(plane.id);
            check(AirReceipts.accept(new AirSlot(post),plane,271,model,false,0,Map.of(FUEL,1,spent,3)),"replayed shutdown receipt");
            check(!AirReceipts.accept(new AirSlot(post),plane,271,model,false,0,Map.of(FUEL,1,spent,4)),"replayed changed costs");
            check(!AirReceipts.accept(new AirSlot(post),plane,270,model,false,0,Map.of(FUEL,1,spent,3)),"stale hull denied");
            check(plane.state.equals("WAIT_STOCK")&&plane.stay,"offline debt retained");
            post.add(FUEL,1);post.add(spent,3);
            check(Supplies.settleDeparture(post,plane,7000)&&plane.readyAt==7000+REARM&&post.stock.isEmpty(),
                  "new service costs exact fresh debt");
            check(AirReceipts.accept(new AirSlot(post),plane,271,model,false,0,Map.of(FUEL,1,spent,3))
                    &&plane.state.equals("REARM")&&plane.readyAt==7000+REARM,"ack after settlement does not reopen bill");
        }
        System.out.println("AirRecallCheck PASS "+assertions);
    }
}
