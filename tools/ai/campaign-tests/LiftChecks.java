package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.campaign.LiftRules.*;

/** Run against compileJava output plus the mapped development classpath. No server or level. */
public final class LiftChecks {
    static int steps;
    static void check(boolean ok){if(!ok)throw new AssertionError("step "+steps);steps++;}
    public static void main(String[] args){
        var one=new LiftCargo("F10/1",new Vec3(2,70,9));
        var two=new LiftCargo("F10/2",new Vec3(2,70,500));
        var trip=new LiftFlight(CampaignSavedData.PREFIX|5,UUID.randomUUID(),200,-1);
        trip.cargo.add(one);
        check(trip.accepts(two,-1,241));
        check(!trip.accepts(two,4,241));
        check(!trip.accepts(new LiftCargo("F10/3",one.pad),-1,241));
        check(trip.accepts(new LiftCargo("F10/3",one.pad.add(0,0,24)),-1,241));
        check(!trip.accepts(two,-1,260));
        check(!trip.accepts(new LiftCargo("F10/3",new Vec3(0,0,4700)),-1,201));
        trip.cargo.add(two);
        check(!trip.accepts(two,-1,241));
        check(shotDown(one.state)==LOST && shotDown(two.state)==LOST);
        trip.position=new Vec3(2,400,20);trip.dir=new Vec3(0,0,1);trip.zone=one.pad;
        one.release(trip.position,270);
        check(one.at(270,0).equals(trip.position));
        check(one.at(one.landing,0).equals(one.pad));
        check(one.landing==870);
        one.state=shotDown(one.state);two.state=shotDown(two.state);
        var reload=LiftFlight.load(trip.tag());
        check(reload.cargo.get(0).state==FALLING);
        check(reload.cargo.get(0).landing==870);
        check(reload.cargo.get(1).state==LOST);
        check(receipt(shotDown(LANDED))==1 && receipt(LOST)==-1 && receipt(FALLING)==0);
        var squad=new LiftCargo("P1",one.pad);squad.people=12;squad.owner=UUID.randomUUID();
        squad.release(trip.position,200);
        check(!squad.takeHit(0,12));check(squad.takeHit(0,8));check(squad.takeHit(11,20));
        check(survivors(12,LiftCargo.load(squad.tag()).dead)==10);
        var reserve=LiftCargo.load(squad.tag());
        check(!reserve.delivered(0,800) && reserve.waiting()==10 && reserve.retry==840);
        check(!reserve.delivered(6,840));
        reserve=LiftCargo.load(reserve.tag());
        check(reserve.waiting()==4 && reserve.retry==880);
        check(reserve.delivered(4,880) && reserve.waiting()==0);
        for(int i=1;i<11;i++)squad.casualty(i);
        check(squad.state==LOST);
        var tank=new CampaignUnit(UUID.randomUUID(),CampaignSavedData.PREFIX|6,0,1,CampaignKind.ARMOR,one.pad);
        check(!CampaignUnit.load(tank.save()).awaitingLift);
        tank.awaitingLift=true;check(CampaignUnit.load(tank.save()).awaitingLift);
        check(CityDefense.N90.equals(CampaignUnit.load(tank.save()).blueprint));
        tank.blueprint="radaraddon:t72";
        check(CityDefense.N90.equals(CampaignUnit.load(tank.save()).blueprint));
        tank.awaitingLift=false;
        check("radaraddon:t72".equals(CampaignUnit.load(tank.save()).blueprint));
        tank.awaitingLift=true;
        for(int degree=0;degree<360;degree++){
            double angle=Math.toRadians(degree);
            Vec3 dir=new Vec3(Math.sin(angle),0,Math.cos(angle));
            var early=ArmorDelivery.ramp(one.pad.add(dir.scale(12)),dir.x,dir.z,205);
            check(!armorWindow(one.pad.subtract(early).dot(dir),0,3.75));
            var tail=ArmorDelivery.ramp(one.pad.add(dir.scale(43)),dir.x,dir.z,205);
            check(tail.y==193 && one.pad.subtract(tail).horizontalDistance()<1e-6);
            check(armorWindow(one.pad.subtract(tail).dot(dir),0,3.75));
        }
        check(!armorWindow(0,37,3.75) && armorWindow(-13,1,3.75) && !armorWindow(-37,0,3.75));
        for(String model:new String[]{"n90m","n54","z90m"}){
            tank.blueprint="radaraddon:"+model;
            check(armorModel(model) && CampaignGroundTanks.hullModel(CampaignUnit.load(tank.save())).equals(model));
            check(!CampaignGroundTanks.usesLegacyWreck(tank));
            var hull=new LiftCargo("U"+tank.id,one.pad);
            hull.unit=tank.id;hull.release(new Vec3(2,170,9),123);
            hull.armor=new LiftArmor(UUID.randomUUID(),model,null,false,hull.ramp);
            hull.armor.ship=987;hull.armor.yaw=26.5;
            hull.armor.pack=new net.minecraft.core.BlockPos(28371000,120,28210000);
            var restored=LiftCargo.load(hull.tag());
            check(restored.armor.ship==987 && restored.armor.model.equals(model));
            check(restored.armor.yaw==26.5);
            check(restored.armor.token.equals(hull.armor.token) && restored.armor.pack.equals(hull.armor.pack));
            check(restored.state==FALLING && shotDown(restored.state)==FALLING);
            check(!restored.armor.front && restored.armor.team==null && restored.unit.equals(tank.id));
        }
        check(!armorModel("t72") && !armorModel("t72_lod2") && !armorModel("ifv8"));
        var slot=new LiftCargo("F55/2",one.pad);
        slot.owner=UUID.randomUUID();
        slot.armor=new LiftArmor(UUID.randomUUID(),"n54","ally",true,one.pad);
        slot.armor.ship=534;slot.state=LANDED;
        var restored=LiftCargo.load(slot.tag());
        check(restored.state==LANDED && restored.armor.ship==534 && restored.armor.front);
        check(restored.owner.equals(slot.owner)&&restored.armor.team.equals("ally"));
        for(int i=0;i<1000;i++)check(glide(i*.001)<=glide((i+1)*.001));
        check(crossed(-4,0,5));check(!crossed(5,80,5));check(!crossed(-12,1,5));
        System.out.println("CampaignLift OK: "+steps+" checks");
    }
}
