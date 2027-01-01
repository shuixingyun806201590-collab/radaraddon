package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.CannonFarSurface.*;

/** The mock exposes no chunk loading API. Exact sweeps are forbidden anywhere in the gap. */
public final class CannonFarSurfaceTest implements CannonFlight.Space {
    private int exact, terrain, queries;
    private boolean water;
    private Contact contact;

    private static void require(boolean ok) { if (!ok) throw new AssertionError(); }
    public boolean loaded(int x,int z) { return x==0 || x==2; }
    public boolean sweep(AutocannonShot shot,Vec3 a,Vec3 b) {
        require(Math.min(a.x,b.x)>=0 && (Math.max(a.x,b.x)<=16 || Math.min(a.x,b.x)>=32));
        exact++;
        return false;
    }
    public boolean far(AutocannonShot shot,Vec3 a,Vec3 b) {
        terrain++;
        contact=first((x,z)->{
            require(x>=4 && x<=7);
            queries++;
            return pack(water ? 41 : 77,63);
        },a,b,1);
        return contact!=null;
    }
    private void cross(boolean sea) {
        water=sea;
        int top=sea?63:77;
        Vec3 a=new Vec3(9,top+15.25,1), b=new Vec3(41,top-16.75,1);
        var manager=new AutocannonBallisticsManager(null);
        var shot=manager.launch(a,b.subtract(a),0,null,AircraftCannonProfile.HEAVY,CannonAmmo.HEI,true);
        require(manager.advance(this,-64)==0 && shot.isRemoved());
        require(terrain==1 && exact==1 && queries>0 && contact.water()==sea);
        require(contact.point().y==top && Math.abs(contact.point().x-24.25)<.0002);
        System.out.println("PASS loaded -> missing "+(sea?"water":"earth")+" at "+contact.point()+" exact="+exact+" samples="+queries);
    }
    private static final class Meter {
        int reads, noise;
        final java.util.ArrayDeque<Runnable> jobs = new java.util.ArrayDeque<>();
        final Budget budget = new Budget(jobs::addLast);
        void frame() {
            while (!jobs.isEmpty()) jobs.removeFirst().run();
            budget.beginTick();
        }
        final CannonFarSurface map=new CannonFarSurface(budget,63,320,
                (x,z)->{ reads++;return z<0 ? 120 : Integer.MIN_VALUE; },
                (x,z)->{ noise++;return x==6 && z==6 ? 100 : 63; });
    }

    private static void sampling() {
        Meter m=new Meter();
        Vec3 here=new Vec3(6,110,6);
        require(m.map.first(here,here,0)==null);
        require(m.map.first(new Vec3(6,320.1,6),new Vec3(63,640,6),1)==null);
        Contact water=m.map.first(new Vec3(6,60,6),here,1);
        require(water.water() && water.point().y==63 && m.reads==0 && m.noise==0);
        var ridge=m.map.first(here,new Vec3(6,85,6),1);
        require(ridge.pending() && m.noise==0);
        m.frame();
        ridge=m.map.first(here,new Vec3(6,85,6),1);
        require(!ridge.water() && ridge.point().y==100 && m.noise==1);
        var dh=m.map.first(new Vec3(-6,190,-2),new Vec3(-6,96,-2),1);
        require(!dh.water() && dh.point().y==120 && m.noise==1);
        var early=m.map.first(new Vec3(-6,190,-2),new Vec3(-6,96,-2),.5);
        require(early==null);
        m.map.invalidate(0,0);
        require(m.map.column(1,1)==UNKNOWN);
        m.frame();
        require(m.map.column(1,1)==pack(100,63) && m.noise==2);
        System.out.println("PASS sea/ceiling skips, vertical hill, proxy limit, DH before generator, unload");

        Meter burst=new Meter();
        Vec3 a=new Vec3(0,240,0),b=new Vec3(64,240,0);
        for(int n=0;n<8;n++) {
            require(burst.map.first(a,b,1).pending());
            burst.frame();
        }
        int reads=burst.reads;
        for(int n=0;n<1000;n++) require(burst.map.first(a,b,1)==null);
        require(burst.noise==8 && burst.reads==reads);
        System.out.println("PASS 1000 repeated 64-block horizontal segments, 8/8000 cold, 99.9% hits");
    }

    private static void saturation() {
        Meter m=new Meter();
        for(int i=0;i<CAPACITY;i++) require(m.map.column(i,-1)==pack(120,63));
        require(m.map.column(0,-1)==pack(120,63));
        m.map.column(CAPACITY,-1);
        m.map.column(0,-1);
        require(m.reads==CAPACITY+1);
        m.map.column(1,-1);
        require(m.reads==CAPACITY+2 && m.noise==0);

        for(int i=0;i<AutocannonBallisticsManager.LIMIT;i++)
            require(m.map.column(i,10)==UNKNOWN);
        require(m.noise==0 && m.jobs.size()==PER_TICK);
        int ticks=0;
        while(m.noise<AutocannonBallisticsManager.LIMIT) {
            int previous=m.noise;
            m.frame();
            require(m.noise>previous && m.noise-previous<=PER_TICK);
            ticks++;
        }
        require(ticks==512);
        System.out.println("PASS LRU eviction, 4096 distinct cold cells drained in "+ticks+" ticks, max 8/tick");
    }

    private static void deferred() {
        Meter m=new Meter();
        var other=new CannonFarSurface(m.budget,63,320,(x,z)->Integer.MIN_VALUE,
                (x,z)->{ m.noise++;return 77; });
        m.map.column(5,0);
        for (int i=0;i<PER_TICK-1;i++) m.map.column(200+i,0);
        m.frame();
        for (int i=0;i<PER_TICK;i++) m.map.column(300+i,0);
        var space=new CannonFarSurfaceTest();
        var manager=new AutocannonBallisticsManager(null);
        var shot=manager.launch(new Vec3(.25,130,2),new Vec3(34.5,-2,0),0,null,
                AircraftCannonProfile.HEAVY,CannonAmmo.HEI,true);
        var path=new CannonFlight.Space(){
            public boolean loaded(int x,int z){return space.loaded(x,z);}
            public boolean sweep(AutocannonShot s,Vec3 a,Vec3 b){return space.sweep(s,a,b);}
            public boolean far(AutocannonShot s,Vec3 a,Vec3 b){return s.far(null,m.map,a,b);}
        };
        require(manager.advance(path,-64)==1);
        require(shot.tickCount==1 && shot.position().x==24);
        require(space.exact==1 && shot.getDeltaMovement().y==-2 && m.noise==PER_TICK);
        for(int i=0;i<4000;i++) require(m.map.column(7,0)==Integer.MIN_VALUE);
        for(int i=0;i<16;i++) require(other.column(i,0)==Integer.MIN_VALUE);
        require(m.noise==PER_TICK);
        m.frame();
        require(m.noise==2*PER_TICK && other.column(0,0)==UNKNOWN);
        m.frame();
        require(m.noise==3*PER_TICK && other.column(0,0)==pack(77,63));
        require(manager.advance(path,-64)==1 && shot.tickCount==1 && space.exact==2);
        require(shot.position().distanceToSqr(new Vec3(34.75,128,2))<1e-12);
        require(shot.getDeltaMovement().equals(CannonFlight.velocity(shot.profile(),new Vec3(34.5,-2,0))));
        other.detach();
        m.frame();
        require(m.noise==3*PER_TICK);
        System.out.println("PASS shared tick limit, duplicate misses, fair levels, exact suffix, no replay or double gravity");
    }

    public static void main(String[] args) {
        sampling();
        saturation();
        deferred();
        new CannonFarSurfaceTest().cross(false);
        new CannonFarSurfaceTest().cross(true);
        var open=new CannonFarSurfaceTest();
        require(!CannonFlight.walk(open,null,new Vec3(7,100,0),new Vec3(43,100,0)));
        require(open.terrain==1 && open.exact==2);
        var negative=first((x,z)->pack(x==-2?80:-30,-20),new Vec3(0,72,-1),new Vec3(-12,69,-13),1);
        require(negative.point().x==-4 && negative.point().y==80 && !negative.water());
        var proxy=first((x,z)->pack(60,63),new Vec3(0,66,0),new Vec3(0,57,0),.25);
        require(proxy==null);
        int checks=0;
        for (var gun:AircraftCannonProfile.values()) for(int height:new int[]{400,800,1200}) {
            var manager=new AutocannonBallisticsManager(null);
            var shot=manager.launch(new Vec3(20,63+height,2),new Vec3(0,-gun.speed(CannonAmmo.HEI),0),
                    0,null,gun,CannonAmmo.HEI,true);
            var target=new CannonFarSurfaceTest();
            target.water=true;
            while(manager.advance(target,-64)>0) require(shot.tickCount<CannonFlight.FAR_TICKS);
            require(shot.isRemoved() && target.contact!=null && target.contact.point().y==63 && target.exact==0);
            checks++;
        }
        System.out.println("PASS reentry, negative boundary, earlier proxy, "+checks+" dives 400/800/1200, no gap exact sweeps");
    }
}
