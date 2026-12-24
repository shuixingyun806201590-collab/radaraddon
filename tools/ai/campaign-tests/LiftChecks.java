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
        var tank=new CampaignUnit(UUID.randomUUID(),CampaignSavedData.PREFIX|6,0,1,CampaignKind.T72,one.pad);
        check(!CampaignUnit.load(tank.save()).awaitingLift);
        tank.awaitingLift=true;check(CampaignUnit.load(tank.save()).awaitingLift);
        for(int i=0;i<1000;i++)check(glide(i*.001)<=glide((i+1)*.001));
        check(crossed(-4,0,5));check(!crossed(5,80,5));check(!crossed(-12,1,5));
        System.out.println("CampaignLift OK: "+steps+" checks");
    }
}
