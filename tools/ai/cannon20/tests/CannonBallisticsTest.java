package com.yourname.radaraddon.cannon;

import java.util.Arrays;
import java.util.Locale;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

/** Real manager and data shots, with a deterministic column map and Minecraft AABB narrow phase.
 * The timings are for this worldless fixture, not full server ticks or live VS collision costs. */
public final class CannonBallisticsTest implements CannonFlight.Space {
    private static final int BOTTOM=-64;
    private static final Vec3 ORIGIN=new Vec3(0,128,.5);
    private static final Vec3 VELOCITY=new Vec3(HEAVY.speed(API),0,0);
    private final Vec3[] starts=new Vec3[4], ends=new Vec3[4];
    private boolean unloaded, zGap, record, delayed;
    private int gap=Integer.MIN_VALUE;
    private AABB panel;
    private Vec3 entry;
    private long lookups, sweeps, hits;
    private CannonAmmo landed;
    private float armorDamage;
    private AutocannonBallisticsManager relaunch;
    private AutocannonShot child;

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void close(Vec3 actual, Vec3 expected) {
        if (actual==null || actual.distanceToSqr(expected)>1e-15)
            throw new AssertionError("Expected "+expected+", got "+actual);
    }

    @Override public boolean loaded(int x, int z) {
        ++lookups;
        return !unloaded && (zGap?z:x)!=gap;
    }

    @Override public boolean sweep(AutocannonShot shot, Vec3 start, Vec3 end) {
        if (record) {
            starts[(int)sweeps]=start;
            ends[(int)sweeps]=end;
        }
        ++sweeps;
        if (panel==null) return false;
        Vec3 at=panel.contains(start)?start:panel.clip(start,end).orElse(null);
        if (at==null) return false;
        entry=at;
        ++hits;
        landed=shot.ammoType();
        if (delayed && landed==APHE) shot.armAt(at);
        armorDamage=shot.profile().direct(landed,true);
        if (relaunch!=null && child==null) child=shoot(relaunch,ORIGIN,VELOCITY);
        return true;
    }

    private static AutocannonShot shoot(AutocannonBallisticsManager manager, Vec3 from, Vec3 velocity) {
        var shot=manager.launch(from,velocity,0,null,HEAVY,API,false);
        require(shot!=null,"valid shot refused");
        return shot;
    }

    private static AABB wall(boolean z, double entry, double direction) {
        double end=entry+Math.copySign(1.0/64,direction);
        return z ? new AABB(-200,100,entry,200,154,end) : new AABB(entry,100,-200,end,154,200);
    }

    private static void gap(Vec3 start, Vec3 velocity, boolean z, int missing) {
        double a=z?start.z:start.x, delta=z?velocity.z:velocity.x;
        double exit=(missing+(delta<0?1:0))*16.0;
        double reentry=exit+Math.copySign(16,delta);
        double plate=reentry+Math.copySign(1.0/32,delta);
        // First pass has a wall inside the absent column. The second puts it right beyond the gap.
        for (boolean hit:new boolean[]{false,true}) {
            var manager=new AutocannonBallisticsManager(null);
            var map=new CannonBallisticsTest();
            map.record=true;
            map.zGap=z;
            map.gap=missing;
            map.panel=wall(z,hit?plate:(exit+reentry)/2,delta);
            var shot=shoot(manager,start,velocity);
            int left=manager.advance(map,BOTTOM);
            require(map.sweeps==2 && map.lookups>=3,"expected two disconnected loaded runs");
            close(map.starts[0],start);
            close(map.ends[0],start.add(velocity.scale((exit-a)/delta)));
            close(map.starts[1],start.add(velocity.scale((reentry-a)/delta)));
            close(map.ends[1],start.add(velocity));
            close(shot.previous(),start);
            require(shot.tickCount==1 && shot.isRemoved()==hit && left==(hit?0:1),"gap lifecycle");
            if (hit) {
                require(map.hits==1,"one thin plate contact");
                close(map.entry,start.add(velocity.scale((plate-a)/delta)));
                require(manager.advance(map,BOTTOM)==0 && map.sweeps==2,"removed on first contact");
            } else {
                require(map.hits==0,"queried phantom wall");
                close(shot.position(),start.add(velocity));
                close(shot.getDeltaMovement(),CannonFlight.velocity(HEAVY,velocity));
            }
        }
    }

    private static void transit() {
        gap(new Vec3(4,128,4),new Vec3(49,1,0),false,1);
        gap(new Vec3(8,113,-8),new Vec3(-56,4,-56),false,-1);
        gap(new Vec3(10,112.125,-2),new Vec3(-60,4,37),false,-1);
        gap(new Vec3(-20,128,19),new Vec3(39,1,-39),true,-1);
        gap(new Vec3(-32,125,-48),new Vec3(0,-3,43),true,-2);
        gap(new Vec3(-16,122,7),new Vec3(-42,0,0),false,-3);
        gap(new Vec3(13,128,.5),new Vec3(65,0,0),false,3);
        gap(new Vec3(.5,128,3),new Vec3(0,0,-65),true,-3);
        // Keep a slower round in the absent strip for an entire tick before it hits on return.
        var manager=new AutocannonBallisticsManager(null);
        var map=new CannonBallisticsTest();
        map.record=true;
        map.gap=1;
        map.panel=wall(false,32.02,1);
        var shot=manager.launch(new Vec3(13,128,.5),new Vec3(SINGLE_75.speed(API),0,0),0,null,SINGLE_75,API,false);
        require(manager.advance(map,BOTTOM)==1 && map.sweeps==1,"leaving loaded space");
        require(manager.advance(map,BOTTOM)==1 && map.sweeps==1,"empty tick");
        require(manager.advance(map,BOTTOM)==0 && map.sweeps==2 && map.hits==1,"re-entry tick");
        require(shot.tickCount==3 && shot.isRemoved() && Math.abs(map.entry.x-32.02)<1e-9,"thin re-entry plate");
        int payloads=0;
        for (var gun:AircraftCannonProfile.values()) for (var type:CannonAmmo.values()) {
            if (!gun.accepts(type)) continue;
            map=new CannonBallisticsTest();
            map.gap=1;
            map.panel=wall(false,32.02,1);
            var round=manager.launch(new Vec3(13,128,.5),new Vec3(gun.speed(type),0,0),0,null,gun,type,true);
            for(int n=0;n<6 && !round.isRemoved();n++) manager.advance(map,BOTTOM);
            require(round.isRemoved() && map.hits==1 && map.landed==type && Math.abs(map.entry.x-32.02)<1e-9,"re-entry payload");
            require(map.armorDamage==gun.direct(type,true),"re-entry armor damage");
            payloads++;
        }
        require(payloads==43,"payload coverage");
        System.out.println("CannonBallisticsTest PASS 43 re-entry payloads, x=32.02, 1/64-block plate, damage by ammo");
        // The first loaded hit prevents all later sweeps, including a second loaded island.
        map=new CannonBallisticsTest();
        map.gap=1;
        map.panel=wall(false,10,1);
        shoot(manager,ORIGIN,new Vec3(53,0,0));
        require(manager.advance(map,BOTTOM)==0 && map.sweeps==1 && map.hits==1,"early stop");
    }

    private static void finalImpact() {
        for (var gun:new AircraftCannonProfile[]{HEAVY,SINGLE_75}) {
            var manager=new AutocannonBallisticsManager(null);
            var map=new CannonBallisticsTest();
            map.unloaded=true;
            map.delayed=true;
            var round=manager.launch(ORIGIN,VELOCITY,0,null,gun,APHE,false);
            for (int t=1;t<gun.lifetime();t++) require(manager.advance(map,BOTTOM)==1,"early expiry");
            map.unloaded=false;
            map.panel=wall(false,round.position().x+1,1);
            require(manager.advance(map,BOTTOM)==1 && round.fuseArmed() && !round.isRemoved(),"lost last-step fuse");
            require(manager.advance(map,BOTTOM)==0 && round.isRemoved(),"fuse not retired next tick");
            require(round.tickCount==gun.lifetime() && map.sweeps==1 && map.hits==1,"extra flight after contact");
        }
        System.out.println("CannonBallisticsTest PASS final-tick APHE at age 40/60, fuse retained one tick, no extra sweep");
    }

    private static void limits() {
        var manager=new AutocannonBallisticsManager(null);
        var map=new CannonBallisticsTest();
        map.unloaded=true;
        for (Vec3 v:new Vec3[]{Vec3.ZERO,new Vec3(Double.NaN,0,0),new Vec3(1024.1,0,0),
                new Vec3(0,Double.POSITIVE_INFINITY,0)})
            require(manager.launch(ORIGIN,v,0,null,HEAVY,API,false)==null,"invalid velocity accepted");
        require(manager.launch(new Vec3(Double.NaN,0,0),VELOCITY,0,null,HEAVY,API,false)==null,"invalid origin");
        require(manager.launch(ORIGIN,VELOCITY,0,null,HEAVY,VT,false)==null,"unsupported round");
        var down=shoot(manager,new Vec3(1,-63.5,1),new Vec3(0,-1,0));
        require(manager.advance(map,BOTTOM)==0 && down.isRemoved() && down.tickCount==1,"below world");
        int cap=AutocannonBallisticsManager.LIMIT;
        require(cap==4096,"manager capacity changed");
        int last=down.getId();
        for(int i=0;i<cap;i++) {
            var shot=shoot(manager,ORIGIN,VELOCITY);
            require(shot.getId()>last,"duplicate active id");
            last=shot.getId();
        }
        require(manager.launch(ORIGIN,VELOCITY,0,null,HEAVY,API,false)==null,"exceeded capacity");
        for(int t=1;t<HEAVY.lifetime();t++) require(manager.advance(map,BOTTOM)==cap,"premature cull");
        require(manager.advance(map,BOTTOM)==0 && map.sweeps==0,"expiry without world queries");
        var recycled=shoot(manager,ORIGIN,VELOCITY);
        map.unloaded=false;
        map.relaunch=manager;
        map.panel=wall(false,3.01,1);
        require(manager.advance(map,BOTTOM)==1 && recycled.isRemoved() && map.child!=null,"relaunch");
        require(map.child.tickCount==0 && !map.child.isRemoved(),"child advanced on its birth tick");
        require(manager.advance(map,BOTTOM)==0 && map.child.tickCount==1 && map.child.isRemoved(),"child cleanup");
    }

    private static void benchmark(boolean loaded) {
        final int guns=12, warm=384, measured=1024, rate=guns*HEAVY.volley;
        require(HEAVY.rpm()==3600 && HEAVY.volley==3 && HEAVY.lifetime()==40,"stress profile");
        var manager=new AutocannonBallisticsManager(null);
        var map=new CannonBallisticsTest();
        map.unloaded=!loaded;
        // Impact on tick 40, matching the work count of the unloaded expiry case.
        double drag=CannonFlight.drag(HEAVY);
        double reach=VELOCITY.x*(1-Math.pow(drag,40))/(1-drag);
        map.panel=wall(false,reach-1,1);
        Vec3[] barrels=new Vec3[guns];
        for(int i=0;i<guns;i++) barrels[i]=ORIGIN.add(0,0,i*1.5);
        long[] nanos=new long[measured];
        long total=0;
        for(int t=-warm;t<measured;t++) {
            if(t==0) map.lookups=map.sweeps=map.hits=0;
            long before=System.nanoTime();
            for (Vec3 at:barrels) for(int i=0;i<HEAVY.volley;i++) shoot(manager,at,VELOCITY);
            int live=manager.advance(map,BOTTOM);
            long elapsed=System.nanoTime()-before;
            if(t<0) continue;
            require(live==rate*39,"steady-state live count");
            nanos[t]=elapsed;
            total+=elapsed;
        }
        long steps=(long)rate*40*measured;
        require(map.lookups>=steps,"missing column queries");
        require(map.sweeps==(loaded?steps:0) && map.hits==(loaded?(long)rate*measured:0),"stress contact count");
        long contacts=map.hits;
        for(int t=0;t<39;t++) require(manager.advance(map,BOTTOM)==rate*(38-t),"drain after release");
        Arrays.sort(nanos);
        System.out.printf(Locale.ROOT,
                "CannonBallisticsTest %s 12x3600RPM launches/tick=%d steps/tick=%d warm=%d samples=%d "+
                "hits=%d mean=%.4fms p95=%.4fms p99=%.4fms%n",
                loaded?"simulated-AABB":"unloaded",rate,rate*40,warm,measured,contacts,total/1e6/measured,
                nanos[(int)Math.ceil(.95*measured)-1]/1e6,nanos[(int)Math.ceil(.99*measured)-1]/1e6);
    }

    public static void main(String[] args) {
        transit();
        finalImpact();
        limits();
        benchmark(false);
        benchmark(true);
        System.out.println("CannonBallisticsTest PASS 8 mixed paths (including +/-65), re-entry, thin plates, lifetime, capacity, cleanup");
    }
}
