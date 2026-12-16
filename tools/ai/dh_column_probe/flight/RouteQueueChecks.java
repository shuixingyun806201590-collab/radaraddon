package com.yourname.radaraddon.dhground;

import java.util.HashSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** A saturated queue on identical candidate streams. No chunk loads or world IO. */
public class RouteQueueChecks implements DhGroundObjectPrepareBackend<Object> {
    final Object world = new Object();
    final HashSet<Long> loaded = new HashSet<>();
    final DhGroundObjectWatch watch = new DhGroundObjectWatch(null, null, 2048, 1, 0);
    final DhGroundObjectPrepareQueue<Object> q = new DhGroundObjectPrepareQueue<>(this);
    double dx, dz;
    int starts, ahead, behind, leased, releases;
    public boolean wanted(Object w,int x,int z) { return watch.within(x,z); }
    public boolean captured(Object w,int x,int z) { return loaded.contains(DhGroundObjectChunk.key(x,z)); }
    public double millisPerTick(Object w) { return 12; }
    public CompletableFuture<Boolean> acquire(Object w,int x,int z,long ticket,boolean actual) {
        if (actual) leased++;
        double u = x*16+8-watch.x, v = z*16+8-watch.z;
        double a = u*dx+v*dz;
        if (a>=128 && a<=1024 && Math.abs(u*dz-v*dx)<=96) ahead++;
        if (a<0) behind++;
        starts++;
        return CompletableFuture.completedFuture(true);
    }
    public void ready(Object w,int x,int z,long tick) { loaded.add(DhGroundObjectChunk.key(x,z)); }
    public void release(Object w,int x,int z,long ticket) { releases++; }
    public void failure(Object w,int x,int z,Throwable f) { throw new AssertionError(f); }

    void route(double speed,double angle,boolean refresh,int resident) {
        double x=-18622,z=-840;
        for(int t=1;t<=600;t++) {
            int heading = (t-1)/200;
            dx = Math.cos(angle+heading*Math.PI/2);
            dz = Math.sin(angle+heading*Math.PI/2);
            x+=dx*speed/20; z+=dz*speed/20;
            watch.position(x,z,12);
            if (refresh && (t&3)==0) q.refreshPriorities(t,k -> watch.within(k.x(),k.z())
                    ? watch.preparationScore(k.x(),k.z()) : Double.POSITIVE_INFINITY);
            q.tick(t,3,40);
            // Same eight candidates, two per discovery lane, both arms.
            for(int i=0;i<8;i++) {
                long key=watch.next();
                int cx=DhGroundObjectChunk.x(key),cz=DhGroundObjectChunk.z(key);
                double rx = cx * 16 + 8 - x, rz = cz * 16 + 8 - z;
                if (watch.within(cx,cz) && rx*rx+rz*rz>=resident*resident)
                    q.offer(world,cx,cz,refresh?watch.preparationScore(cx,cz):watch.priority(cx,cz),t,null);
            }
            assert q.pendingCount()<=256 && q.activeCount()<=7;
        }
        q.clear();
        assert starts==releases && starts<=600;
    }

    void held() {
        watch.position(0,0,12);
        UUID owner=new UUID(1,2);
        assert q.offer(world,1,1,10,1,owner);
        assert q.offer(world,2,2,2,1,null);
        q.refreshPriorities(2,k -> Double.POSITIVE_INFINITY);
        assert q.pendingCount()==1 && q.outside==1;
        q.tick(2,1,40);
        assert leased==1;
        q.refreshPriorities(3,k -> Double.POSITIVE_INFINITY);
        q.tick(3,1,40);
        assert q.holdsReady(world,1,1,owner,3);
        q.clear();
        assert releases==1;
    }

    public static void main(String[] args) {
        new RouteQueueChecks().held();
        for (int radius:new int[]{0,160}) for (double speed:new double[]{120,250,300}) for(double angle:new double[]{0,Math.PI/4}) {
            var old=new RouteQueueChecks();
            var next=new RouteQueueChecks();
            old.route(speed,angle,false,radius);
            next.route(speed,angle,true,radius);
            System.out.printf("resident=%d speed=%.0f yaw=%.0f ahead=%d/%d -> %d/%d behind=%d -> %d outside=%d%n",
                    radius,speed,Math.toDegrees(angle),old.ahead,old.starts,next.ahead,next.starts,old.behind,next.behind,next.q.outside);
            assert next.starts == old.starts && next.ahead > old.ahead && next.behind < old.behind;
            assert next.ahead * 10 >= next.starts * 9;
        }
    }
}
