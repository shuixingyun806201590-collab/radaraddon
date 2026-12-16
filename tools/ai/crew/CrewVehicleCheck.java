package com.yourname.radaraddon.crew;

import java.util.Set;
import java.util.UUID;

/** Standalone server policy checks. No game, network, or saves needed. */
public final class CrewVehicleCheck {
    private static int count;
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("failed vehicle check "+(count+1));
        count++;
    }
    public static void main(String[] args) {
        UUID owner=UUID.randomUUID(), officer=UUID.randomUUID(), rider=UUID.randomUUID();
        UUID driver=UUID.randomUUID(), npc=UUID.randomUUID(), buyer=UUID.randomUUID();
        CrewVehicle v=new CrewVehicle(UUID.randomUUID(),owner);
        CrewVehicle clone=new CrewVehicle(UUID.randomUUID(),owner);
        check(!v.id.equals(clone.id) && v.manages(owner) && !v.member(rider));
        check(!v.accept(rider) && !v.invite(rider,officer));
        check(v.invite(owner,officer) && !v.member(officer) && v.accept(officer));
        check(!v.manages(officer) && !v.rank(officer,officer));
        check(v.rank(owner,officer) && v.manages(officer));
        check(!v.remove(officer,owner) && !v.remove(officer,officer));
        check(v.invite(officer,rider) && v.accept(rider));
        check(!v.enlist(officer,npc,rider) && !v.commissioned);
        check(v.enlist(rider,npc,rider) && v.commissioned && !clone.commissioned);
        check(!v.release(buyer,npc) && v.release(officer,npc));
        check(!v.enlist(officer,npc,rider) && v.enlist(rider,npc,rider));
        check(v.rank(owner,officer) && v.member(officer) && !v.manages(officer));
        check(!v.remove(officer,rider) && v.remove(owner,rider));
        check(v.invite(owner,driver));
        v.options.put("seat/slot",2); v.paired.add(clone.id); v.rides=false;
        v.transfer(buyer);
        check(v.manages(buyer) && !v.member(owner) && !v.member(officer) && !v.accept(driver));
        check(v.paired.isEmpty() && v.recruits.isEmpty() && !v.commissioned && !v.rides && v.options.get("seat/slot")==2);

        CrewDriveLease lease=new CrewDriveLease();
        Set<UUID> all=Set.of(rider,driver,officer);
        check(lease.choose(null,null,all,null)==null);
        check(lease.choose(null,officer,all,rider)==officer);
        check(lease.choose(null,null,all,rider)==rider);
        check(lease.choose(null,officer,all,null)==rider);
        check(lease.choose(null,officer,all,officer)==officer);
        check(lease.choose(null,null,all,rider)==rider);
        check(lease.choose(driver,officer,all,officer)==driver && lease.temporary==null);
        check(lease.choose(null,null,all,rider)==rider);
        check(lease.choose(null,null,Set.of(officer),null)==null);
        CrewDriveIntent input=CrewDriveIntent.ZERO;
        for(int i=0;i<24;i++) input=lease.input(input,1,0,false,5.0);
        check(input.throttle()==1 && input.brake()==0);
        for(int i=0;i<40;i++) {
            input=lease.input(input,-1,0,false,2);
            check(input.throttle()==0 && input.brake()==1);
        }
        for(int i=0;i<4;i++) check(lease.input(input,-1,0,false,.1).brake()==1);
        check(lease.input(input,-1,0,false,.1).throttle()<0);
        check(lease.input(input,-1,1,true,0).brake()==1 && lease.stopped==0);
        check(lease.input(input,-1,1,false,Double.NaN).brake()==1);
        check(lease.input(input,1,1,false,0).steerRight()<0);
        System.out.println("Vehicle policy: "+count+" checks passed");
    }
}
