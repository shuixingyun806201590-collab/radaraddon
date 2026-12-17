package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import java.util.*;

public class AirportChecks {
    static int checks;
    static void ok(boolean cond){if(!cond)throw new AssertionError("check "+checks);checks++;}
    public static void main(String[] args){
        for(int i=0;i<=60;i++){
            ok(AirRules.status(false,i)==(i<3?0:i<12?1:2));
            ok(AirRules.status(true,i)==3);
        }
        for(int n=0;n<=2;n++)for(int time=0;time<12001;time+=100){
            ok(!AirRules.dispatch(false,n,time,6000,false));
            ok(AirRules.dispatch(true,n,time,6000,false)==(n<2&&time>=6000));
            ok(!AirRules.dispatch(true,n,time,6000,true));
        }
        for(int p=0;p<200;p++)ok(AirRules.speed(true,true,p*.01)<=150);
        var d=new CampaignSavedData();
        d.clock=1800;
        var r=new CampaignRegion();
        r.x=new double[]{-8000,8000,8000,-8000};r.z=new double[]{-8000,-8000,8000,8000};
        d.regions.add(r);
        var n=new CampaignNode();n.type="PAC";n.id=1;n.pos=new Vec3(0,65,1800);
        var n2=new CampaignNode();n2.type="PAC";n2.id=2;n2.pos=new Vec3(-3200,65,-2000);
        n.zone=n2.zone=0;d.nodes.put(n.id,n);d.nodes.put(n2.id,n2);
        ok(AirCommand.local(d,n.pos)==n);
        ok(AirCommand.local(d,n2.pos)==n2);
        ok(AirCommand.local(d,new Vec3(8200,90,0))==null);
        var id=UUID.randomUUID();
        AirBase b=new AirBase(0,21,-1200,84,2530,1,0,1000);
        d.air.bases.put(0,b);
        ok(d.air.pair(45,d,n,b,-1,n.pos,id));
        ok(!b.ready(d.clock));
        var units=new ArrayList<>(d.units.values());
        var lead=units.get(0);var wing=units.get(1);
        ok(lead.blueprint.endsWith("FOX3")&&wing.blueprint.endsWith("FOX2"));
        ok(wing.air.flight==lead.air.flight&&wing.air.departure>lead.air.departure);
        ok(lead.hostile==null&&wing.hostile==null&&AirCommand.busy(d,id,null,null));
        ok(b.stock[0]==6&&b.stock[1]==2);
        ok(AirRules.restore(6,0,d.clock+12000,b.replenish[0])==7);
        ok(AirRules.restore(6,0,d.clock+24000,b.replenish[0])==8);
        for(var u:units){
            d.clock=u.air.departure+35;
            int ticks=0;
            while(u.air.taxi()&&ticks++<200){
                ok(AirRoute.departure(null,d,u));d.clock++;
                ok(u.vel.length()<=150&&u.pos.x>=b.start().x&&u.pos.z==b.start().z);
            }
            ok(!u.air.taxi()&&u.pos.y>u.home.y+70);
        }
        ok(AirRoute.slot(d,wing)!=null);
        lead.destroyed=true;ok(AirRoute.slot(d,wing)==null);
        ok(d.air.pair(14,d,n,b,-1,n2.pos,UUID.randomUUID()));
        ok(b.stock[0]==5&&b.stock[1]==1);
        ok(d.units.values().stream().filter(u->u.ace&&u.blueprint.equals("default:FV-80")).count()==1);
        for(int i=0;i<3;i++)d.air.launch(d,n,b,45,i,AirMission.BOMBS,8,n2.pos,null,CampaignRuntime.BOMBER_RAID,2);
        d.air.launch(d,n,b,46,0,AirMission.ARM,8,n2.pos,null,CampaignSiege.BLUEPRINT[6],2);
        ok(b.stock[2]==2&&d.units.size()==8);
        for(var unit:d.units.values()){
            var x=CampaignUnit.load(unit.save());
            ok(x.air.flight==unit.air.flight&&x.air.role==unit.air.role&&x.air.departure==unit.air.departure);
            ok(x.air.area.equals(unit.air.area)&&x.air.runway.equals(unit.air.runway));
        }
        var old=lead.save();old.remove("airportOrder");
        ok(CampaignUnit.load(old).air==null);
        d.air.died(d,id);
        var round=new AirCommand();round.load(d.air.save());
        ok(round.save().equals(d.air.save()));
        var restored=round.bases.get(0);
        ok(restored.stock[2]==2&&restored.stock[0]==5&&restored.stock[1]==1);
        var empty=new AirCommand();empty.load(new CompoundTag());ok(empty.bases.isEmpty());
        for(int roll=0;roll<100;roll++){ok(AirRules.ace(1,roll)==(roll<15));ok(!AirRules.ace(0,roll));}
        System.out.println("PASS "+checks+" airport checks");
    }
}
