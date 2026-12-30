package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.CityPlan;
import com.yourname.radaraddon.campaign.siege.*;
import com.yourname.radaraddon.combat.ShipDamageKind;
import com.yourname.radaraddon.combat.ShipDamageLedger;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.campaign.LiftRules.*;

/** Mapped development classpath, no game bootstrap. */
public final class SiegeLiftChecks {
    private static int count;
    private static void check(boolean ok) {
        if(!ok)throw new AssertionError("check "+count);
        count++;
    }

    static void defender(String key) {
        var d=new CampaignSavedData();
        var node=new CampaignNode();
        node.pos=Vec3.ZERO;
        d.nodes.put(node.id,node);
        var town=new SiegeTankTown(1,SiegeSectors.cut(
                List.of(new SiegeZone(0,"A",3,5,68)),Set.of(CityPlan.cell(3,5))));
        var spawner=new CampaignSiegeSpawner();
        spawner.d=d;spawner.activeTown=1;
        spawner.defense=CityDefense.GROUND;
        spawner.nReady=key.equals(CityDefense.N90);
        spawner.zReady=key.equals(CityDefense.Z90);
        spawner.tankReady=key.equals(CityDefense.N54);
        spawner.ifvReady=key.equals(CityDefense.IFV);
        check(spawner.spawn(town,0,0) && d.units.size()==1);
        var u=d.units.values().iterator().next();
        check(key.equals(u.blueprint) && !u.awaitingLift && u.alive());
        check(CampaignSiegeTanks.siege(u) && CampaignGroundTanks.owns(d,u));
        check(u.pos.equals(new Vec3(3.5,69,5.5)));
        // Stale manifest from an earlier save.
        u.awaitingLift=true;
        var cargo=new LiftCargo("U"+u.id,u.pos);cargo.unit=u.id;
        var flight=new LiftFlight(10,UUID.randomUUID(),0,1);
        flight.cargo.add(cargo);
        flight.checkAboard(d);
        check(cargo.state==LANDED && new CampaignLift().advance(null,d,cargo,0) && !u.awaitingLift && u.alive());
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        var plan=new CompoundTag();
        plan.putLongArray("guardSlots",new long[]{1,2,3,4});
        plan.putLongArray("motorSlots",new long[]{5,6,7,8});
        plan.putBoolean("lastN54",true);plan.putInt("target",9);
        OperationBoard.resetVehicleSlots(plan);
        check(plan.size()==1 && plan.getInt("target")==9);
        defender(CityDefense.Z90);defender(CityDefense.N54);defender(CityDefense.IFV);
        for(int scenario=0;scenario<4;scenario++){
            var d=new CampaignSavedData();d.clock=500;
            var u=CampaignRuntime.newUnit(d,new CampaignNode(),CampaignKind.ARMOR,Vec3.ZERO);
            check(u.awaitingLift);
            var pad=new Vec3(40,72,80);
            var c=new LiftCargo("U"+u.id,pad);c.unit=u.id;
            var f=new LiftFlight(10,UUID.randomUUID(),d.clock,1);
            var released=new LiftCargo("other",pad);
            released.release(pad.add(0,100,0),d.clock);
            f.cargo.add(c);f.cargo.add(released);
            d.clock+=MAX_ABOARD-1;
            f.checkAboard(d);check(c.state==ABOARD);
            boolean intercepted=scenario==1;
            if(scenario==2){d.clock++;f.checkAboard(d);}
            else if(scenario==3){
                var failed=LiftFlight.class.getDeclaredField("failedStage");
                failed.setAccessible(true);failed.setBoolean(f,true);
                f.checkAboard(d);
            }else f.settleAboard(intercepted,d.clock);
            check(released.state==FALLING && c.state==(intercepted?LOST:LANDED));
            var saved=LiftCargo.load(c.tag());
            check(new CampaignLift().advance(null,d,saved,0) && !u.awaitingLift);
            check(intercepted ? u.destroyed && "airlift_lost".equals(u.diagnostic)
                    : u.alive() && u.pos.equals(pad));
        }
        String world="test:flight";
        ShipDamageLedger.note(world,99,8,0,"","",ShipDamageKind.SINK,0);
        check(!ShipDamageLedger.sunkSince(world,8,100,300));
        ShipDamageLedger.note(world,140,8,0,"","",ShipDamageKind.SINK,0);
        check(ShipDamageLedger.sunkSince(world,8,100,300));
        check(!ShipDamageLedger.sunkSince(world,7,100,300));
        System.out.println("SiegeLiftChecks PASS "+count);
    }
}
