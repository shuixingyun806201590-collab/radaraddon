package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** Offline checks of the director samples, save migration and actual per-hull admission gates. */
public final class EncounterChecks {
    private static int count;
    private static void check(boolean pass,String message){
        count++;
        if(!pass)throw new AssertionError(message);
    }
    static CampaignUnit add(CampaignSavedData d,CampaignKind k,long id){
        var u=new CampaignUnit(UUID.randomUUID(),d.allocate(),32,0,k,Vec3.ZERO);
        u.task="ENGAGE";u.shipId=id;u.representation="LIVE";d.add(u);
        return u;
    }
    private static void migration(){
        var c=new CampaignConfig();
        var t=c.save();t.putInt("cfg_ver",7);
        t.putDouble("recovery",3600);t.putDouble("capture_hold",7200);
        t.putDouble("live_limit",6);t.putDouble("bomber_cap",1);t.putDouble("reinforcement_cooldown",1800);
        c.load(t);
        check(c.get("recovery")==1800&&c.get("capture_hold")==750&&c.get("reinforcement_cooldown")==240,"campaign timers");
        check(c.get("live_limit")==8&&c.get("bomber_cap")==2&&c.get("ground_armor_cap")==3,"new caps");
        check(c.get("air_active_minutes")==30&&c.get("air_rest_minutes")==30&&c.ticks("air_respawn_grace")==7200,"air defaults");
        var site=new CampaignSite();
        long wave=CampaignSiege.waveTicks(site,c.ticks("capture_hold"));
        check(wave==15000&&wave*CampaignSiege.WAVES==75000,"five 750 second waves");
        site.wave=1;
        check(CampaignFront.pick(site,false,0,CampaignSiege.ROLE_AIR)==0,"air intercept preferred");
        check(CampaignFront.pick(site,false,0,CampaignSiege.ROLE_AIR,1)==2,"unavailable fighter does not starve helicopters");
        site.fast=true;
        check(CampaignSiege.waveTicks(site,c.ticks("capture_hold"))==3600,"accelerated scenario unchanged");
        t.putDouble("recovery",2450);c.load(t);check(c.get("recovery")==2450,"custom saved value");
        c.set("recovery",3600);c.load(c.save());check(c.get("recovery")==3600,"do not migrate twice");
        check(!c.set("air_active_minutes",36)&&!c.set("air_respawn_grace",299)&&!c.set("reinforcement_budget",1.5),"invalid tuning");
        var d=new CampaignSavedData();
        for(int id:new int[]{20,32}){
            var n=new CampaignNode();n.id=id;if(id==32)n.zone=3;n.reinforcementBudget=6;n.dispatched=5;d.nodes.put(id,n);
        }
        for(int id:new int[]{20,32,899,999,Integer.MAX_VALUE}){
            int group=CampaignRuntime.reinforcementGroup(id);
            check(group!=FrontHelicopters.GROUP && group>-1000,"node alias in a mission group "+id);
        }
        var u=add(d,CampaignKind.HELI,75);
        var read=CampaignSavedData.load(d.save(new CompoundTag()));
        check(read.nodes.size()==2&&read.nodes.get(20).zone==0&&read.nodes.get(32).zone==3&&read.nodes.get(32).dispatched==5&&read.units.get(u.id).node==32,"high IDs/large wave count");
    }
    private static void delivery(){
        var d=new CampaignSavedData();
        var node=new CampaignNode();node.id=32;d.nodes.put(node.id,node);
        var convoy=new CampaignConvoy();convoy.mission=node.id;
        var truck=add(d,CampaignKind.ARMOR,51);
        convoy.vehicles.add(new CampaignConvoyVehicle(truck,0));
        node.relief=-2;node.disabled=true;node.recoverAt=node.pacRepairAt=d.config.ticks("recovery");
        d.clock=6000;
        ReliefColumn.delivery(null,d,convoy);
        check(node.relief==-3&&node.recoverAt==36000&&node.pacRepairAt==36000,"inbound convoy cannot shorten recovery");
        truck.destroyed=false;truck.hp=1;node.disabled=false;node.relief=-2;node.pacRepairAt=-1;
        d.clock=50000;node.pacEmptyAt=44000;
        ReliefColumn.delivery(null,d,convoy);
        check(node.pacEmptyAt==29000&&node.relief==-3,"resupply still speeds up reloading");
    }
    private static void altitude(){
        CampaignConfig c=new CampaignConfig();
        var o=new FrontObservation();
        o.sample(0,c,1,180,40,true,true,false);
        check(o.ground&&o.heli&&!o.cap,"tree top");
        for(int time=20;time<=400;time+=20){
            o.sample(time,c,1,620,500,true,true,false);
            check(!o.ground&&o.cas&&o.cap&&!o.heli,"pop-up "+time);
        }
        o.sample(420,c,1,700,500,true,true,false);
        check(!o.cas&&!o.cap,"left front");
        for(int i=0;i<=60;i+=20){
            o.sample(440+i,c,1,620,500,true,true,false);
            check(!o.ground&&o.cas==(i==60),"straight crossing "+i);
        }
        o.sample(520,c,2,500,500,true,true,true);check(o.cas,"dive / active sight");
        o.sample(540,c,2,640,510,true,true,false);check(o.cas,"active sight grace on level-out");
        o.sample(550,c,2,640,651,true,false,true);check(!o.cas&&o.cap,"ceiling");
        o.sample(560,c,2,390,60,true,false,false);
        check(o.heli&&o.cas&&!o.cap&&!o.ground,"low rotorcraft");
        o.sample(580,c,2,390,151,true,false,false);check(!o.heli,"no new low patrol");
        o.sample(600,c,2,390,180,true,false,false);check(FrontHelicopters.low(o.agl),"in-range reaction");
        o.sample(620,c,3,390,500,true,true,false);check(!o.cas,"memory isolated by zone");
    }
    private static void seats(){
        var d=new CampaignSavedData();
        for(int i=0;i<2;i++)add(d,CampaignKind.FIGHTER,i+1);
        check(AirCommand.free(d)==3&&CampaignShell.hasSlot(d,CampaignKind.FIGHTER),"three default seats left");
        check(d.config.set("fighter_cap",2),"custom two-seat limit");
        check(CampaignRuntime.room(d,CampaignKind.FIGHTER)==0&&CampaignRuntime.room(d,CampaignKind.HELI)==2,"independent commitments");
        check(!CampaignShell.hasSlot(d,CampaignKind.FIGHTER)&&CampaignShell.hasSlot(d,CampaignKind.HELI),"independent physical allowance");
        add(d,CampaignKind.HELI,3);
        var heli=add(d,CampaignKind.HELI,4);
        check(!CampaignShell.hasSlot(d,CampaignKind.HELI),"rotor quota");
        add(d,CampaignKind.BOMBER,5);add(d,CampaignKind.BOMBER,6);
        check(d.encounters.armorRoom()==2,"shared cap");
        add(d,CampaignKind.ARMOR,7);add(d,CampaignKind.ARMOR,8);
        check(!d.encounters.admitArmor()&&CampaignShell.physics(d)==8&&!CampaignShell.hasSlot(d,CampaignKind.SHIP),"full");
        heli.shell=true;
        check(CampaignShell.physics(d)==7&&CampaignShell.hasSlot(d,CampaignKind.HELI),"static frees one");
        add(d,CampaignKind.ARMOR,9);
        check(!CampaignShell.hasSlot(d,CampaignKind.HELI),"shell cannot release into full budget");
        for(int i=1;i<=24;i++){
            d=new CampaignSavedData();d.config.set("live_limit",i);
            for(int j=0;j<40;j++){
                var k=switch(j%5){case 0->CampaignKind.FIGHTER;case 1->CampaignKind.HELI;
                    case 2->CampaignKind.ARMOR;case 3->CampaignKind.BOMBER;default->CampaignKind.SHIP;};
                if(k==CampaignKind.ARMOR?d.encounters.admitArmor():CampaignShell.hasSlot(d,k))add(d,k,j+1);
                check(CampaignShell.physics(d)<=i,"aggregate physical budget");
            }
            check(CampaignShell.physics(d)==Math.min(20,i),"allocated by kind "+i);
        }
    }
    public static void main(String[] args){
        migration();delivery();altitude();seats();
        System.out.println("EncounterChecks OK "+count);
    }
}
