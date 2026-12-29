package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.campaign.FrontHelicopters.*;
import static com.yourname.radaraddon.ai.tac.FrontHeliWeapons.*;

public final class HeliLayerChecks {
    static int checks;
    static void check(boolean ok,String why){checks++;if(!ok)throw new AssertionError(why);}
    static CampaignUnit unit(long seq,CampaignKind kind){
        var u=new CampaignUnit(UUID.randomUUID(),CampaignSavedData.PREFIX|seq,0,0,kind,Vec3.ZERO);
        u.task="REINFORCE";u.reinforcement=true;
        return u;
    }
    public static void main(String[] args){
        var hse=new FrontObservation();
        var cfg=new CampaignConfig();
        hse.sample(20,cfg,0,400,60,true,false,false);
        check(hse.heli,"hovering helicopter at 60m requests patrol");
        hse.sample(40,cfg,0,400,150,true,true,false);
        check(hse.heli,"low fast aircraft requests patrol");
        hse.sample(60,cfg,0,400.1,60,true,false,false);
        check(!hse.heli,"outside front");
        hse.sample(80,cfg,0,100,180,true,false,false);
        check(!hse.heli,"reply band cannot spawn a new flight");
        hse.sample(100,cfg,0,210,0,false,false,false);
        check(hse.heli,"ground support");
        hse.sample(120,cfg,0,210,90,false,false,false);
        check(!hse.heli,"no vehicle in the air");
        for(int i=0;i<=POD;i++){
            int total=POD-i+SHORT;
            check(rocketsLeft(total,0)==POD-i&&shortLeft(total,0)==SHORT,"pod preserves short round");
            check(rocketsLeft(total-1,1)==POD-i&&shortLeft(total-1,1)==0,"no extra missile on rebind");
        }
        check(responds(60,380,false),"player helicopter in the low layer");
        check(responds(150,400,false),"low aircraft at edge");
        check(responds(180,ALERT,false),"last low meter");
        check(!responds(180.01,ALERT,false),"do not pursue climbs");
        check(!responds(90,ALERT+1,false),"local alert only");
        check(responds(231,ALERT+1,true),"reply after detecting incoming fire");
        check(!responds(231,REPLY+1,true),"no global retaliation");
        check(!responds(Double.NaN,65,true)&&!responds(-1,65,true),"unknown altitude");
        check(incoming(new Vec3(39,1,0),new Vec3(-7,0,0)),"directional near miss");
        check(!incoming(new Vec3(39,1,0),new Vec3(7,0,0)),"departing shot");
        check(!incoming(new Vec3(39,20,0),new Vec3(-7,0,0)),"unrelated crossfire");
        Vec3 above=new Vec3(90,180,0);
        check(dive(270,above,new Vec3(-80,-27,0)),"high fast dive");
        check(!dive(270,above,new Vec3(80,-27,0)),"departing");
        check(!dive(270,above,new Vec3(-80,0,0)),"level cruise");
        check(!dive(270,above,new Vec3(-8,-12,0)),"slow descent");
        check(!dive(60,above,new Vec3(-80,-27,0)),"already in low combat");
        Vec3 front=new Vec3(120,90,320);
        for(int i=0;i<360;i++){
            Vec3 dir=new Vec3(Math.sin(Math.toRadians(i)),0,Math.cos(Math.toRadians(i)));
            Vec3 axis=axis(front,front.subtract(dir.scale(30)),front);
            Vec3 start=entry(front,axis);
            check(axis.dot(dir)>.999,"approach on enemy side");
            check(start.distanceTo(front.add(dir.scale(LINE)))>CampaignRuntime.SPAWN_MIN_AIR,"no on-top spawn");
            for(int alt=-40;alt<=700;alt+=20){
                var goal=tail(front.add(0,alt,0),dir.scale(75),front.y);
                check(goal.y>=front.y+55&&goal.y<=front.y+115,"ground-relative altitude clamp");
                check(goal.subtract(front).dot(dir)<-54,"follow behind");
            }
        }
        var d=new CampaignSavedData();
        d.add(unit(1,CampaignKind.FIGHTER));d.add(unit(2,CampaignKind.FIGHTER));
        check(CampaignRuntime.room(d,CampaignKind.HELI)==2,"independent helicopter cap");
        var h=unit(3,CampaignKind.HELI);h.group=GROUP;h.ammo=13;h.decoys=7;h.bvr=1;
        check(managed(h) && !CampaignFront.siegeUnit(h) && available(h),"separate from siege");
        d.add(h);
        check(CampaignRuntime.room(d,CampaignKind.HELI)==1,"ground support uses one slot");
        check(CampaignRuntime.room(d,CampaignKind.FIGHTER)==0,"fighter cap unaffected");
        h.shipId=37;h.representation="LIVE";
        attacked(h,100,UUID.randomUUID());
        check(!permits(h,0)&&!permits(h,13),"a hit does not license blind fire");
        var restored=CampaignUnit.load(h.save());
        check(managed(restored)&&restored.heliLayer==null&&restored.ammo==13&&restored.decoys==7
                &&shortLeft(restored.ammo,restored.bvr)==0,"reload");
        check(!permits(restored,0),"reload requires reacquisition");
        h.shell=true;check(!available(h),"no shell attack");h.shell=false;
        h.task="RETURN";check(!available(h)&&CampaignRuntime.room(d,CampaignKind.HELI)==2,"release on return");
        h.task="SUPPLY";check(!available(h),"transport has its own flight owner");
        h.task="ENGAGE";h.fuel=60;check(!available(h),"fuel reserve");
        h.fuel=200;h.destroyed=true;check(!available(h),"wreck");
        System.out.println("HeliLayerChecks "+checks+" passed");
    }
}
