package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.CannonFxPacket;
import com.yourname.radaraddon.cannon.CannonShake;
import com.yourname.radaraddon.client.ClientPacketHooks;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.eo.FlightPhotoWeapons;
import com.yourname.radaraddon.testflight.craft.client.FlightPhotoView;
import com.yourname.radaraddon.vs2.ShipAnchor;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.client.ParticleStatus;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client-only short-lived effects. One accepted packet describes a volley, not every projectile. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class CannonEffects {
    static final int FLAME = 0, SMOKE = 1, SPARK = 2, CASE = 3, SOOT = 4, WISP = 5, FLASH = 6;
    // Fixed pool and tick quota. Reserve the last slots for fire, including distant VT bursts.
    static final int CAPACITY = 384;
    private static final CannonPuff[] POOL = new CannonPuff[CAPACITY];
    private static final Random RNG = new Random();
    private static final BlockPos.MutableBlockPos CELL = new BlockPos.MutableBlockPos();
    private static ClientLevel world;
    private static int live, births, casings;
    private static final int MAX_BIRTHS = 88;
    private CannonEffects() {}

    private static double noise() { return 2*RNG.nextDouble() - 1; }
    private static double vary(double x) { return x * (1 + noise()*.19); }

    public static void emit(CannonFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !VsPhysics.isLiveLevel(level) || !packet.muzzle().sane()) return;
        if (level != world) {
            reset();
            world = level;
        }
        Vec3 origin = ShipAnchor.resolve(level, packet.muzzle());
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double distance = origin.distanceToSqr(eye);
        if (!Double.isFinite(distance) || distance > (packet.airburst() ? 400*400 : 205*205)) return;
        // A close concussion still reaches the camera when the particle budget is saturated.
        int range = CannonShake.far(packet.gun().caliberMm);
        if (distance < range*range) shake(mc, packet, eye.subtract(origin), Math.sqrt(distance));
        if (births >= MAX_BIRTHS || live >= POOL.length) return;
        ParticleStatus options = mc.options.particles().get();
        int detail = options == ParticleStatus.MINIMAL || distance > 118*118 ? 0
                : options == ParticleStatus.DECREASED || distance > 53*53 ? 1 : 2;
        if (packet.airburst()) {
            airburst(origin, packet.gun(), detail);
        } else if (packet.forward().lengthSqr() > .001 && packet.right().lengthSqr() > .001) {
            volley(origin, packet, detail);
        }
    }

    private static void shake(Minecraft mc, CannonFxPacket packet, Vec3 offset, double distance) {
        boolean seated = mc.player != null && mc.player.isPassenger() && !MissileChaseCamController.isActive()
                && packet.sourceShip() != 0 && VsPhysics.shipId(VsPhysics.seatedShip(mc.player)) == packet.sourceShip();
        boolean optics = seated && FlightPhotoView.selected();
        boolean inside = optics || LaserPodClientController.isActive()
                || (mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson());
        double cabin = CannonShake.cabinGain(seated, inside, optics && FlightPhotoWeapons.cannonDirect());
        int mm = packet.gun().caliberMm;
        double side = distance < 1e-5 || packet.airburst() ? 1
                : 1 - Math.abs(offset.dot(packet.forward()) / distance);
        double peak = CannonShake.strength(mm, packet.gun().volley, packet.airburst(), distance, side);
        ClientPacketHooks.screenShake(new ScreenShakePacket((float)(peak * cabin),
                CannonShake.duration(mm, packet.airburst())), CannonShake.delay(distance));
    }

    private static void volley(Vec3 origin, CannonFxPacket packet, int detail) {
        AircraftCannonProfile gun = packet.gun();
        Vec3 bore = packet.forward().normalize(), right = packet.right().normalize();
        Vec3 up = right.cross(bore).normalize();
        Vec3 drift = packet.velocity();
        if (!Double.isFinite(drift.lengthSqr()) || drift.lengthSqr() > 256) drift = Vec3.ZERO;
        double size = vary(switch (gun.caliberMm) {
            case 12 -> .32;
            case 20 -> .45;
            case 30 -> gun.rapid() ? .61 : .55;
            case 40 -> .76;
            case 57 -> .96;
            default -> 1.11;
        });
        boolean brake = gun.sliding();
        Vec3 axis = scatter(bore, right, up, .065);
        flare(origin, packet.muzzle(), axis, size, brake ? 2.02 : 1.57);
        if (brake && detail > 0) {
            // Offset the two vents slightly aft of the crown, with independent lengths and elevation.
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 vent = scatter(right.scale(sign), up, bore, .15).subtract(bore.scale(.16)).normalize();
                Vec3 tip = origin.subtract(bore.scale(.095));
                flare(tip, packet.muzzle(), vent, vary(size*.49), 1.45);
                spawn(SMOKE, tip, vent.scale(vary(.33*size)), drift, 10, .38*size, .38, .50);
            }
        }
        if (detail > 0) {
            int count = brake ? 2+detail : gun.rapid() ? 1 : detail;
            for (int i = 0; i < count; ++i) {
                Vec3 jet = scatter(axis, right, up, .13 + .036*i);
                double thrust = size*(.68-.125*i);
                spawn(SMOKE, origin.add(jet.scale(.13*size)), jet.scale(vary(thrust)), drift,
                        brake ? 15 : gun.rapid() ? 8 : 11, size*(.45+.047*i),
                        gun.rapid() ? .23 : .39, .47+.05*i);
            }
            int countSparks = brake ? detail+1 : gun.rapid() ? 1 : detail;
            for (int i = 0; i < countSparks; ++i) {
                Vec3 dir = scatter(axis, right, up, .19 + .11*i);
                spawn(SPARK, origin.add(dir.scale(.34*size)), dir.scale(vary(.79*size)), drift,
                        3.5, .023*size, .93, .71);
            }
        }
        if (detail == 2 && casings < 44) {
            // Same local ejector as the block. Detached brass inherits velocity and gravity.
            Vec3 port = origin.subtract(bore.scale((gun.halfLength*2 + 6.5)/16))
                    .subtract(right.scale(.9/16)).subtract(up.scale((gun.large() ? 4.25 : 3.25)/16));
            Vec3 toss = up.scale(-vary(.16)).add(right.scale(-vary(.15))).add(bore.scale(noise()*.046));
            spawn(CASE, port, toss, drift, 20, .087 + .00146*gun.caliberMm, 1, .973);
        }
    }

    private static Vec3 scatter(Vec3 axis, Vec3 side, Vec3 up, double spread) {
        return axis.add(side.scale(noise()*spread)).add(up.scale(noise()*spread)).normalize();
    }

    private static void flare(Vec3 point, ShipAnchorPoint anchor, Vec3 direction, double length, double life) {
        CannonPuff p = spawn(FLAME, point, direction, Vec3.ZERO, life, length, 1, 1);
        if (p != null && anchor.onShip()) {
            p.anchor = anchor;
            Vec3 base = ShipAnchor.resolve(world, anchor);
            p.x -= base.x;
            p.y -= base.y;
            p.z -= base.z;
        }
    }

    private static Vec3 radial() {
        double z = noise(), a = noise()*Math.PI, plane = Math.sqrt(1 - z*z);
        return new Vec3(Math.cos(a)*plane, z, Math.sin(a)*plane);
    }

    private static void airburst(Vec3 origin, AircraftCannonProfile gun, int detail) {
        double size = vary(.63 + gun.caliberMm*.009);
        Vec3 bias = radial().scale(.26*size);
        spawn(FLASH, origin.add(bias), radial(), Vec3.ZERO, 2.35, size*.88, 1, .35);
        int clouds = 4 + detail;
        for (int i = 0; i < clouds; ++i) {
            Vec3 dir = radial();
            spawn(SOOT, origin.add(dir.scale(.17*size)), dir.scale(vary(.31*size)), Vec3.ZERO,
                    21, size*.78, .83, .52);
        }
        for (int i = 0; i < 5 + 3*detail; ++i) {
            Vec3 dir = radial();
            spawn(SPARK, origin.add(bias).add(dir.scale(.23*size)), dir.scale(vary(.77*size)),
                    Vec3.ZERO, 4.35, .049*size, .94, .81);
            if (i < 3 + detail) {
                spawn(WISP, origin.add(dir.scale(.31*size)), dir.scale(vary(.75*size)), Vec3.ZERO,
                        14, size*.14, .52, .67);
            }
        }
    }

    private static CannonPuff spawn(int kind, Vec3 point, Vec3 motion, Vec3 drift,
                                    double life, double size, double opacity, double drag) {
        boolean urgent = kind == FLASH || kind == FLAME;
        if (births >= MAX_BIRTHS - (urgent ? 0 : 8) || live >= POOL.length - (urgent ? 0 : 28)) return null;
        CannonPuff p = POOL[live];
        if (p == null) POOL[live] = p = new CannonPuff();
        live++;
        births++;
        if (kind == CASE) casings++;
        p.kind = kind;
        p.age = p.bounces = p.rest = 0;
        p.anchor = null;
        p.life = vary(life);
        p.size = vary(size);
        p.alpha = Math.min(1, vary(opacity));
        p.angle = noise()*Math.PI;
        p.roll = vary(.15)*(RNG.nextBoolean() ? 1 : -1);
        p.drag = drag;
        p.x = p.ox = point.x;
        p.y = p.oy = point.y;
        p.z = p.oz = point.z;
        p.vx = motion.x;
        p.vy = motion.y;
        p.vz = motion.z;
        p.dx = drift.x;
        p.dy = drift.y;
        p.dz = drift.z;
        p.light = light(p);
        p.tint = RNG.nextInt(3);
        return p;
    }

    private static int light(CannonPuff p) {
        if (p.kind == FLAME || p.kind == FLASH || p.kind == SPARK) return 0xf000f0;
        CELL.set(p.x, p.y, p.z);
        return world.hasChunkAt(CELL) ? LevelRenderer.getLightColor(world, CELL) : 0xc00000;
    }

    private static void advance(CannonPuff p) {
        if (p.kind == FLAME || p.kind == FLASH) return;
        p.ox = p.x;
        p.oy = p.y;
        p.oz = p.z;
        if (p.bounces >= 2) return;
        p.x += p.vx+p.dx;
        p.y += p.vy+p.dy;
        p.z += p.vz+p.dz;
        p.vx *= p.drag;
        p.vy *= p.drag;
        p.vz *= p.drag;
        // Fast propellant escape, rapid braking, then slip behind the carrier and disperse.
        double slip = p.kind == CASE ? .962 : p.kind == SPARK ? .87 : .71;
        p.dx *= slip;
        p.dy *= slip;
        p.dz *= slip;
        if (p.kind == CASE) {
            p.vy -= .032;
            bounce(p);
        } else if (p.kind == SPARK) p.vy -= .026;
        else {
            p.vy += .006;
            p.vx += .003*Math.cos(p.angle+p.age*p.roll);
            p.vz += .003*Math.sin(p.angle+p.age*p.roll);
        }
        if ((p.age & 3) == 0) p.light = light(p);
    }

    private static void bounce(CannonPuff p) {
        if (p.bounces >= 2 || p.y >= p.oy) return;
        CELL.set(p.x, p.y-.016, p.z);
        if (!world.hasChunkAt(CELL)) return;
        var shape = world.getBlockState(CELL).getCollisionShape(world, CELL);
        if (shape.isEmpty()) return;
        double top = CELL.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) + .016;
        if (p.oy < top-.01 || p.y > top) return;
        p.y = top;
        p.vy = Math.min(.113, (p.oy-top)*.28+.028);
        p.dy = 0;
        p.dx *= .35;
        p.dz *= .35;
        p.vx *= .62;
        p.vz *= .62;
        if (++p.bounces == 2) p.rest = p.age;
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || world == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) { reset(); return; }
        if (mc.isPaused()) return;
        births = 0;
        for (int i = live-1; i >= 0; --i) {
            CannonPuff p = POOL[i];
            if (++p.age - 1 >= p.life) {
                if (p.kind == CASE) casings--;
                p.anchor = null;
                POOL[i] = POOL[--live];
                POOL[live] = p;
            } else advance(p);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        if (live != 0 && event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES
                && world == Minecraft.getInstance().level) CannonFxDraw.draw(event, world, POOL, live);
    }

    private static void reset() {
        for (int i = 0; i < live; ++i) POOL[i].anchor = null;
        world = null;
        live = births = casings = 0;
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (world == event.getLevel()) reset();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
}

final class CannonPuff {
    int age, kind, light, tint, bounces, rest;
    double rx, ry, rz, distance;
    double life, size, alpha, angle, roll, drag;
    double x, y, z, ox, oy, oz, vx, vy, vz, dx, dy, dz;
    ShipAnchorPoint anchor;
}
