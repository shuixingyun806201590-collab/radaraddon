package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.*;
import com.yourname.radaraddon.campaign.soldier.*;
import java.util.*;
import net.minecraft.world.phys.Vec3;

/** Run with -ea on the development classpath. No server, chunk or player needed. */
public final class WatchChecks {
    private static int checked;
    private static void expect(boolean ok){if(!ok)throw new AssertionError(checked);checked++;}
    private static FrontRoster group(int z){
        var r=new FrontRoster();
        for(int i=0;i<5;i++)r.watch.position(i,-2300+i,81,z);
        return r;
    }
    public static void main(String[] args){
        Set<Long> outcomes=new HashSet<>();
        for(int seed=0;seed<250;seed++){
            var r=group(100);
            expect(r.watch.damage(r,0,67,10,seed)==3);
            outcomes.add(r.missing);
            int sum=0,healthy=0,wounded=0;
            for(int i=0;i<5;i++)if(!r.replacement(i)){
                sum+=r.watch.health(i);
                if(r.watch.health(i)==20)healthy++;
                if(r.watch.health(i)==13)wounded++;
            }
            expect(sum==33 && healthy==1 && wounded==1);
            var other=new FrontRoster();
            other.missing=r.missing;
            other.watch.load(r.watch.save(12),12);
            expect(other.watch.damage(other,0,13,13,seed+50)==1);
            for(int i=0;i<5;i++)if(!other.replacement(i))expect(other.watch.health(i)==20);
            expect(other.watch.damage(other,0,50,15,seed)==1 && Long.bitCount(other.missing)==5);
            expect(other.watch.x(4)==-2296 && other.watch.z(2)==100 && other.watch.elevation(2)==81);
        }
        expect(outcomes.size()==10);
        var stale=new FrontWatch();
        stale.load(new long[0],4000);
        expect(!stale.changed() && stale.health(4)==20);
        var r=group(100);
        r.lost(2,10);
        expect(!r.ready(11,5) && r.ready(10+FrontRoster.WAVE,5));
        expect(r.watch.distance(2,500)==250);
        expect(r.watch.distance(2,900)==170);
        r.watch.pressure(0,78.5);
        var restored=new FrontWatch();
        restored.load(r.watch.save(1000),1000);
        expect(restored.pressure(0)==78.5 && restored.distance(2,1000)==150 && restored.distance(2,1750)==0);
        var front=new FrontReserve();
        FrontEdge edge=new FrontEdge(1,2,-2600,130,-2000,130,1,1234,true);
        FrontSector sector=FrontSector.at(edge,-2300);
        var home=group(100);var away=group(160);
        var ledgers=Map.of(edge.key(sector.from()/32,1,71),home,edge.key(sector.from()/32,-1,71),away);
        var frames=new ArrayList<RemoteBattle>();
        // Use the pure section registration helper to bypass the construction clock.
        front.section(sector,ledgers);
        front.sample(frames);
        expect(frames.size()==2 && frames.get(0).roles.length==5);
        expect(!front.blast(new Vec3(-2299.5,300,100.5),5.5));
        expect(front.blast(new Vec3(-2299.5,82,100.5),5.5));
        expect(Long.bitCount(home.missing)==3 && away.missing==0);
        expect(home.watch.health(3)<home.watch.health(4) && home.watch.health(4)<20);
        front.clear();frames.clear();
        expect(!front.blast(new Vec3(-2299.5,82,100.5),5.5));
        front.section(sector,ledgers);
        front.sample(frames);
        expect(frames.size()==2 && frames.get(0).roles.length==2);
        var friendly=new RemoteBattle("F3",new UUID(1,2),RemoteBattle.FOOT,false,-2298,82,100,
            true,0,new int[]{0,0,0,0,0},new int[5]);
        frames.add(friendly);
        RemoteBattle.resolve(frames);
        expect(frames.get(1).loss>=25 && !frames.get(0).credit.containsKey(friendly.owner));
        front.apply(frames,0);
        expect(away.missing!=0);
        front.forget(1);frames.clear();front.sample(frames);
        expect(frames.isEmpty());
        System.out.println("WatchChecks "+checked+" passed");
    }
}
