package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.cannon.*;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import io.netty.buffer.Unpooled;
import java.util.Locale;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

/** Capture the real CPU mesh without a world, a game instance, or an OpenGL context. */
public final class AutocannonVfxProfileTest implements VertexConsumer {
    private static final AircraftCannonProfile[] ORDER = {HMG_127,SINGLE_20,SINGLE_30,SINGLE_40,SINGLE_57,SINGLE_75};
    private static final double[][] EXPECTED = {
        // width, length, flash, gas count, shock radius, casing scale, smoke ticks
        {.038,6,.55,3,0,.55,3}, {.062,9,.95,6,.35,.75,7}, {.105,9.7,1.55,10,.90,1,9},
        {.145,15.5,2.10,14,1.45,1.25,44}, {.195,20,2.85,18,2.10,1.55,60}, {.260,25,3.60,24,2.90,1.90,80}
    };

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private static void close(double actual, double expected, String what) {
        check(Math.abs(actual - expected) < 1e-6, what + " " + actual + " != " + expected);
    }

    private double x, y, first, last, core, halo;
    private int haloColor, vertices, peak, hotPixels;
    private boolean softEdge, tapered, orangeTip;
    private double ripple, low;
    private int nodes;
    private static final int HEAD_VERTICES = 12*4*2;

    @Override public VertexConsumer vertex(double x, double y, double z) {
        this.x = x;
        this.y = y;
        if (vertices>=HEAD_VERTICES) {
            first = Math.min(first, x);
            last = Math.max(last, x);
        }
        return this;
    }

    @Override public VertexConsumer color(int r, int g, int b, int a) {
        if (r==255 && g==254 && b==232 && a>128) hotPixels++;
        if (vertices<HEAD_VERTICES) return this;
        if (x<0 && r==255 && g==107 && b==16 && a==0) orangeTip=true;
        // Each section's first quad begins at its leftmost vertex. Its third
        // quad ends at the opposite edge, so their midpoint isolates lateral drift.
        if (vertices<HEAD_VERTICES+6*24) {
            int part=(vertices-HEAD_VERTICES)%24;
            if (part==0) low=y;
            if (part==11) {
                nodes++;
                ripple=Math.max(ripple,Math.abs(.5*(low+y)));
            }
        }
        if (x == 0) {
            int rgb = r << 16 | g << 8 | b;
            if (rgb == 0xfffee8) {
                core = Math.max(core, 2*Math.abs(y));
                peak = Math.max(peak, a);
            }
            if (rgb == haloColor) {
                halo = Math.max(halo, 2*Math.abs(y));
                softEdge |= a == 0 && y != 0;
            }
        }
        if(x<0 && x==first) tapered = a==0 && Math.abs(y)<1e-6;
        return this;
    }

    private static void vehicle() {
        var draw=new CannonTrailMesh();
        draw.frame(60,80,1080,1.42f);
        for(boolean light:new boolean[]{true,false}) {
            var glow=new AutocannonVfxProfileTest();
            var smoke=new AutocannonVfxProfileTest();
            glow.haloColor=0xff9e2c;
            draw.vehicle(new Matrix4f(),glow,smoke,7,light,0,0,40,8,0,0,30);
            check(glow.softEdge && glow.tapered && glow.hotPixels>0,"vehicle layered tail");
            close(glow.halo/glow.core,3.2,"vehicle glow ratio");
            close(-glow.first,light?6:9.7,"vehicle length");
            check((smoke.vertices==0)==light,"vehicle smoke grade");
            var end=new AutocannonVfxProfileTest();
            draw.vehicle(new Matrix4f(),end,smoke,7,light,0,0,400,0,0,8,400);
            check(end.vertices>=HEAD_VERTICES && end.hotPixels>0,"head-on visibility");
            draw.clearAir=false;
            var obscured=new AutocannonVfxProfileTest();
            draw.vehicle(new Matrix4f(),obscured,smoke,7,light,0,0,400,0,0,8,400);
            check(obscured.vertices==0,"camera immersion");
            draw.clearAir=true;
        }
        System.out.println("Vehicle glow, smoke, head-on cap at 400m and immersion PASS");
    }

    @Override public void endVertex() { vertices++; }
    @Override public VertexConsumer uv(float u, float v) { return this; }
    @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
    @Override public VertexConsumer uv2(int u, int v) { return this; }
    @Override public VertexConsumer normal(float x, float y, float z) { return this; }
    @Override public void defaultColor(int r, int g, int b, int a) {}
    @Override public void unsetDefaultColor() {}

    private static void mesh(AircraftCannonProfile gun, CannonAmmo ammo, int distance) {
        var fx = CannonVisuals.of(gun);
        var capture = new AutocannonVfxProfileTest();
        capture.haloColor = 0xff9e2c;
        // Only one block has been traversed since this tick began. The rest must come from history.
        var start = new Vec3(-1,0,distance);
        var v = new Vec3(8,0,0);
        var shot = new CannonStreak(gun, new CannonTracePacket.Trace(73,start,v,ammo,true));
        shot.to = start.add(v);
        shot.count = shot.age = 6;
        for (int i = 0; i < shot.count; i++) shot.path[i] = start.subtract(v.scale(i));
        var draw = new CannonTrailMesh();
        draw.frame(160,240,1080,1.42f);
        draw.light(new Matrix4f(), capture, Vec3.ZERO, shot, .125);
        String label = gun + "/" + ammo + " at " + distance;
        check(capture.vertices > 0 && capture.vertices % 4 == 0 && capture.peak == (distance<=160?255:204), label);
        check(capture.softEdge && capture.tapered && capture.orangeTip,label+" edge/tip");
        check(capture.nodes==6 && capture.ripple>.005 && capture.ripple<.04001,label+" ripple "+capture.ripple);
        double pixel=2./(1080*1.42f);
        close(capture.halo, fx.haloWidth(distance,pixel), label + " halo");
        close(capture.halo/capture.core,3.2,label+" halo/core");
        if(distance>=100) {
            double pixels=capture.halo/(distance*pixel);
            check(pixels>=4.8 && pixels<7.5,label+" projected width "+pixels);
        }
        close(-capture.first, fx.tracerLength(), label + " length");
        close(capture.last, 0, label + " overshoot");
        shot.hit = new Vec3(-2,0,distance);
        shot.limit();
        check(shot.terminal && shot.rewound && shot.to.equals(shot.hit), label + " late contact");
    }

    private static void profiles() {
        for (int i=0;i<26;i++) {
            var trace=new CannonTracePacket.Trace(i+1,Vec3.ZERO,new Vec3(8,0,0),API,true);
            var s=new CannonStreak(HEAVY,trace);
            s.firedAt=9000L+i;
            s.age=1;
            check(s.steps(9025L,false)==25-i,"merged frames must preserve emission spacing");
            s.age+=s.steps(9025L,false);
            check(s.steps(9025L,false)==0 && s.steps(9025L,true)==1,"avoid double integration");
        }
        var dive=new CannonStreak(SINGLE_75,new CannonTracePacket.Trace(72,Vec3.ZERO,new Vec3(1,-7,0),HEI,true));
        dive.age=1;
        dive.firedAt=1;
        check(dive.limitAge==CannonFlight.FAR_TICKS && dive.steps(165,false)==164,"dive lifetime and catch-up");
        for (var gun:AircraftCannonProfile.values()) {
            var fast = new Vec3(gun.speed(APDS)+12.5,0,0);
            var trace = new CannonTracePacket.Trace(73,Vec3.ZERO,fast,APDS,true);
            check(CannonStreak.validLaunch(trace), "inherited speed "+gun);
            var s=new CannonStreak(gun,trace);
            int cap=gun.caliberMm>=40 ? CannonFlight.FAR_TICKS : gun.lifetime();
            check(s.limitAge==gun.lifetime() && s.maxTicks()==cap, "level flight "+gun);
            s.pushHistory(false);
            check(s.limitAge==cap, "missing chunk "+gun);
            var down=new CannonStreak(gun,new CannonTracePacket.Trace(74,Vec3.ZERO,new Vec3(0,-fast.x,0),APDS,true));
            check(down.limitAge==cap && down.maxTicks()==cap, "dive cap "+gun);
            var leg=new CannonStreak(gun,new CannonTracePacket.Trace(75,Vec3.ZERO,fast,APDS,true,3));
            leg.pushHistory(false);
            check(leg.maxTicks()==3 && leg.limitAge==3,"continuation must not regain life");
        }
        for (double v : new double[]{0,65,128,128.01,Double.NaN}) {
            var t = new CannonTracePacket.Trace(76,Vec3.ZERO,new Vec3(v,0,0),APDS,true);
            check(CannonStreak.validLaunch(t)==(v==65 || v==128),"client velocity bound "+v);
        }
        System.out.println("Launch sync PASS 26 shots preserve ages, client accepts 65/128 and rejects over 128");
        for (int i = 0; i < ORDER.length; i++) {
            var fx = CannonVisuals.of(ORDER[i]);
            check(fx.tracer(1) && fx.tracer(2),"sparse volley "+ORDER[i]);
            check(fx.length(5)<fx.length(8) && fx.length(8)<fx.length(11),"speed stretch "+ORDER[i]);
            close(fx.haloWidth(2,.003), fx.tracerWidth(),"muzzle floor");
            check(fx.haloWidth(400,.05)<=4.02,"angular cap");
            close(fx.length(1),fx.tracerLength()*.91,"minimum length");
            close(fx.length(65),fx.tracerLength()*1.45,"high speed cap");
            if(i==0) close(fx.length(38),8.7,"light envelope");
            if(i==1 || i==2) check(fx.length(1)>=8 && fx.length(30)<=14.07 && fx.smokeLife()>=6
                    && fx.smokeLife()<=10,"medium envelope");
            double prev=-1;
            for(int n=0;n<=40;n++) {
                double traveled=n*.25, shown=fx.revealedLength(8,traveled);
                check(shown>prev && shown<=traveled,"reveal "+traveled);
                prev=shown;
            }
            double[] actual = {fx.tracerWidth(),fx.tracerLength(),fx.muzzleFlashLen(),fx.gunGasCount(),
                    fx.shockRingMaxR(),fx.casingScale(),fx.smokeLife()};
            for (int j = 0; j < actual.length; j++) {
                close(actual[j], EXPECTED[i][j], ORDER[i] + " column " + j);
                if (i > 0) check(actual[j] > EXPECTED[i-1][j], "non-increasing column " + j);
            }
            System.out.printf(Locale.ROOT,
                    "%s width=%.3f core=%.5f length=%.1f flash=%.2f gas=%d shock=%.2f casing=%.2f trail=%.0f%n",
                    ORDER[i],actual[0],fx.coreWidth(),actual[1],actual[2],fx.gunGasCount(),actual[4],actual[5],actual[6]);
        }
        var light = CannonVisuals.of(HMG_127);
        var large = CannonVisuals.of(SINGLE_75);
        double width = large.tracerWidth()/light.tracerWidth();
        double length = large.tracerLength()/light.tracerLength();
        double flash = large.muzzleFlashLen()/light.muzzleFlashLen();
        check(width >= 6 && length >= 4 && flash >= 6, "insufficient scale separation");
        double a = CannonVisuals.of(SINGLE_40).vtCloud(), b = CannonVisuals.of(SINGLE_57).vtCloud(), c = large.vtCloud();
        check(c > b && b > a && c/a > 1.5, "VT cloud");
        for (var gun : AircraftCannonProfile.values()) {
            for (var ammo : CannonAmmo.values()) if (gun.accepts(ammo)) {
                for(int d:new int[]{2,24,100,149,400,800,1200}) mesh(gun,ammo,d);
            }
        }
        System.out.printf(Locale.ROOT,"10 models, vertex checks at 2/24/100/149/400/800/1200m PASS, ratios W=%.2f L=%.2f F=%.2f VT=%.2f%n",
                width,length,flash,c/a);
    }

    private static void feedback() {
        for (var ammo : new CannonAmmo[]{APDS,API}) {
            for (int flags = 0; flags < 4; flags++) {
                var burst = CannonImpact.burst(ammo, (flags&1)!=0, (flags&2)!=0);
                check(!burst.explosionFlash() && !burst.explosionSfx(), "kinetic burst " + ammo);
            }
            for (var gun : ORDER) {
                var fx = CannonVisuals.of(gun);
                check(fx.burstFlash(ammo) == 0 && fx.burstSmoke(ammo) == 0, "kinetic flash " + gun);
            }
        }
        System.out.println("APDS/API explosionFlash=false explosionSfx=false");
    }

    private static void packets() {
        var ship = new ShipAnchorPoint(31,13,5,-3,16,64,8);
        var forward = new Vec3(0,0,-1);
        var right = new Vec3(1,0,0);
        var drift = new Vec3(1.25,0,-.5);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CannonFxPacket.encode(new CannonFxPacket(HEAVY,false,ship,forward,right,drift,31,2),buf);
            CannonFxPacket.encode(new CannonFxPacket(SINGLE_75,true,ShipAnchorPoint.world(20,64,8),
                    forward,right,drift,93),buf);
            var shot = CannonFxPacket.decode(buf);
            var burst = CannonFxPacket.decode(buf);
            check(!shot.airburst() && shot.gun()==HEAVY && shot.fired()==2 && shot.sourceShip()==31
                    && shot.forward().equals(forward) && shot.right().equals(right) && shot.velocity().equals(drift),
                    "partial volley codec");
            check(burst.airburst() && burst.gun()==SINGLE_75 && burst.fired()==0 && burst.sourceShip()==93
                    && burst.velocity().equals(drift) && buf.readableBytes()==0, "VT codec");
        } finally { buf.release(); }
        System.out.println("CannonFxPacket HEAVY fired=2/3, VT fired=0, trailing bytes=0");
    }

    private static void shiftedPorts() {
        var stream = new FriendlyByteBuf(Unpooled.buffer());
        int tested = 0;
        try {
            for (int pose = 0; pose < 4; pose++) {
                float yaw = pose * .58f, pitch = pose * -.25f;
                double scale = pose == 3 ? .68 : 1;
                Vec3 forward = new Vec3(0, 0, -scale).xRot(pitch).yRot(yaw);
                Vec3 right = new Vec3(scale, 0, 0).yRot(yaw);
                Vec3 up = right.cross(forward).normalize().scale(scale);
                for (int x=-72; x<=72; x+=72) for (int y=-72; y<=72; y+=72) for (int z=-72; z<=72; z+=72) {
                    Vec3 delta = RackVisualShift.offset(RackVisualShift.pack(x,y,z));
                    close(delta.distanceTo(new Vec3(x,y,z).scale(1d/16)), 0, "three-axis translation");
                    Vec3 center = new Vec3(31, 88, -45).add(delta.xRot(pitch).yRot(yaw).scale(scale));
                    for (var gun : AircraftCannonProfile.values()) {
                        int n = gun == TWIN ? 2 : gun == ROTARY_20 ? 6 : gun == HEAVY ? 7 : 1;
                        Vec3 tip = center.add(forward.scale(gun.halfLength/16));
                        Vec3 expected = gun == BELLY_30
                                ? tip.subtract(forward.scale(36d/16)).subtract(right.scale(2.3/16)).subtract(up.scale(2.2/16))
                                : center.subtract(forward.scale((gun.halfLength+6.5)/16))
                                        .add(right.scale(.9/16)).subtract(up.scale((gun.large()?4.25:3.25)/16));
                        for (int i=0; i<n; i++) {
                            double a = i*2*Math.PI/n;
                            double r = (n==1 ? 0 : n==2 ? -1.7 : n==6 ? 1.36 : 2.5)/16;
                            Vec3 muzzle = tip.add(right.scale(r*Math.cos(a))).add(up.scale(r*Math.sin(a)));
                            Vec3 storage = muzzle.subtract(31,88,-45).scale(1/scale);
                            var at = pose == 3 ? new ShipAnchorPoint(42, storage.x,storage.y,storage.z,muzzle.x,muzzle.y,muzzle.z)
                                    : ShipAnchorPoint.world(muzzle.x,muzzle.y,muzzle.z);
                            stream.clear();
                            CannonFxPacket.encode(new CannonFxPacket(gun,false,at,forward,right,Vec3.ZERO,at.shipId,1,i),stream);
                            var packet = CannonFxPacket.decode(stream);
                            check(packet.firstBore()==i && packet.fired()==1 && !stream.isReadable(), "bore codec " + gun);
                            Vec3 motion = pose == 3 ? new Vec3(1.25, .34, -.72) : Vec3.ZERO;
                            double[] p = packet.muzzle().resolve((aX,aY,aZ) -> new double[]{
                                    31+aX*scale+motion.x,88+aY*scale+motion.y,-45+aZ*scale+motion.z});
                            Vec3 resolved = new Vec3(p[0],p[1],p[2]);
                            close(resolved.distanceTo(muzzle.add(motion)),0,"shot and flare " + gun);
                            close(packet.ejectionPort(resolved).distanceTo(expected.add(motion)),0,"stationary port " + gun);
                            tested++;
                        }
                    }
                }
            }
        } finally { stream.release(); }
        System.out.println("CannonFxPacket PASS " + tested + " shifted muzzle / receiver cases, including final single rounds");
    }

    private static void ricochet() {
        Vec3 hit=new Vec3(0,0,80);
        Vec3 v=new Vec3(8,-2,0);
        var first=new CannonTracePacket.Trace(27,hit.subtract(v),v,APDS,true);
        var leg=new CannonTracePacket.Trace(27,hit.add(0,.05,0),new Vec3(5,2,0),APDS,true,3);
        var dimension=new net.minecraft.resources.ResourceLocation("minecraft","overworld");
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var trace:java.util.List.of(first,leg)) {
                var packet=new CannonTracePacket(dimension,HEAVY,java.util.List.of(trace),500L);
                CannonTracePacket.encode(packet,buf);
                check(packet.equals(CannonTracePacket.decode(buf)) && buf.readableBytes()==0,"leg codec");
            }
        } finally { buf.release(); }
        check(first.remainingTicks()==0 && leg.remainingTicks()==3,"initial vs reflected flight");
        var before=new CannonStreak(HEAVY,first);
        before.age=1;
        before.pushHistory(true);
        before.hit=before.to=hit;
        before.limit();
        check(before.terminal && before.to.equals(hit),"incoming terminates at contact");
        var after=new CannonStreak(HEAVY,leg);
        after.firedAt=500L;
        after.join(before);
        after.age=1;
        after.pushHistory(false);
        after.to=after.from.add(after.velocity);
        check(after.path[0].equals(hit) && after.path[1].equals(before.from),"retained incoming tail");
        check(after.maxTicks()==3 && after.limitAge==3 && after.steps(510L,false)==3,"remaining-time cap");
        var draw=new CannonTrailMesh();
        draw.frame(120,240,1080,1.42f);
        var capture=new AutocannonVfxProfileTest();
        draw.light(new Matrix4f(),capture,Vec3.ZERO,after,.5);
        check(capture.first<0 && capture.last>0 && capture.vertices==HEAD_VERTICES+7*24,"bend mesh");
        System.out.println("Trace legs PASS same id, exact corner, incoming tail, 3-tick cap across missing terrain");
    }

    private static void pressure() {
        var trails = new CannonSmokeTrails();
        var cases = new CannonCasings();
        var puffs = new CannonPuffs();
        var fx = CannonVisuals.of(HEAVY);
        int brass = 0, particles = 0, smoke = 0;
        check(HEAVY.volley == 3 && HEAVY.interval == 1, "expected 3600 RPM");
        Vec3[] path = new Vec3[HEAVY.lifetime()+1];
        for (int i = 0; i < path.length; i++) path[i] = new Vec3(i*HEAVY.speed(HEI),64,0);
        for (int tick = 0; tick < 100; tick++) {
            // One muzzle impulse per packet, one casing per shot, one span per shot per flight tick.
            trails.advance();
            puffs.next(true,fx.flashTicks());
            puffs.next(false,3);
            for (int i = 0; i < fx.gunGasCount(); i++) puffs.next(false,fx.smokeTicks());
            puffs.next(false,3.5);
            for (int i = 0; i < HEAVY.volley; i++) {
                cases.next();
                for (int age = 0; age <= tick && age < HEAVY.lifetime(); age++)
                    trails.offer((tick-age)*HEAVY.volley+i,fx,path[age],path[age+1],0xc0c0c0);
            }
            particles = Math.max(particles,puffs.size());
            brass = Math.max(brass,cases.size());
            smoke = Math.max(smoke,trails.size());
            check(puffs.births() <= CannonPuffs.MAX_BIRTHS && particles <= CannonPuffs.CAPACITY
                    && brass <= CannonCasings.MAX_CASINGS && smoke <= CannonSmokeTrails.CAPACITY, "overflow at " + tick);
            cases.tick();
            puffs.tick();
        }
        check(brass == HEAVY.volley*(CannonCasings.LIFE+1) && particles > 0
                && smoke == fx.smokeLife()*HEAVY.volley*HEAVY.lifetime(), "unexpected occupancy");
        System.out.printf("3600 RPM x 100 ticks, peak particles=%d/%d trails=%d/%d casings=%d/%d%n",
                particles,CannonPuffs.CAPACITY,smoke,CannonSmokeTrails.CAPACITY,brass,CannonCasings.MAX_CASINGS);
        for (int i = 0; i < 80; i++) {
            cases.tick();
            puffs.tick();
            trails.advance();
        }
        check(cases.size()==0 && puffs.size()==0 && trails.size()==0, "pool leak");
    }

    public static void main(String[] args) {
        profiles();
        vehicle();
        feedback();
        packets();
        shiftedPorts();
        ricochet();
        pressure();
        System.out.println("AutocannonVfxProfileTest PASS, pools drained");
    }
}
