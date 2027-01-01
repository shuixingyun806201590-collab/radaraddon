package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonFlight;
import com.yourname.radaraddon.cannon.CannonVisuals;
import com.yourname.radaraddon.cannon.CannonTracePacket;
import com.yourname.radaraddon.client.FarEffectView;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.client.ImmediateMeshGuard;
import com.yourname.radaraddon.cannon.CannonHitPacket;
import com.yourname.radaraddon.client.WorldRenderState;
import com.yourname.radaraddon.vs2.ShipRayQuery;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.util.LinkedHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Client-only predictions. A launch provides all motion data, a contact can only shorten a trace. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonTraces {
    private static final int CAPACITY = 512;
    private static final LinkedHashMap<Integer, CannonStreak> ACTIVE = new LinkedHashMap<>();
    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldGlow("cannon-traces", 65536);
    private static final ImmediateMeshGuard SMOKE = ImmediateMeshGuard.worldColor("cannon-ribbons", 65536);
    // Keep POSITION_COLOR when the pack adapter would otherwise change it to NEW_ENTITY.
    private static final ImmediateMeshGuard DEPTH_GLOW = new ImmediateMeshGuard("cannon-traces-depth",65536);
    private static final ImmediateMeshGuard DEPTH_SMOKE = new ImmediateMeshGuard("cannon-ribbons-depth",65536);
    private static final CannonTrailMesh TRAIL = new CannonTrailMesh();
    private static final CannonSmokeTrails TRAILS = new CannonSmokeTrails();
    // Per-render observations from existing vehicle rounds. They never join the flight manager.
    private static final double[] VEHICLES = new double[CAPACITY * 9];
    private static int vehicleSize;
    private static long newestLaunch=Long.MIN_VALUE;
    private static boolean pending;
    private static ClientLevel world;

    private CannonTraces() {}

    /** Called from AFTER_ENTITIES. Coordinates are relative to the same view as AFTER_PARTICLES. */
    public static void vehicle(ClientLevel level, int id, boolean light, double x, double y, double z,
                               double vx, double vy, double vz, double traveled) {
        if(level==null || level!=Minecraft.getInstance().level || vehicleSize>=VEHICLES.length
                || !(traveled>0) || !(x*x+y*y+z*z<CannonHitPacket.FX_RANGE*CannonHitPacket.FX_RANGE) || !(vx*vx+vy*vy+vz*vz>1e-8)) return;
        if(world!=level) { reset(); world=level; }
        int n=vehicleSize;
        VEHICLES[n]=x; VEHICLES[n+1]=y; VEHICLES[n+2]=z;
        VEHICLES[n+3]=vx; VEHICLES[n+4]=vy; VEHICLES[n+5]=vz;
        VEHICLES[n+6]=traveled; VEHICLES[n+7]=light ? 1 : 0;
        VEHICLES[n+8]=id;
        vehicleSize+=9;
    }

    public static void receive(CannonTracePacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !packet.dimension().equals(level.dimension().location()) || !VsPhysics.isLiveLevel(level)) return;
        if (level != world) {
            reset();
            world = level;
        }
        newestLaunch=Math.max(newestLaunch,packet.firedAt());
        pending=true;
        for (var trace : packet.traces()) {
            if (!packet.gun().accepts(trace.ammo())) continue;
            if (!CannonStreak.validLaunch(trace)) continue;
            CannonStreak prior=ACTIVE.remove(trace.id());
            if (ACTIVE.size() >= CAPACITY) ACTIVE.remove(ACTIVE.keySet().iterator().next());
            CannonStreak streak = new CannonStreak(packet.gun(), trace);
            if (streak.continuation && prior!=null && prior.gun==packet.gun() && prior.hit!=null) {
                streak.join(prior);
                if (prior.tracer && prior.loaded && !prior.rewound)
                    TRAILS.offer(prior.id,prior.fx,prior.from,prior.hit,prior.smokeColor);
            }
            streak.firedAt=packet.firedAt();
            streak.prepare(level);
            ACTIVE.put(trace.id(), streak);
        }
    }

    /** The local collision may have retired the incoming light before the server packet arrived.
     * Seed one final incoming span at the actual contact, without re-simulating a shot. */
    public static void ricochet(CannonHitPacket hit, Vec3 point) {
        var level=Minecraft.getInstance().level;
        if (level==null) return;
        if (!hit.tracer()) { stop(hit.id(),point); return; }
        if (world!=level) { reset(); world=level; }
        if (!ACTIVE.containsKey(hit.id())) {
            if (ACTIVE.size()>=CAPACITY) ACTIVE.remove(ACTIVE.keySet().iterator().next());
            Vec3 v=hit.flight().scale(hit.gun().speed(hit.ammo()));
            var seed=new CannonStreak(hit.gun(),new CannonTracePacket.Trace(hit.id(),point.subtract(v),v,hit.ammo(),true));
            seed.to=point;
            seed.path[0]=seed.from;
            seed.count=seed.age=1;
            seed.tick=level.getGameTime();
            seed.terminal=true;
            ACTIVE.put(hit.id(),seed);
        }
        stop(hit.id(),point);
    }

    /** Use only the first contact. A later APHE burst must never move the head past the entry face. */
    public static void stop(int id, Vec3 point) {
        if (world != Minecraft.getInstance().level || point == null || !Double.isFinite(point.lengthSqr())) return;
        CannonStreak streak = ACTIVE.get(id);
        if (streak == null || streak.hit != null) return;
        streak.hit = point;
        streak.limit();
        if (streak.rewound) TRAILS.trim(id, point);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || world == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) { reset(); return; }
        if (mc.isPaused()) return;
        TRAILS.advance();
        advance(true);
    }

    private static void advance(boolean tick) {
        pending=false;
        if (ACTIVE.isEmpty()) return;
        try (ShipRayQuery ignored = ShipRayQuery.open()) {
            var it = ACTIVE.values().iterator();
            while (it.hasNext()) {
                CannonStreak streak = it.next();
                // A short turret shot can reach the wall between two rendered frames.
                if (streak.id < 0 && streak.terminal && !streak.presented && world.getGameTime() - streak.tick <= 5)
                    continue;
                int n=streak.steps(newestLaunch,tick && streak.tick!=world.getGameTime());
                if (n<=0) continue;
                if (streak.age+n>streak.maxTicks()) { it.remove(); continue; }
                for (int k=n;k>0;k--) {
                    // A backlog can cross into a missing column before the local deadline.
                    if (streak.age>=streak.limitAge) { it.remove(); break; }
                    if (k==1 && streak.tracer && streak.loaded && !streak.rewound)
                        TRAILS.offer(streak.id, streak.fx, streak.from, streak.to, streak.smokeColor);
                    if (streak.terminal) { it.remove(); break; }
                    streak.from=streak.to;
                    streak.velocity=CannonFlight.velocity(streak.gun,streak.velocity);
                    streak.prepare(world);
                }
            }
        }
    }

    @SubscribeEvent(priority=net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) vehicleSize=0;
        if ((ACTIVE.isEmpty() && TRAILS.size() == 0 && vehicleSize==0)
                || world != Minecraft.getInstance().level || !CannonFxDraw.stage(event)) return;
        int vehicles=vehicleSize;
        vehicleSize=0;
        if (pending) advance(false);
        Vec3 eye = event.getCamera().getPosition();
        double far = RenderSystem.getShaderFogEnd();
        if (!(far > 0)) far = 160;
        double near = Math.min(far - .001, RenderSystem.getShaderFogStart());
        boolean late=event.getStage()==RenderLevelStageEvent.Stage.AFTER_LEVEL;
        var mesh=late ? DEPTH_GLOW : MESH;
        var haze=late ? DEPTH_SMOKE : SMOKE;
        if (!mesh.tryEnter()) return;
        if (late && !FarEffectView.beginWeapon(event)) { mesh.exit(); return; }
        WorldRenderState state = null;
        try {
            state = new WorldRenderState(false);
            if (late) FarFxDepth.shader(false,0f);
            else RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            Matrix4f pose = CannonFxDraw.pose(event);
            var mc = Minecraft.getInstance();
            TRAIL.frame(near, far, mc.getWindow().getHeight(), RenderSystem.getProjectionMatrix().m11());
            TRAIL.clearAir = event.getCamera().getFluidInCamera()==FogType.NONE && mc.player!=null
                    && !mc.player.hasEffect(MobEffects.BLINDNESS) && !mc.player.hasEffect(MobEffects.DARKNESS);
            double partial = event.getPartialTick();
            VertexConsumer smoke = haze.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            TRAIL.underlay=smoke;
            if (!ACTIVE.isEmpty() || vehicles!=0) {
                VertexConsumer glow = mesh.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
                for (CannonStreak streak : ACTIVE.values()) {
                    double fraction = streak.terminal ? 1 : partial;
                    if (streak.id < 0) streak.presented = true;
                    if (streak.tracer && streak.loaded && !streak.rewound)
                        TRAIL.smoke(pose, smoke, eye, streak.id, streak.fx, streak.from, streak.to, fraction, 0, streak.smokeColor);
                    if (streak.tracer) TRAIL.light(pose, glow, eye, streak, fraction);
                }
                for(int n=0;n<vehicles;n+=9)
                    TRAIL.vehicle(pose,glow,smoke,(int)VEHICLES[n+8],VEHICLES[n+7]!=0,VEHICLES[n],VEHICLES[n+1],VEHICLES[n+2],
                            VEHICLES[n+3],VEHICLES[n+4],VEHICLES[n+5],VEHICLES[n+6]);
            }
            for (int i = TRAILS.size() - 1; i >= 0 && TRAIL.hasBudget(); i--) {
                CannonSmokeSpan span = TRAILS.get(i);
                TRAIL.smoke(pose, smoke, eye, span.id, span.fx, span.from, span.to, 1, span.age + partial, span.rgb);
            }
            RenderSystem.defaultBlendFunc();
            haze.drawIfBuilding();
            if (!ACTIVE.isEmpty() || vehicles!=0) {
                RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
                mesh.drawIfBuilding();
            }
        } finally {
            TRAIL.underlay=null;
            haze.discardQuiet();
            mesh.discardQuiet();
            mesh.exit();
            if (state != null) state.close();
            if (late) FarEffectView.endWeapon();
        }
    }

    private static void reset() {
        vehicleSize=0;
        ACTIVE.clear();
        newestLaunch=Long.MIN_VALUE;
        pending=false;
        TRAILS.clear();
        world = null;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) reset();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
}

/** Recent continuous flight for the emissive head only. Smoke has its own lifetime.
 *  Each entry borrows the immutable segment start. No level/chunk references or replay of flight. */
final class CannonStreak {
    final AircraftCannonProfile gun;
    final CannonVisuals fx;
    final int id;
    final boolean tracer, continuation;
    final Vec3[] path = new Vec3[8]; // newest first, the contact replaces the clearance offset
    private static final BlockPos.MutableBlockPos LIGHT = new BlockPos.MutableBlockPos();
    Vec3 from, to, velocity, hit, pivot;
    int age, count, smokeColor, limitAge;
    long tick, firedAt=Long.MIN_VALUE;

    // A slow frame can receive dozens of launch packets at once. Only compare
    // server ticks to one another. Client and server clocks need not be aligned.
    int steps(long newest,boolean localTick) {
        long ageGoal=firedAt==Long.MIN_VALUE ? age : Math.min(maxTicks()+1L,newest-firedAt+1);
        return (int)Math.max(localTick ? 1 : 0,ageGoal-age);
    }
    boolean terminal, loaded, rewound, presented;

    static boolean validLaunch(CannonTracePacket.Trace trace) {
        double speedSq = trace.velocity().lengthSqr();
        return speedSq > 1e-10 && speedSq <= 128 * 128 && Double.isFinite(trace.muzzle().lengthSqr());
    }

    CannonStreak(AircraftCannonProfile gun, CannonTracePacket.Trace trace) {
        this.gun = gun;
        fx = CannonVisuals.of(gun);
        id = trace.id();
        tracer = trace.tracer();
        from = trace.muzzle();
        velocity = trace.velocity();
        continuation = trace.remainingTicks()>0;
        limitAge = continuation ? trace.remainingTicks() : velocity.y < -.5 ? CannonFlight.farTicks(gun) : gun.lifetime();
    }

    int maxTicks() { return continuation ? limitAge : CannonFlight.farTicks(gun); }

    // No reference to the old streak survives the handoff. Only the fixed-length tail crosses the bend.
    void join(CannonStreak previous) {
        pivot=previous.hit;
        count=Math.min(previous.count,path.length-1);
        System.arraycopy(previous.path,0,path,0,count);
    }

    void pushHistory(boolean loaded) {
        if (!loaded && !continuation) limitAge=CannonFlight.farTicks(gun);
        count=Math.min(count+1,path.length);
        System.arraycopy(path,0,path,1,count-1);
        // Use the true hit for the optical join. The physics start has a small clearance offset.
        path[0]=age==1 && pivot!=null ? pivot : from;
    }

    void prepare(ClientLevel level) {
        age++;
        tick = level.getGameTime();
        to = from.add(velocity);
        // clipWorldBlock skips missing columns itself. Still test the loaded half of a boundary
        // crossing, otherwise a wall just inside the client's terrain would be skipped too.
        var block = WorldShipRayClip.clipWorldBlock(level, from, to);
        if (block != null) {
            to = block.getLocation();
            terminal = true;
        }
        loaded = WorldShipRayClip.loadedColumns(level, from, to);
        pushHistory(loaded);
        if (loaded && fx.smokeLife() > 0) {
            int light = level.getMaxLocalRawBrightness(LIGHT.set(from.x, from.y, from.z));
            int gray = 46 + light * 10;
            smokeColor = ((gray - 6) << 16) | (gray << 8) | (gray + 5);
        }
        if (hit != null) limit();
    }

    void limit() {
        // A late server contact can be behind this tick. Trim history back to that face as well.
        double fraction = hit.subtract(from).dot(velocity) / Math.max(1e-12, velocity.lengthSqr());
        if (fraction > 1 + 1e-7) return;
        terminal = true;
        rewound = fraction < 0;
        while (fraction < 0 && count > 1 && age > 1) {
            to = from;
            System.arraycopy(path, 1, path, 0, --count);
            from = path[0];
            velocity = to.subtract(from);
            age--;
            fraction = hit.subtract(from).dot(velocity) / Math.max(1e-12, velocity.lengthSqr());
        }
        if (fraction <= 0) to = from;
        else if (fraction * fraction * velocity.lengthSqr() < from.distanceToSqr(to))
            to = from.add(velocity.scale(fraction));
    }
}

/** Scratch for two bounded batches. Used only between the mesh guard's enter and exit.
 *  Positions are camera relative. All dimensions in the profile are full world-space widths. */
final class CannonTrailMesh {
    private double near, far, pixel, sx, sy, sz;
    boolean clearAir = true;
    VertexConsumer underlay;
    private static final int MAX_PIECES = 6144;
    private int pieces;

    boolean hasBudget() { return pieces < MAX_PIECES; }

    void frame(double near, double far, int height, float projectionY) {
        this.near = near;
        this.far = far;
        pixel = 2 / Math.max(1., height * Math.abs(projectionY));
        pieces = 0;
    }

    private double fog(double distance) {
        return Math.max(0, Math.min(1, (far - distance) / (far - near)));
    }

    // Cross with the sight line for a camera-facing strip, including a stable end-on fallback.
    private void side(double x, double y, double z, double dx, double dy, double dz) {
        sx = y*dz - z*dy;
        sy = z*dx - x*dz;
        sz = x*dy - y*dx;
        double norm = sx*sx + sy*sy + sz*sz;
        if (norm < 1e-12) {
            sx = dz;
            sy = 0;
            sz = -dx;
            norm = sx*sx + sz*sz;
            if (norm < 1e-12) { sx = 1; sz = 0; return; }
        }
        double scale = 1 / Math.sqrt(norm);
        sx *= scale;
        sy *= scale;
        sz *= scale;
    }

    void light(Matrix4f m, VertexConsumer out, Vec3 eye, CannonStreak s, double fraction) {
        Vec3 origin=s.path[0];
        double x = origin.x - eye.x + (s.to.x - origin.x) * fraction;
        double y = origin.y - eye.y + (s.to.y - origin.y) * fraction;
        double z = origin.z - eye.z + (s.to.z - origin.z) * fraction;
        Vec3 back = s.path[s.count - 1];
        double traveled=Math.sqrt(back.distanceToSqr(x+eye.x,y+eye.y,z+eye.z));
        double bend=0;
        if (s.pivot!=null && s.age<s.count) {
            // A chord cuts through the plate. Use arc length and insert the exact bend below.
            traveled=Math.sqrt(s.path[0].distanceToSqr(x+eye.x,y+eye.y,z+eye.z));
            for (int i=1;i<s.count;i++) {
                if (i==s.age) bend=traveled;
                traveled+=s.path[i-1].distanceTo(s.path[i]);
            }
        }
        ribbon(m,out,eye,s,fraction,s.fx,s.id,x,y,z,s.velocity.x,s.velocity.y,s.velocity.z,traveled,bend);
    }

    void vehicle(Matrix4f m,VertexConsumer out,VertexConsumer smoke,int id,boolean light,double x,double y,double z,
                 double vx,double vy,double vz,double traveled) {
        var fx=CannonVisuals.of(light?AircraftCannonProfile.HMG_127:AircraftCannonProfile.SINGLE_30);
        ribbon(m,out,Vec3.ZERO,null,0,fx,id,x,y,z,vx,vy,vz,traveled,0);
        if(light || !hasBudget())return;
        double d=Math.sqrt(x*x+y*y+z*z);
        double span=Math.min(traveled,Math.sqrt(vx*vx+vy*vy+vz*vz)*fx.smokeLife());
        if(d>=far || span<1e-4)return;
        double t=span/Math.sqrt(vx*vx+vy*vy+vz*vz);
        double width=Math.max(fx.smokeWidth(),d*Math.min(.003,1.4*pixel));
        side(x,y,z,vx,vy,vz);
        band(smoke,m,0xbbc2c6,0,x,y,z,width*.22,255*fx.smokeAlpha()*fog(d),
                x-vx*t,y-vy*t+.06,z-vz*t,width*.5,0);
        pieces++;
    }

    private void ribbon(Matrix4f m,VertexConsumer out,Vec3 eye,CannonStreak s,double fraction,CannonVisuals fx,
                        int id,double x,double y,double z,double vx,double vy,double vz,double traveled,double bend) {
        double d = Math.sqrt(x*x + y*y + z*z);
        if (d < .01 || d >= (clearAir ? Math.max(CannonHitPacket.FX_RANGE,far) : far)) return;
        double speed = Math.sqrt(vx*vx + vy*vy + vz*vz);
        double length = fx.revealedLength(speed,traveled);
        if (length < 1e-6 || speed < 1e-6) return;
        double width = fx.haloWidth(d,pixel);
        double core = width * fx.coreWidth() / fx.haloWidth();
        double a = 255 * visibility(d), glow = a * (fx.mm() == 12 ? .85 : .98);
        side(x, y, z, vx, vy, vz);
        // A short billboarding disc remains visible looking straight along the flight axis.
        double facing = Math.abs(x*vx + y*vy + z*vz) / (d * speed);
        double head = Math.min(1, .44 + .56*Math.pow(facing, 8));
        double ux=(sy*z-sz*y)/d, uy=(sz*x-sx*z)/d, uz=(sx*y-sy*x)/d;
        disc(out,m,x,y,z,ux,uy,uz,0xffb445,width*.62,glow*head);
        disc(out,m,x,y,z,ux,uy,uz,CannonVisuals.CORE_RGB,core*.84,a*Math.min(1,head+.24));

        // Equally spaced samples of the swept polyline. Only the interior vertices
        // shimmer. Neither the real head nor the last traversed point can move.
        final int steps=6;
        double phase=(id*0x9e3779b9)*0x1.0p-29 + 1.7*(s==null ? traveled/speed : s.age+fraction);
        double amplitude=Math.min(.04,.018+fx.tracerWidth()*.11)*Math.min(1,length/2);
        double ax=x, ay=y, az=z, start=0, span=0, dx=0, dy=0, dz=0;
        int history=0;
        double r0=.5,h0=1;
        int c0=CannonVisuals.haloColor(0);
        for(int i=1;i<=steps;i++) {
            double t=(double)i/steps, target=length*t;
            boolean corner=bend>1e-6 && bend<=target;
            if (corner) {
                if (bend<target-1e-6) --i;
                target=bend;
                t=target/length;
                bend=0;
            }
            while(start+span<target) {
                ax+=dx; ay+=dy; az+=dz;
                start+=span;
                if (s==null) {
                    dx=-vx*length/speed; dy=-vy*length/speed; dz=-vz*length/speed;
                    span=length;
                    break;
                }
                if(history==s.count) return;
                Vec3 previous=s.path[history++];
                dx=previous.x-eye.x-ax; dy=previous.y-eye.y-ay; dz=previous.z-eye.z-az;
                span=Math.sqrt(dx*dx+dy*dy+dz*dz);
            }
            double f=(target-start)/span;
            double ripple=corner || i==steps ? 0 : amplitude*Math.sin(Math.PI*t)*Math.sin(phase+2.15*i);
            double bx=ax+dx*f+sx*ripple, by=ay+dy*f+sy*ripple, bz=az+dz*f+sz*ripple;
            double r1=.5*(1-t*t), h1=1-t*t*(3-2*t);
            int c1=CannonVisuals.haloColor(t);
            // Preserve the warm border against a bright sky before the additive passes.
            if (underlay!=null)
                band(underlay,m,0xcb6620,.12,x,y,z,width*r0,.56*glow*h0,bx,by,bz,width*r1,.56*glow*h1);
            band(out,m,c0,c1,.18,x,y,z,width*r0,glow*h0,bx,by,bz,width*r1,glow*h1);
            band(out,m,CannonVisuals.CORE_RGB,.64,x,y,z,core*r0,a*h0,bx,by,bz,core*r1,a*h1);
            if (s!=null && fx.mm()>=57 && i==steps) {
                double off=width*Math.sin(phase), size=width*.085;
                double ex=x+sx*off,ey=y+sy*off,ez=z+sz*off;
                double h=.035*length/span;
                band(out,m,fx.mm()==75 ? 0xed5729 : 0xffb367,0,ex,ey,ez,size,a*.72,
                        ex+dx*h,ey+dy*h,ez+dz*h,0,0);
            }
            r0=r1; h0=h1; c0=c1;
            x=bx; y=by; z=bz;
        }
    }

    // Keep terrain fog for the smoke. Direct emission loses contrast more slowly in air,
    // and still uses the normal depth buffer and the camera's immersion/vision limits.
    private double visibility(double distance) {
        double f=fog(distance);
        if (!clearAir || f==1) return f;
        double end=Math.max(CannonHitPacket.FX_RANGE,far);
        return Math.max(f,.80*Math.min(1,(end-distance)/80));
    }

    private void disc(VertexConsumer out, Matrix4f m, double x, double y, double z,
                      double ux, double uy, double uz, int color, double radius, double alpha) {
        // Twelve triangles in the shared quad batch. Rotate the rim by 30 degrees per step.
        double w=radius,h=0;
        for(int i=0;i<12;i++) {
            vertex(out,m,x,y,z,0,color,(int)alpha);
            vertex(out,m,x+ux*h,y+uy*h,z+uz*h,w,color,0);
            double next=w*.8660254037844386-h*.5;
            h=w*.5+h*.8660254037844386;
            w=next;
            vertex(out,m,x+ux*h,y+uy*h,z+uz*h,w,color,0);
            vertex(out,m,x,y,z,0,color,(int)alpha);
        }
    }

    void smoke(Matrix4f m, VertexConsumer out, Vec3 eye, int id, CannonVisuals fx, Vec3 from, Vec3 to,
               double fraction, double age, int rgb) {
        if (age >= fx.smokeLife() || fraction < 1e-5 || !hasBudget()) return;
        double d = from.distanceTo(eye);
        if (d >= far) return;
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double x = from.x - eye.x, y = from.y - eye.y, z = from.z - eye.z;
        side(x,y,z,dx,dy,dz);
        // Phase belongs to a point on the path, not a frame. Adjacent spans agree at shared ends.
        double phase = (id * 0x9e3779b9) * 0x1.0p-29 + from.x*.48 + from.z*.39 + from.y*.31;
        double slope = dx*.48 + dz*.39 + dy*.31;
        int n = d < 88 && fx.mm() >= 30 ? 3 : 1;
        double alpha = 255 * fx.smokeAlpha() * fog(d);
        double width = fx.smokeWidth();
        if(fx.mm()==20 || fx.mm()==30) width=Math.max(width,d*Math.min(.003,1.4*pixel));
        double ax = 0, ay = 0, az = 0, aw = 0, aa = 0;
        for (int k = 0; k <= n && hasBudget(); k++) {
            double u = fraction * k / n;
            double t = Math.min(1, (age + fraction - u) / fx.smokeLife());
            double curl = Math.sin(phase + u*slope + 3*t);
            double rise = Math.cos(phase + u*slope - 2*t);
            double spread = fx.smokeWidth() * t;
            double bx = x + dx*u + spread*(.44*curl + .52);
            double by = y + dy*u + spread*(.40*rise + .81);
            double bz = z + dz*u + spread*(.39*rise - .31);
            double bw = width * (.155 + .345 * Math.sqrt(t)) * (.89 + .11*rise);
            double ba = alpha * (1-t) * (1-t*t) * (.89 + .11*curl);
            if (k > 0 && Math.max(aa,ba) > 1) {
                band(out,m,rgb,0,ax,ay,az,aw,aa,bx,by,bz,bw,ba);
                pieces++;
            }
            ax = bx; ay = by; az = bz; aw = bw; aa = ba;
        }
    }

    // A solid centre, if requested, and two smooth falloffs to transparent outer edges.
    private void band(VertexConsumer out, Matrix4f m, int rgb, double flat,
                      double x, double y, double z, double w, double alpha,
                      double bx, double by, double bz, double bw, double beta) {
        band(out,m,rgb,rgb,flat,x,y,z,w,alpha,bx,by,bz,bw,beta);
    }

    private void band(VertexConsumer out, Matrix4f m, int rgb, int endRgb, double flat,
                      double x, double y, double z, double w, double alpha,
                      double bx, double by, double bz, double bw, double beta) {
        int a = (int)alpha, b = (int)beta;
        for (int i = -1; i <= 1; i++) {
            if (i == 0 ? flat == 0 : flat == 1) continue;
            double left = i == -1 ? -1 : i == 0 ? -flat : flat;
            double right = i == 1 ? 1 : i == 0 ? flat : -flat;
            vertex(out,m,x,y,z,w*left,rgb,i == -1 ? 0 : a);
            vertex(out,m,bx,by,bz,bw*left,endRgb,i == -1 ? 0 : b);
            vertex(out,m,bx,by,bz,bw*right,endRgb,i == 1 ? 0 : b);
            vertex(out,m,x,y,z,w*right,rgb,i == 1 ? 0 : a);
        }
    }

    private void vertex(VertexConsumer out, Matrix4f m, double x, double y, double z, double w, int rgb, int a) {
        out.vertex(m,(float)(x+sx*w),(float)(y+sy*w),(float)(z+sz*w))
                .color(rgb >> 16, (rgb >> 8) & 255, rgb & 255, a).endVertex();
    }
}
