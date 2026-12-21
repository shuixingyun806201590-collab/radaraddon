package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import net.minecraft.nbt.CompoundTag;
import java.util.UUID;

/** Production drill geometry, remote combat and save data, without live chunk access. */
public final class DrillCheck {
    public static void main(String[] args){
        var edge=TrenchField.edge(-2300,130,true,1,73L);
        var sector=FrontSector.at(edge,edge.lo()+96);
        var drill=new TrenchField(edge,2);
        CompoundTag data=drill.save();
        assert TrenchField.load(data).edge.close();
        data.remove("compact");
        assert !TrenchField.load(data).edge.close();
        var reserve=new FrontReserve();
        var tanks=new FrontTanks();
        var sides=new FrontRoster[]{new FrontRoster(),new FrontRoster()};
        for(int n=0;n<5;n++){
            sides[0].watch.position(n,-2300+n,81,110);
            sides[1].watch.position(n,-2300+n,81,150);
        }
        for(int t=20;t<=400;t+=20)reserve.exercise(sector,sides,t,tanks);
        // The first volley can suppress the return volley. Preserve both
        // wounded survivors and casualties, even across a save mid-exchange.
        for(var r:sides){
            double hp=java.util.stream.IntStream.range(0,5).mapToDouble(r.watch::health).sum()-20*Long.bitCount(r.missing);
            assert hp>0 && hp<100 : hp;
        }
        assert (sides[0].missing|sides[1].missing)!=0;
        int initial=Long.bitCount(sides[0].missing)+Long.bitCount(sides[1].missing);
        for(int t=420;t<=1200;t+=20)reserve.exercise(sector,sides,t,tanks);
        assert Long.bitCount(sides[0].missing)+Long.bitCount(sides[1].missing)>initial;
        CompoundTag tag=new CompoundTag();
        tag.putUUID("owner",UUID.randomUUID());tag.putLong("clock",1200);
        tag.putBoolean("battle",true);tag.put("field",drill.save());
        for(int i=0;i<2;i++){
            var row=new CompoundTag();
            row.putLongArray("watch",sides[i].watch.save(1200));
            row.putLong("loss",sides[i].missing);tag.put("side"+i,row);
        }
        var saved=TrenchTest.load(tag).save(new CompoundTag());
        for(int i=0;i<2;i++){
            var row=saved.getCompound("side"+i);
            assert row.getLong("loss")==sides[i].missing;
            assert java.util.Arrays.equals(row.getLongArray("watch"),tag.getCompound("side"+i).getLongArray("watch"));
        }
        assert saved.getCompound("field").getBoolean("compact");
        var returning=new FrontRoster[]{new FrontRoster(),new FrontRoster()};
        var r=returning[0];
        int x=sector.from()+20,home=edge.home(),z=sector.line(x,-home);
        r.watch.position(0,edge.x(x,z),81,edge.z(x,z));
        r.lost(0,0);
        reserve.exercise(sector,returning,400,tanks);
        assert r.replacement(0);
        reserve.exercise(sector,returning,1660,tanks);
        assert !r.replacement(0);
        assert edge.minor(r.watch.x(0),r.watch.z(0))==sector.line(x,home);
        var empty=new FrontRoster[]{new FrontRoster(),new FrontRoster()};
        tanks.parked[0]=new FrontHull(true,new net.minecraft.core.BlockPos(20,64,0),0);
        tanks.parked[1]=new FrontHull(false,new net.minecraft.core.BlockPos(20,64,50),0);
        reserve.exercise(sector,empty,100,tanks);
        assert tanks.remote(0).loss==38 && tanks.remote(1).loss==38;
        var revived=FrontTanks.load(tanks.save(1),100);
        assert revived.remote(1).loss==38 && !revived.remote(1).home;
        assert revived.remote(0).pos.equals(tanks.remote(0).pos);
        reserve.exercise(sector,empty,120,revived);
        assert revived.remote(0).loss==38;
        for(int t=200;t<=400;t+=100)reserve.exercise(sector,empty,t,revived);
        assert revived.remote(0)==null && revived.remote(1)==null;
        assert !revived.plan.ready(1,6399) && revived.plan.ready(1,6400);
        System.out.println("PASS drill remote losses, both geometries and save roundtrip");
    }
}
