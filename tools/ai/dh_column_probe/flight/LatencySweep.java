package com.yourname.radaraddon.dhground;

import java.util.HashSet;
import java.util.concurrent.CompletableFuture;

/** Fixed service delays, identical lookup budgets and path. Measures useful arrivals, not FPS. */
public class LatencySweep implements DhGroundObjectPrepareBackend<Object> {
    final Object world = new Object();
    final HashSet<Long> loaded = new HashSet<>();
    final DhGroundObjectWatch watch = new DhGroundObjectWatch(null, null, 2048, 1, 0);
    final DhGroundObjectPrepareQueue<Object> q = new DhGroundObjectPrepareQueue<>(this);
    final DhGroundObjectTiming timing = new DhGroundObjectTiming();
    public void completed(Object w, long wait, long load, long copy) {
        timing.complete(wait, load, copy);
    }
    double dx, dz;
    record Due(int tick, CompletableFuture<Boolean> result) {}
    java.util.ArrayList<Due> due = new java.util.ArrayList<>();
    final int lag;
    final int slots;
    int now, useful, arrived, past;
    LatencySweep(int lag,int slots){this.lag=lag;this.slots=slots;}
    int starts, releases;
    public boolean wanted(Object w,int x,int z) { return watch.within(x,z); }
    public boolean captured(Object w,int x,int z) { return loaded.contains(DhGroundObjectChunk.key(x,z)); }
    public double millisPerTick(Object w) { return 12; }
    public CompletableFuture<Boolean> acquire(Object w,int x,int z,long ticket,boolean actual) {
        assert !actual;
        starts++;
        var r=new CompletableFuture<Boolean>();
        int delay = lag == 0 ? (starts % 7 < 3 ? 6 : starts % 7 < 5 ? 22 : 34) : lag;
        due.add(new Due(now+delay,r)); return r;
    }
    public void ready(Object w,int x,int z,long tick) { loaded.add(DhGroundObjectChunk.key(x,z));
        double u=x*16+8-watch.x, v=z*16+8-watch.z;
        double a=u*dx+v*dz;
        if (a>=160 && a<=1024 && Math.abs(u*dz-v*dx)<=96) useful++;
        if(a<0) past++;
        arrived++; }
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
            if (refresh) watch.timing(timing);
            if ((t&3)==0) q.refreshPriorities(t,k -> watch.within(k.x(),k.z())
                    ? watch.preparationScore(k.x(),k.z()) : Double.POSITIVE_INFINITY);
            now=t;
            due.removeIf(job -> {if(job.tick()>now)return false;job.result().complete(true);return true;});
            q.tick(t,slots,40);
            // Eight discovery opportunities per tick on both runs.
            for(int i=0;i<8;i++) {
                long key=watch.next();
                int cx=DhGroundObjectChunk.x(key),cz=DhGroundObjectChunk.z(key);
                double rx = cx * 16 + 8 - x, rz = cz * 16 + 8 - z;
                if (watch.within(cx,cz) && rx*rx+rz*rz>=resident*resident)
                    q.offer(world,cx,cz,watch.preparationScore(cx,cz),t,null);
            }
            assert q.pendingCount()<=256 && q.activeCount()<=7;
        }
        q.clear();
        assert starts==releases && starts<=600;
    }

    public static void main(String[] args){
        var t = new DhGroundObjectTiming();
        assert t.ticks() == 0;
        t.complete(900, 15, 17);
        assert t.ticks() == 32;
        for (int i=0;i<64;i++) t.complete(900, 1, 2);
        assert t.ticks()==3;

        for(int speed:new int[]{80,120,180,250,300,360})
        for(int slots:new int[]{1,2,3})for(int lag:new int[]{4,12,20,32,48,0})for(double yaw:new double[]{0,Math.PI/4}){
            var before=new LatencySweep(lag,slots);var after=new LatencySweep(lag,slots);
            before.route(speed,yaw,false,160);after.route(speed,yaw,true,160);
            assert before.arrived>0 && after.arrived>0;
            assert before.starts == after.starts && before.arrived == after.arrived;
            assert after.useful >= before.useful;
            if(speed==300 && lag>=20) assert after.useful * 2 >= after.arrived && after.useful > before.useful;
            // Mixed alternates 300/1100/1700 ms, with the same sequence on both arms.
            System.out.printf("speed=%d slots=%d delay=%s yaw=%.0f aheadOnReady=%d/%d -> %d/%d past=%d -> %d starts=%d -> %d%n",
                speed,slots,lag==0?"mixed":lag*50+"ms",Math.toDegrees(yaw),before.useful,before.arrived,after.useful,after.arrived,before.past,after.past,before.starts,after.starts);
        }
    }
}