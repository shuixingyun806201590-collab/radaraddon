package com.yourname.radaraddon.campaign;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Offline regression for campaign-time windows, node ids, inventory and whole-flight ownership. */
public final class AirCycleChecks {
    private static int total;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        total++;
    }
    private static CampaignNode node(CampaignSavedData d,int id){
        var n=new CampaignNode();
        n.id=id;n.zone=0;n.type="PAC";n.pos=new Vec3(id*400,72,0);d.nodes.put(id,n);return n;
    }
    private static void cycle(){
        var d=new CampaignSavedData();var cfg=d.config;var c=d.air.cycle;
        check(c.active()&&c.remaining(0,cfg)==36000,"default active");
        check(c.advance(0,cfg)==null,"start");
        check(c.advance(34799,cfg)==null,"not yet");
        check(c.advance(34800,cfg)!=null,"one minute notice");
        var next=new AirActivityCycle();next.load(c.save());
        check(next.advance(35999,cfg)==null&&next.remaining(35999,cfg)==1,"no second notice on reload");
        check(next.advance(36000,cfg)!=null&&!next.active(),"automatic stand-down");
        next.load(next.save());
        check(!next.active()&&next.remaining(36000,cfg)==36000,"rest across reload");
        check(next.advance(70800,cfg)!=null&&next.advance(71999,cfg)==null,"return notice");
        check(next.advance(72000,cfg)!=null&&next.active(),"restart");
        check(cfg.set("air_rest_minutes",25)&&cfg.set("air_active_minutes",35),"allowed periods");
        next.change(false,72111,cfg);
        check(!next.active()&&next.remaining(72111,cfg)==30000,"manual rest");
        next.change(true,72112,cfg);
        check(next.active()&&next.remaining(72112,cfg)==42000,"manual active");
        check(!cfg.set("air_active_minutes",24)&&!cfg.set("air_rest_minutes",36),"period bounds");
        check(!cfg.set("air_respawn_grace",299)&&!cfg.set("air_respawn_grace",481),"respite bounds");
        for(int i=0;i<64;i++){
            boolean duty=(i&1)!=0,protectedPlayer=(i&2)!=0,covered=(i&4)!=0,high=(i&8)!=0;
            int free=i>>4;
            check(AirRules.cap(duty,high?200:199.99,protectedPlayer,covered,free)==
                    (duty&&!covered&&!protectedPlayer&&high&&free>=2),"duty/altitude/coverage/seats "+i);
        }
        check(!AirRules.cap(true,Double.NaN,false,false,2),"unknown height");
    }
    private static void coverage(){
        var d=new CampaignSavedData();var n=node(d,32);
        var radar=CampaignRuntime.newUnit(d,n,CampaignKind.RADAR,n.pos);
        var launcher=CampaignRuntime.newUnit(d,n,CampaignKind.PAC2,n.pos);
        double r=d.config.get("threat_pac");
        var p=n.pos.add(0,200,0);
        check(Airspace.ready(d,n,n.pos.add(r,0,0)),"range inclusive");
        check(!Airspace.ready(d,n,n.pos.add(r,.5,0)),"slant range");
        check(Airspace.ready(d,n,p),"ground owns target");
        radar.radiating=false;check(!Airspace.ready(d,n,p),"not radiating");radar.radiating=true;
        radar.destroyed=true;check(!Airspace.ready(d,n,p),"no radar");radar.destroyed=false;
        n.pacRepairAt=1;check(!Airspace.ready(d,n,p),"under repair");n.pacRepairAt=-1;
        n.pacEmptyAt=1;check(!Airspace.ready(d,n,p),"reloading");n.pacEmptyAt=-1;
        n.radarOffline=true;check(!Airspace.ready(d,n,p),"offline site");n.radarOffline=false;
        n.occupied=5;check(!Airspace.ready(d,n,p),"captured");n.occupied=-1;
        launcher.ammo=0;check(!Airspace.ready(d,n,p),"out of rounds");
        var reserve=CampaignRuntime.newUnit(d,n,CampaignKind.PAC3,n.pos);
        check(Airspace.ready(d,n,p),"other launcher");
        reserve.retired=true;check(!Airspace.ready(d,n,p),"retired launchers do not count");
        var incoming=CampaignRuntime.newUnit(d,n,CampaignKind.FIGHTER,p);
        incoming.air=new AirMission();
        var sector=new Airspace(false,n.pos);
        check(CampaignFront.flat(n.pos,sector.orbit(d,incoming))>r,"wait outside envelope");
        var site=new CampaignSite();site.pos=n.pos;site.state=CampaignSite.CONTESTED;
        d.sites.add(site);check(!Airspace.owned(d,p),"unresolved objective is not a refuge");
        site.state=CampaignSite.CAPTURED;
        check(Airspace.owned(d,p),"captured site");
        var b=new AirBase(2,5,30,70,75,1,0,1200);d.air.bases.put(b.slot,b);
        check(!Airspace.owned(d,b.start()),"enemy airbase");
        b.state=AirRules.TAKEN;
        check(Airspace.owned(d,b.start())&&!Airspace.owned(d,b.start().add(1300,200,0)),"runway area");
    }
    private static void flight(int id,int roll){
        var d=new CampaignSavedData();d.clock=500;
        var n=node(d,id);
        var b=new AirBase(0,5,30,70,75,1,0,1200);d.air.bases.put(b.slot,b);
        UUID owner=UUID.randomUUID(),other=UUID.randomUUID();
        n.radarOffline=true;d.air.losses.observe(d,n,owner);
        check(d.air.save().getList("nodeLost",10).size()==1,"loss event "+id);
        d.air.load(d.air.save());
        check(d.air.save().getList("nodeLost",10).getCompound(0).getInt("node")==id,"loss persisted "+id);
        b=d.air.bases.get(b.slot);
        check(d.air.intercept(d,n,b,n.pos,owner,1,roll),"dispatch "+id);
        check(d.air.readyAt(id)==6500,"cooldown "+id);
        check(!b.ready(d.clock)&&d.units.size()==2,"two real orders");
        var planes=new ArrayList<>(d.units.values());var lead=planes.get(0);var wing=planes.get(1);
        check(lead.air.flight==wing.air.flight&&lead.air.departure<wing.air.departure,"launch sequence");
        check(lead.blueprint.endsWith("FOX3")&&wing.blueprint.endsWith("FOX2")&&wing.ace==(roll<15),"fixed racks and rank");
        check(b.stock[0]==(roll<15?7:6)&&b.stock[1]==(roll<15?1:2),"spend actual stock");
        lead.air.holding=wing.air.defense=true;
        check(AirMission.read(lead.air.save()).holding&&AirMission.read(wing.air.save()).defense,"in-flight role reload");
        lead.air.holding=wing.air.defense=false;
        check(AirCommand.free(d)==3&&CampaignRuntime.room(d,CampaignKind.HELI)==2,"independent slots");
        check(!d.air.intercept(d,n,b,n.pos,owner,1,roll),"no duplicate");
        lead.destroyed=true;d.air.settle(d);
        check(!d.air.resting(owner,d.clock)&&AirCommand.free(d)==4,"wing still in the air");
        var restored=d.air.save();
        d.air.load(restored);
        check(d.air.readyAt(id)==6500&&d.air.readyAt(id+1)==0,"cooldown reload");
        if(roll<15){wing.air.assigned=null;wing.task="RETURN";}else d.units.clear();
        d.air.settle(d);
        check(d.air.resting(owner,7699)&&!d.air.resting(owner,7700)&&!d.air.resting(other,7699),"one player, 360 seconds");
        d.air.load(d.air.save());
        d.clock=7699;d.air.settle(d);b=d.air.bases.get(0);
        check(!d.air.intercept(d,n,b,n.pos,owner,2,88),"no wave during respite");
        d.clock=7700;d.air.cycle.change(false,d.clock,d.config);
        check(!d.air.intercept(d,n,b,n.pos,owner,2,88),"stand-down");
        d.air.cycle.change(true,d.clock,d.config);
        check(d.air.intercept(d,n,b,n.pos,owner,2,88),"ready after respite");
        check(AirCommand.bomberSeats(d,b)==2,"bomber seats");
        d.air.launch(d,n,b,d.allocate(),0,AirMission.ARM,-1,n.pos,null,"test",2);
        check(AirCommand.bomberSeats(d,b)==1,"reserve special seat");
        d.air.launch(d,n,b,d.allocate(),0,AirMission.SUPPORT,-1,n.pos,null,"test",2);
        check(CampaignRuntime.room(d,CampaignKind.HELI)==1,"transport occupies helicopter seat");
        check(AirCommand.localDefense(b,b.start().add(1000,0,0))
                &&!AirCommand.localDefense(b,b.start().add(1001,0,0)),"capital perimeter");
    }
    private static void capacity(){
        var cfg=new CampaignConfig();
        check(cfg.get("fighter_cap")==5 && cfg.save().getInt("cfg_ver")==9,"new campaign");
        for(int version:new int[]{0,7,8,9})for(int prior:new int[]{1,2,4,7}){
            var t=new CompoundTag();t.putInt("cfg_ver",version);t.putDouble("fighter_cap",prior);
            var d=new CampaignSavedData();d.config.load(t);
            int expected=version<9&&prior==2?5:prior;
            check(d.config.get("fighter_cap")==expected,"migrate default only");
            cfg.load(d.config.save());
            check(cfg.get("fighter_cap")==expected && AirCommand.free(d)==Math.min(expected,5),"stored vs effective cap");
        }
        var full=new CampaignSavedData();
        for(int i=1;i<=5;i++){
            var live=CampaignRuntime.newUnit(full,node(full,i),CampaignKind.FIGHTER,Vec3.ZERO);
            live.representation="LIVE";live.shipId=i;live.task=i%2==0?"RETURN":"EGRESS";
            check(AirCommand.free(full)==5-i && CampaignShell.hasSlot(full,CampaignKind.FIGHTER)==(i<5),"physical quota "+i);
        }
        var d=new CampaignSavedData();var n=node(d,1);
        for(String task:List.of("PATROL","REINFORCE","RAID","EGRESS","RETURN")){
            var u=CampaignRuntime.newUnit(d,n,CampaignKind.FIGHTER,n.pos);
            u.task=task;
            if(task.equals("RETURN")){u.shipId=41;u.representation="LIVE";}
            check(AirCommand.free(d)==5-d.units.size(),"counts "+task);
        }
        check(CampaignRuntime.aliveFighters(d)==5&&AirCommand.activeFlights(d)==0,"all five, no airport flight");
        var b=new AirBase(0,1,0,80,0,1,0,1000);
        check(!d.air.pair(99,d,n,b,0,n.pos,null)&&b.stock[0]==8,"no escort above cap");
    }
    private static void directions(int gap){
        var d=new CampaignSavedData();d.clock=100;
        var a=node(d,1);var b=node(d,8);var c=node(d,11);
        var base=new AirBase(0,1,0,80,0,1,0,1000);
        if(gap==130)base.state=AirRules.DAMAGED;
        var p=new Vec3(10,300,10);var q=p.add(950,0,0);
        var one=UUID.randomUUID();var two=UUID.randomUUID();var three=UUID.randomUUID();
        check(d.air.anchor(d,0,p)==a&&d.air.anchor(d,0,q)==a,"both nearest to same node");
        check(d.air.intercept(d,a,base,p,one,1,99)&&AirCommand.free(d)==3,"first pair");
        check(d.air.anchor(d,0,q)==b,"skip cooling nearest");
        check(!d.air.intercept(d,b,base,q,two,1,99)&&base.nextLaunch==100+2*gap,"runway reserved");
        d.clock=base.nextLaunch;
        check(!d.air.intercept(d,b,base,p.add(949,0,0),two,1,99),"same direction");
        check(!d.air.intercept(d,b,base,q,one,1,99),"same pilot");
        check(CampaignFront.flat(AirCommand.coarse(p),AirCommand.coarse(q))<950,"coarse cells overlap");
        check(d.air.intercept(d,b,base,q,two,1,99)&&AirCommand.free(d)==1,"second direction at 950");
        check(AirCommand.activeFlights(d)==2,"two flights");
        var planes=new ArrayList<>(d.units.values());
        for(int i=0;i<4;i++){
            var u=planes.get(i);
            check(u.air.departure==100+i*gap,"staggered departure "+i);
            check(AirRoute.runwayFree(d,u)==(i==0),"runway occupancy "+i);
            var m=AirMission.read(u.air.save());
            check(m.spacingPoint().equals(i<2?p:q)&&m.area.equals(AirCommand.coarse(m.spacingPoint())),"spacing persists, route stays coarse");
        }
        d.clock=base.nextLaunch;
        check(!d.air.intercept(d,c,base,c.pos,three,1,99)&&!d.air.pair(99,d,c,base,0,c.pos,null)
                &&base.stock[0]==4&&base.nextLaunch==d.clock&&d.air.readyAt(c.id)==0,"third pair rejected atomically");
        planes.get(0).task="RETURN";planes.get(1).task="EGRESS";
        check(AirCommand.activeFlights(d)==1&&AirCommand.free(d)==1&&!d.air.intercept(d,c,base,c.pos,three,1,99),"returning aircraft occupy seats");
        var spare=CampaignRuntime.newUnit(d,a,CampaignKind.FIGHTER,p);
        check(AirCommand.free(d)==0,"single aircraft takes last seat");
        planes.get(0).retired=true;planes.get(1).destroyed=true;
        check(AirCommand.free(d)==2&&d.air.intercept(d,c,base,c.pos,three,1,99),"reopen at three");
        check(CampaignRuntime.aliveFighters(d)==5&&d.air.anchor(d,0,q)==a,"five total and nearest fallback");
        spare.retired=true;planes.get(2).hp=0;
        d.clock=d.air.readyAt(a.id);
        check(d.air.anchor(d,0,q)==a&&d.air.intercept(d,a,base,p,one,1,99),"one survivor releases pair quota");
        check(CampaignRuntime.aliveFighters(d)==5,"survivor keeps its seat");
    }
    public static void main(String[] args){
        capacity();directions(65);directions(130);
        var d=new CampaignSavedData();var old=new CompoundTag();
        var pac=new long[16];pac[0]=99;pac[15]=123;old.putLongArray("pac",pac);
        d.air.load(old);d.air.reserve(-1,900);d.air.reserve(32,1000);d.air.reserve(20,555);
        var saved=d.air.save();check(!saved.contains("pac"),"legacy array migrated");
        d.air.load(saved);
        check(d.air.readyAt(-1)==0&&d.air.readyAt(0)==99&&d.air.readyAt(15)==123
                &&d.air.readyAt(20)==555&&d.air.readyAt(32)==1000,"old and expanded ids");
        d.clock=9000;
        var n=node(d,20);var b=new AirBase(0,1,0,80,0,1,0,1000);
        var owner=UUID.randomUUID();
        for(int i=0;i<2;i++)CampaignRuntime.newUnit(d,n,CampaignKind.HELI,n.pos).task="REINFORCE";
        check(!d.air.intercept(d,n,b,n.pos,owner,3,5)&&d.units.size()==2&&Arrays.equals(b.stock,AirRules.CAP),"full transport quota is atomic");
        d.units.clear();
        b.stock[0]=0;
        check(!d.air.intercept(d,n,b,n.pos,owner,1,5)&&d.units.isEmpty(),"no half formation");
        cycle();coverage();flight(20,0);flight(32,99);
        System.out.println("PASS "+total+" air cycle / IADS checks");
    }
}
