package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.*;
import java.util.*;

/** No game, GL, saved terrain or clock dependencies. Compares equal tile budgets, never FPS. */
public final class FarMeshHorizonTest {
    private static void check(boolean v) { if (!v) throw new AssertionError(); }
    private static final short[] H = new short[100], B = new short[64];

    static Object[] item(long k, long serial) {
        return new Object[]{new DhGroundTile(DhGroundTile.keyTier(k), DhGroundTile.keyX(k),
                DhGroundTile.keyZ(k), (short)63, (short)-64, H, B),null,null,null,null,null,serial};
    }
    static int run(double x, double z, boolean preview, boolean verbose) {
        int top=8;
        long[] order=DhGroundRings.tiers(x,z,DhGroundRings.radii(top+1,0,48));
        Set<Long> w=new HashSet<>(), s=new HashSet<>(), inFlight=new HashSet<>(), ready=new HashSet<>();
        for (long k:order) {
            w.add(k);
            for(long p=DhGroundTile.parent(k);p!=DhGroundTile.NONE_KEY && s.add(p);p=DhGroundTile.parent(p)) {}
        }
        DhGroundHorizon h=new DhGroundHorizon();
        if (preview) h.plan(x,z,0,top,48,w,s,ready::contains,true);
        DhGroundQueue q=new DhGroundQueue();
        q.camera(x,z,0,0,1);
        int committed=0, first=0, peak=0;
        long time=1, serial=0;
        for (int step=0;step<1000;step++) {
            time+=100_000_000L;
            int limit=Math.min(48,256-q.size());
            if(preview) limit=DhGroundHorizon.requestBudget(limit,inFlight.size(),step,65_000_000,42_000_000,true,false);
            if (limit>0) {
                long[] ask=h.ask(order,w,s,ready::contains,inFlight::contains,top,limit);
                check(ask.length<=limit);
                for (long k:ask) {
                    check(!ready.contains(k) && (s.contains(k)||w.contains(k)) && inFlight.add(k));
                    q.ask(k,time);
                }
            }
            peak=Math.max(peak,inFlight.size());
            if (preview) check(inFlight.size()<=128);
            // Synthetic congestion: fourteen replies per four colour commits.
            for(int n=0;n<14;n++) {
                long k=q.take(time);
                if(k==DhGroundQueue.NONE) break;
                h.add(item(k,serial++),w,true);
            }
            for(int n=0;n<4 && h.size()>0;n++) {
                long k=((DhGroundTile)h.peek()[0]).key();
                h.poll();
                check(inFlight.remove(k) && ready.add(k));
                committed++;
            }
            if (committed%4!=0 && h.size()!=0) continue;
            if (first==0 || committed==120 || committed==428) {
                Set<Long> d=DhGroundCover.drawn(w,s,ready::contains,Set.of(),k->false,top);
                int covered=0, total=0;
                for (int r=512;r<=4096;r*=2) {
                    for(int j=0;j<32;j++) {
                        double a=j*Math.PI/16;
                        if(DhGroundHorizon.resident(x+r*Math.sin(a),z+r*Math.cos(a),d::contains)) covered++;
                        total++;
                    }
                }
                if (first==0 && covered==total) first=committed;
                if (preview && committed==120) check(covered==total);
                if(verbose && (committed==32||committed==64||committed==120||committed==428||committed==first))
                    System.out.println((preview?"new":"old")+" commits="+committed+" coverage="+covered+"/"+total);
            }
            if(ready.containsAll(w) && inFlight.isEmpty()) break;
        }
        check(ready.containsAll(w) && first>0);
        Set<Long> finalKeys=DhGroundCover.drawn(w,s,ready::contains,Set.of(),k->true,top);
        check(finalKeys.equals(w));
        if(verbose)System.out.println("First complete="+first+" received="+serial+" peak="+peak+" final="+w.size());
        return first;
    }
    // Move and turn before the queue drains. This checks key ownership and
    // resident terrain under a fixed throughput budget, not on-screen pixels.
    static int moving(int speed, boolean preview) {
        double x=-18622, z=-840;
        Set<Long> w=new HashSet<>(), s=new HashSet<>(), ready=new HashSet<>(), inFlight=new HashSet<>();
        Set<Long> live=Set.of();
        DhGroundQueue q=new DhGroundQueue();
        DhGroundHorizon h=new DhGroundHorizon();
        long[] order={};
        int hits=0, samples=0;
        long serial=0;
        for(int step=0; step<150; step++) {
            double vx=step<75?speed:0, vz=step<75?0:-speed;
            x+=vx*0.1; z+=vz*0.1;
            long time=1L+100_000_000L*step;
            if(step%5==0) {
                order=DhGroundCover.byWay(DhGroundRings.tiers(x,z,DhGroundRings.radii(9,0,48)),x,z,vx,vz,3,1);
                w.clear();s.clear();
                for(long k:order) {
                    w.add(k);
                    for(long p=DhGroundTile.parent(k);p!=DhGroundTile.NONE_KEY && s.add(p);p=DhGroundTile.parent(p)) {}
                }
                ready.removeIf(k->!w.contains(k)&&!s.contains(k));
                if(preview)h.plan(x,z,0,8,48,w,s,ready::contains,true);
            }
            q.camera(x,z,vx,vz,time);
            int limit=DhGroundHorizon.requestBudget(32,inFlight.size(),step,0,0,true,true);
            if(limit>0) {
                for(long k:h.ask(order,w,s,ready::contains,inFlight::contains,8,limit)) {
                    check(inFlight.add(k) && (s.contains(k)||w.contains(k)));
                    q.ask(k,time);
                }
            }
            check(inFlight.size()<=128);
            for(int n=0;n<14;n++) {
                long k=q.take(time);
                if(k==DhGroundQueue.NONE)break;
                h.add(item(k,serial++),w,true);
            }
            for(int n=0;n<4 && h.size()>0;) {
                long k=((DhGroundTile)h.peek()[0]).key();
                h.poll();
                check(inFlight.remove(k));
                if(w.contains(k)||s.contains(k)) {ready.add(k);n++;}
            }
            live=DhGroundCover.drawn(w,s,ready::contains,live,live::contains,8);
            for(int r=512;r<=4096;r*=2) {
                double tx=x+vx/speed*r,tz=z+vz/speed*r;
                if(DhGroundHorizon.resident(tx,tz,live::contains))hits++;
                samples++;
            }
        }
        System.out.println("moving speed="+speed+" preview="+preview+" hits="+hits+"/"+samples);
        return hits;
    }

    public static void main(String[] args) {
        for(int speed:new int[]{120,300}) check(moving(speed,true)>moving(speed,false));
        check(DhGroundHorizon.limit(48,512,false)==0);
        check(DhGroundHorizon.requestBudget(48,1429,3600,0,0,true,true)==0);
        check(DhGroundHorizon.requestBudget(48,125,30,0,0,true,false)==3);
        check(DhGroundHorizon.requestBudget(48,125,3600,0,0,true,true)==3);
        check(DhGroundHorizon.requestBudget(48,125,3600,0,0,true,false)==48);
        check(DhGroundHorizon.requestBudget(48,125,3600,0,34_000_000,true,false)==3);
        check(DhGroundHorizon.requestBudget(48,254,3600,0,0,true,false)==2);
        check(DhGroundHorizon.requestBudget(48,1429,3600,0,0,false,true)==48);
        check(DhGroundHorizon.limit(48,512,true)==0);
        check(DhGroundHorizon.limit(48,127,true)==1);
        for (double[] coord:new double[][]{{-18622,-840},{0,0},{-1.25,-8191.5},{381.5,127.75}}) {
            int old=run(coord[0],coord[1],false,coord[0]==-18622);
            int now=run(coord[0],coord[1],true,coord[0]==-18622);
            check(now<=128 && now<old);
        }
        DhGroundHorizon h=new DhGroundHorizon();
        Set<Long> w=new HashSet<>(), s=new HashSet<>();
        for(long k:DhGroundRings.tiers(-1,0,DhGroundRings.radii(9,0,48))) {
            w.add(k);
            for(long p=DhGroundTile.parent(k);p!=DhGroundTile.NONE_KEY && s.add(p);p=DhGroundTile.parent(p)) {}
        }
        h.plan(-1,0,0,8,48,w,s,k->false,true);
        long[] first=h.ask(new long[0],w,s,k->false,k->false,8,16);
        check(first.length==12);
        for(long k:first) h.add(item(k,k),w,true);
        check(h.baseWaiting()==12);
        long leaf=DhGroundTile.key(0,-1,0);
        h.add(item(leaf,55),w,true);
        for(int n=0;n<3;n++) h.poll();
        check(((DhGroundTile)h.peek()[0]).key()==leaf);
        h.plan(-1,0,0,8,48,w,s,w::contains,true);
        check(h.baseWaiting()==0 && h.size()==10);
        h.reset();
        check(h.peek()==null && h.size()==0);
        h.plan(-1,0,0,8,48,w,s,k->false,false);
        h.add(item(first[0],0),w,false);
        h.add(item(leaf,1),w,false);
        check(h.baseWaiting()==0 && (Long)h.peek()[6]==0);
        System.out.println("PASS rerank, fairness, FIFO, reset, active keys, caps and full detail convergence");
    }
}
