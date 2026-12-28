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
        System.out.println("AirRecallCheck PASS "+assertions);
    }
}
