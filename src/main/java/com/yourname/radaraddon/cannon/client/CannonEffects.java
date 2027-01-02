package com.yourname.radaraddon.cannon.client;

import com.yourname.radaraddon.cannon.AircraftCannonProfile;
import com.yourname.radaraddon.cannon.BlastProfile;
import com.yourname.radaraddon.cannon.CannonAmmo;
import com.yourname.radaraddon.cannon.CannonFxPacket;
import com.yourname.radaraddon.cannon.CannonVisuals;
import com.yourname.radaraddon.cannon.CannonShake;
import com.yourname.radaraddon.cannon.CannonHitPacket;
import com.yourname.radaraddon.cannon.CannonImpact;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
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
    static final int FLAME = 0, SMOKE = 1, SPARK = 2, CASE = 3, SOOT = 4, WISP = 5, FLASH = 6, SHOCK = 7,
            EMBER = 8, PALE = 9, SOIL = 10, CORE = 11, SPRAY = 12, DUST_COLUMN = 13;
    private static int farHits, farFlashes;
    private static final CannonPuffs POOL = new CannonPuffs();
    private static final Random RNG = new Random();
    private static final BlockPos.MutableBlockPos CELL = new BlockPos.MutableBlockPos();
    private static ClientLevel world;
    private static final CannonCasings CASINGS = new CannonCasings();
    private CannonEffects() {}

    private static double noise() { return 2*RNG.nextDouble() - 1; }
    private static double vary(double x) { return x * (1 + noise()*.19); }

    private static boolean ready(ClientLevel level) {
        if (level == null || !VsPhysics.isLiveLevel(level)) return false;
        if (level != world) {
            reset();
            world = level;
        }
        return true;
    }

    private static int detail(Minecraft mc, double distanceSquared) {
        ParticleStatus options = mc.options.particles().get();
        return options == ParticleStatus.MINIMAL || distanceSquared > 118*118 ? 0
                : options == ParticleStatus.DECREASED || distanceSquared > 53*53 ? 1 : 2;
    }

    public static void emit(CannonFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (!ready(level) || !packet.muzzle().sane()) return;
        Vec3 origin = ShipAnchor.resolve(level, packet.muzzle());
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        double distance = origin.distanceToSqr(eye);
        if (distance <= 192*192) com.yourname.radaraddon.weather.client.WonderAtmosphereClient.combat();
        if (!Double.isFinite(distance) || distance > CannonHitPacket.FX_RANGE*CannonHitPacket.FX_RANGE) return;
        // A close concussion still reaches the camera when the particle budget is saturated.
        int range = CannonShake.far(packet.gun().caliberMm);
        if (distance < range*range) shake(mc, packet, eye.subtract(origin), Math.sqrt(distance));
        if (packet.airburst() && POOL.full()) return;
        int detail = detail(mc, distance);
        if (packet.airburst()) {
            if (distance > 200*200 && packet.gun().accepts(CannonAmmo.VT)) {
                farImpact(origin,packet.gun(),HitSfxMaterial.EARTH,false,CannonImpact.Burst.AIR,Math.sqrt(distance));
                return;
            }
            if (packet.gun().accepts(CannonAmmo.VT))
                blast(origin, CannonVisuals.of(packet.gun()), CannonAmmo.VT, false, detail);
        } else if (packet.forward().lengthSqr() > .001 && packet.right().lengthSqr() > .001) {
            if (distance>200*200) {
                if (farFlashes<8 && !POOL.full()) {
                    farFlashes++;
                    double size=Math.max(.3*BlastProfile.of(packet.gun().caliberMm).radius,Math.sqrt(distance)*.0012);
                    spawn(EMBER,origin,Vec3.ZERO,Vec3.ZERO,2,size,.85,.65);
                }
                return;
            }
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
                : 1 - Math.abs(offset.dot(packet.forward().normalize()) / distance);
        boolean cradle = packet.gun() == AircraftCannonProfile.BELLY_30 && !packet.airburst();
        if (cradle) mm = 20; // Isolated cradle uses the shorter two-tick envelope.
        double peak = CannonShake.strength(mm, packet.gun().volley, packet.airburst(), distance, side);
        if (cradle) peak *= 1 + (.17 / .45) * Math.max(0, Math.min(1, side));
        ClientPacketHooks.screenShake(new ScreenShakePacket((float)(peak * cabin),
                CannonShake.duration(mm, packet.airburst())), CannonShake.delay(distance));
    }

    private static void volley(Vec3 origin, CannonFxPacket packet, int detail) {
        AircraftCannonProfile gun = packet.gun();
        Vec3 bore = packet.forward().normalize(), right = packet.right().normalize();
        Vec3 up = right.cross(bore).normalize();
        Vec3 drift = packet.velocity();
        if (!Double.isFinite(drift.lengthSqr()) || drift.lengthSqr() > 256) drift = Vec3.ZERO;
        CannonVisuals fx = CannonVisuals.of(gun);
        Vec3 port = packet.ejectionPort(origin);
        origin = packet.flashCenter(origin);
        CannonSurfaceFx.fire(packet, origin, bore, right);
        // Brass has an independent budget. One volley can eject several cases even when smoke is full.
        boolean cradle = gun == AircraftCannonProfile.BELLY_30;
        for (int i = 0; i < packet.fired(); ++i) {
            Vec3 toss = up.scale(-vary(.19)).add(right.scale(vary(cradle ? -.16 : .21))).add(bore.scale(noise()*.1));
            CannonPuff shell = spawn(CASE, port, toss, drift, CannonCasings.LIFE, fx.caseLength(), 1, .973);
            shell.diameter = fx.caseDiameter();
        }
        if (POOL.full()) return;
        Vec3 axis = scatter(bore, right, up, .15);
        boolean wing=packet.muzzle().onShip() && fx.mm()<=30;
        flare(origin, packet.muzzle(), axis, fx.flash()*(wing ? .92 : 1), fx.flashTicks());
        if (wing) {
            // Release one thin plume into the slipstream, independent of the anchored flame.
            double size=.16+.28*fx.flash();
            Vec3 airflow=drift.lengthSqr()>.01 ? drift.normalize() : bore;
            Vec3 plume=axis.scale(.065).subtract(airflow.scale(.095)).add(up.scale(.024));
            var puff=spawn(PALE,origin.add(bore.scale(.09)),plume,drift,7+fx.mm()*.1,size,.65,.78);
            if (puff!=null) {
                puff.windX=-airflow.x; puff.windY=-airflow.y; puff.windZ=-airflow.z;
            }
        }
        double ventLength = cradle ? .66 : fx.vent();
        boolean brake = ventLength > 0;
        if (fx.shockRadius() > 0) {
            double life = switch (fx.mm()) {
                case 75 -> 6;
                case 57 -> 5;
                case 40 -> 4;
                default -> 3;
            };
            spawn(SHOCK, origin, bore, Vec3.ZERO, life, fx.shockRadius(), .48, 1);
        }
        // The count is per pressure pulse. Keep both brake jets balanced as detail drops.
        int count = detail == 2 ? fx.gunGasCount() : detail == 1 ? (fx.gunGasCount()+1)/2 : 0;
        if (wing) count=0;
        int sideCount = brake ? count/4 : 0;
        if (brake) {
            // The side windows share the same centreline about two pixels behind the muzzle.
            Vec3 crown = origin.subtract(bore.scale(.13));
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 tip = crown.add(right.scale(sign*.1));
                Vec3 vent = right.scale(sign).add(up.scale(noise()*.16)).subtract(bore.scale(vary(.29))).normalize();
                flare(tip, packet.muzzle(), vent, ventLength, fx.flashTicks()*.83);
                gas(tip, vent, up, bore, drift, fx, sideCount, ventLength, .32);
            }
        }
        if (detail > 0) {
            gas(origin, axis, right, up, drift, fx, count - 2*sideCount, fx.flash(), .24);
            int countSparks = brake ? detail+1 : gun.rapid() ? 1 : detail;
            for (int i = 0; i < countSparks; ++i) {
                Vec3 dir = scatter(axis, right, up, .19 + .11*i);
                spawn(SPARK, origin.add(dir.scale(.34*fx.flash())), dir.scale(vary(.67*fx.flash())), drift,
                        3.5, .015*fx.flash(), .93, .71);
            }
        }
    }

    private static void gas(Vec3 origin, Vec3 axis, Vec3 x, Vec3 y, Vec3 drift,
                            CannonVisuals fx, int count, double extent, double fan) {
        for (int i = 0; i < count; ++i) {
            // Fast, narrow leading jet over a wider rolling base.
            double layer = (i + RNG.nextDouble()) / count;
            Vec3 dir = scatter(axis, x, y, fan*(.65 + layer));
            double speed = extent*(.69 - .57*layer);
            Vec3 at = origin.add(dir.scale((.07+.16*layer)*extent));
            CannonPuff puff = spawn(SMOKE, at, dir.scale(vary(speed)), drift, fx.smokeTicks(),
                    fx.smokeRadius()*(.74 + .26*layer), .65+RNG.nextDouble()*.23, .48+.12*layer);
            if (puff == null) return;
            puff.windX = -drift.x;
            puff.windY = -drift.y;
            puff.windZ = -drift.z;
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

    /** Standalone impact packets can arrive on clients outside the gun's broadcast range. */
    public static void splinter(Vec3 at, Vec3 velocity, double width) {
        if (ready(Minecraft.getInstance().level))
            spawn(SPARK, at, velocity, Vec3.ZERO, 3.5, width, .99, .8);
    }

    /** A brief lick of burning material at the strike, independent of explosive payloads. */
    public static void ignition(Vec3 at, Vec3 normal) {
        if (!ready(Minecraft.getInstance().level) || POOL.full()) return;
        var fx=BlastProfile.LIGHT;
        spawn(EMBER, at, normal.scale(.032).add(0,.046,0), Vec3.ZERO, fx.flashTicks, fx.radius, .97, .55);
        spawn(PALE, at, normal.scale(.027).add(0,.057,0), Vec3.ZERO, fx.smokeTicks, .5*fx.smokeDiameter, .25, .68);
        sparks(at,normal,fx,fx.sparks + RNG.nextInt(5) - 2);
    }

    /** Thin incandescent strike attached to the skin, with no blast or pressure front. */
    public static void strike(Vec3 at, Vec3 normal, double scale) {
        if (!ready(Minecraft.getInstance().level)) return;
        spawn(EMBER,at,normal.scale(.015),Vec3.ZERO,1.95,.31+.42*scale,1,.5);
    }

    private static void sparks(Vec3 at, Vec3 normal, BlastProfile fx, int count) {
        for (int i=0; i<count; i++) {
            Vec3 ray=radial();
            if (ray.dot(normal)<0) ray=ray.scale(-1);
            Vec3 speed=ray.add(normal.scale(.15)).scale(vary(fx.speed));
            spawn(SPARK, at.add(speed.scale(.23)), speed, Vec3.ZERO,
                    fx==BlastProfile.LIGHT ? 2.6 : fx.flashTicks+1.4, .014+.015*fx.radius, .99, .79);
        }
    }

    private static void charge(Vec3 at, Vec3 normal, BlastProfile fx, int quality) {
        if (fx==BlastProfile.LIGHT) {
            ignition(at,normal);
            return;
        }
        double r=fx.smokeDiameter*.5;
        Vec3 center=at.add(normal.scale(.29*fx.radius));
        boolean small=fx==BlastProfile.COMPACT || fx==BlastProfile.MEDIUM;
        spawn(small ? EMBER : CORE,center,small ? Vec3.ZERO : normal,Vec3.ZERO,fx.flashTicks,fx.radius,1,1);
        if (quality==0) return;
        boolean compact=fx==BlastProfile.COMPACT;
        spawn(SOOT,center,normal.scale(.036),Vec3.ZERO,fx.smokeTicks,r,compact ? .65 : .84,.64);
        double phase=noise()*Math.PI;
        // Stagger the lift so the first puff stays seated on the impact face.
        int layers=compact ? 1 : quality+1;
        for (int i=1; i<=layers; i++) {
            double k=(double)i/layers, a=phase+i*2.4;
            Vec3 lift=new Vec3(.042*Math.cos(a),k*(compact ? .075 : .2),.042*Math.sin(a)).scale(r);
            spawn(SOOT,center,lift,Vec3.ZERO,
                    fx.smokeTicks*(.77+.23*k),r*(.60+.17*k),compact ? .49 : .84,.79);
        }
        if (!small && normal.y>.55) {
            int count=4*quality;
            for (int i=0; i<count; i++) {
                double a=phase+i*(2*Math.PI/count)+noise()*.13;
                Vec3 drift=new Vec3(Math.cos(a),.078,Math.sin(a)).scale(vary(.29*r));
                spawn(SOIL,at,drift,Vec3.ZERO,.54*fx.smokeTicks,.48*r,.53,.74);
            }
        }
        sparks(at,normal,fx,quality==2 ? fx.sparks : fx.sparks/2);
    }

    /** Two bright streaks follow the outgoing tangent, sharing the distant hit budget. */
    public static void farRicochet(Vec3 at, Vec3 direction, double distance) {
        if (!ready(Minecraft.getInstance().level) || POOL.full() || farHits>=12) return;
        ++farHits;
        for (int i=0; i<2; ++i) {
            Vec3 ray=direction.scale((i==0 ? 1 : .68)*Math.max(2.5,.004*distance)).add(radial().scale(.24));
            spawn(SPARK,at.add(ray.scale(.32)),ray,Vec3.ZERO,3.2,distance*.00054,1,.69);
        }
    }

    // At most two pooled puffs per distant hit. Keep the remaining slots for local fire.
    public static void lightContact(Vec3 at, Vec3 face, HitSfxMaterial material, boolean distant) {
        if (!ready(Minecraft.getInstance().level) || POOL.full()) return;
        if (distant && farHits++ >= 12) return;
        if (!distant && material == HitSfxMaterial.STEEL) {
            int count = 2 + RNG.nextInt(3);
            for (int i=0; i<count; ++i) {
                Vec3 v=face.add(noise(),noise(),noise()).normalize().scale(.055);
                spawn(SPARK,at,v,Vec3.ZERO,2,.014,.92,.72);
            }
        } else if (material != HitSfxMaterial.WATER) {
            spawn(SOIL,at,new Vec3(0,.014,0),Vec3.ZERO,5,distant ? .24 : .16,distant ? .18 : .32,.75);
        }
    }

    public static void farImpact(Vec3 at, AircraftCannonProfile gun, HitSfxMaterial material, boolean skin,
                                 CannonImpact.Burst burst, double distance) {
        if (gun == AircraftCannonProfile.HMG_127 || burst == CannonImpact.Burst.NONE) {
            lightContact(at,new Vec3(0,1,0),material,true);
            return;
        }
        if (!ready(Minecraft.getInstance().level) || POOL.full() || farHits>=12) return;
        ++farHits;
        var fx=BlastProfile.of(gun.caliberMm);
        double scale=Math.max(.6*fx.smokeDiameter,distance*.0015);
        Vec3 center=at.add(0,scale*.24,0);
        if (skin) {
            spawn(EMBER,center,Vec3.ZERO,Vec3.ZERO,2,scale,.95,.8);
            return;
        }
        boolean air=burst==CannonImpact.Burst.AIR;
        boolean water=material==HitSfxMaterial.WATER && !air;
        if (burst.explosionFlash())
            spawn(CORE,center,Vec3.ZERO,Vec3.ZERO,fx.flashTicks,Math.max(fx.radius,scale),1,1);
        Vec3 lift=new Vec3(.022*noise(),(water ? .24 : .12)*scale,.022*noise());
        spawn(air ? SOOT : water ? SPRAY : DUST_COLUMN,center,lift,Vec3.ZERO,
                water ? 8 : Math.min(14,fx.smokeTicks),scale,.92,.78);
    }

    public static void burst(Vec3 at, AircraftCannonProfile gun, CannonAmmo ammo, boolean internal, Vec3 normal) {
        if (gun == AircraftCannonProfile.HMG_127 || ammo != CannonAmmo.HEI && ammo != CannonAmmo.APHE && ammo != CannonAmmo.VT) return;
        Minecraft mc = Minecraft.getInstance();
        if (!gun.accepts(ammo) || !ready(mc.level) || POOL.full()) return;
        double distance = at.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition());
        if (distance <= 192*192) com.yourname.radaraddon.weather.client.WonderAtmosphereClient.combat();
        if (!Double.isFinite(distance) || distance > CannonHitPacket.FX_RANGE*CannonHitPacket.FX_RANGE) return;
        if (distance>200*200) {
            farImpact(at,gun,HitSfxMaterial.EARTH,false,internal ? CannonImpact.Burst.INTERNAL :
                    CannonImpact.Burst.CONTACT,Math.sqrt(distance));
            return;
        }
        CannonVisuals fx = CannonVisuals.of(gun);
        int quality = detail(mc,distance);
        if (ammo==CannonAmmo.HEI) {
            charge(at,normal,BlastProfile.of(gun.caliberMm),quality);
            return;
        }
        if (internal || quality==0) {
            blast(at,fx,ammo,internal,quality);
            return;
        }
        // Keep the dense column anchored at the plate. The incandescent lobes expand
        // out of that face, so a grazing view never cuts one large sheet in half.
        double extent=fx.burstFlash(ammo);
        Vec3 cross=normal.cross(Math.abs(normal.y)<.92 ? new Vec3(0,1,0) : new Vec3(1,0,0)).normalize();
        Vec3 tangent=normal.cross(cross);
        double phase=noise()*Math.PI;
        for (int i=0; i<quality+2; i++) {
            double turn=phase + 2.4*i;
            Vec3 lobe=cross.scale(Math.cos(turn)).add(tangent.scale(Math.sin(turn)));
            Vec3 center=at.add(lobe.scale(vary(.32*extent))).add(normal.scale(vary(.29*extent)));
            spawn(FLASH,center,lobe,Vec3.ZERO,vary(2.1),vary(.43*extent),.8,1);
        }
        blast(at,fx,ammo,false,quality,normal);
    }

    private static void blast(Vec3 origin, CannonVisuals fx, CannonAmmo ammo, boolean internal, int detail) {
        blast(origin,fx,ammo,internal,detail,Vec3.ZERO);
    }

    private static void blast(Vec3 origin, CannonVisuals fx, CannonAmmo ammo, boolean internal, int detail, Vec3 normal) {
        boolean vt = ammo == CannonAmmo.VT;
        double flash = fx.burstFlash(ammo), radius = fx.burstSmoke(ammo), speed = fx.fragmentSpeed(ammo);
        Vec3 light = origin.add(radial().scale(flash*(vt ? .65 : .048))).add(normal.scale(flash*.37));
        spawn(FLASH, light, radial(), Vec3.ZERO, internal ? 1.75 : vt ? 2.2 : 3.1, flash, 1, 1);
        if (detail == 0 && !vt) return;
        // Keep a dense centre. The lobes expand rapidly to the edge, then hang and disperse.
        double life = fx.smokeTicks()*(vt ? 1.46 : internal ? 1.12 : 1.77);
        spawn(SOOT, origin, Vec3.ZERO, Vec3.ZERO, life, radius, vt ? 1 : .66, .44);
        int lobes = vt ? 4 + detail : detail + 1;
        double phase = noise()*Math.PI;
        for (int i = 0; i < lobes; ++i) {
            double y = 1 - (2*i + 1.0)/lobes;
            double r = Math.sqrt(1 - y*y), a = phase + 2.4*i + noise()*.16;
            Vec3 dir = new Vec3(r*Math.cos(a), y, r*Math.sin(a));
            spawn(SOOT, origin.add(dir.scale(.075*radius)), dir.scale(.18*radius), Vec3.ZERO,
                    life*(1+noise()*.1), radius*(.74 + noise()*.045), vt ? .98 : .65, .46);
        }
        // Lift soot above the dense base. The airburst keeps its compact silhouette.
        int layers = vt ? 2 : 2 + detail;
        for (int i = 1; i <= layers; ++i) {
            double rise = (double)i/layers, a = phase + i*2.4;
            double speedY = radius*rise*(vt ? .103 : .37);
            Vec3 lift = new Vec3(.044*radius*Math.cos(a), speedY, .044*radius*Math.sin(a));
            spawn(SOOT, origin, lift, Vec3.ZERO, life*(1 + .17*rise),
                    radius*(.56+.32*rise), .88, .875);
        }
        int fragments = (vt ? 5 : 1) + 3*detail;
        for (int i = 0; i < fragments; ++i) {
            Vec3 dir = radial();
            spawn(SPARK, light.add(dir.scale(.33*flash)), dir.scale(speed*(1+noise()*.10)),
                    Vec3.ZERO, internal ? 3 : 4.35, .043*flash, .99, .81);
            if (vt && i < 2 + detail) {
                spawn(WISP, origin.add(dir.scale(.26*radius)), dir.scale(vary(.88*speed)), Vec3.ZERO,
                        life*.62, radius*.071, .58, .68);
            }
        }
    }

    private static CannonPuff spawn(int kind, Vec3 point, Vec3 motion, Vec3 drift,
                                    double life, double size, double opacity, double drag) {
        double lifespan = switch (kind) {
            case FLAME, SHOCK, CASE, EMBER, CORE, PALE, SOIL -> life;
            case SMOKE, SOOT -> life * (1 + noise()*.08);
            default -> vary(life);
        };
        CannonPuff p = kind == CASE ? CASINGS.next() :
                POOL.next(kind == FLASH || kind == FLAME || kind == EMBER || kind == CORE, lifespan);
        if (p == null) return null;
        p.kind = kind;
        p.windX=p.windY=p.windZ=0;
        p.bounces = p.rest = 0;
        p.size = switch (kind) {
            case CASE, SHOCK, SOOT, FLASH, EMBER, CORE, PALE, SOIL -> size;
            case SMOKE -> size * (1 + noise()*.09);
            default -> vary(size);
        };
        p.alpha = kind == SMOKE ? opacity : Math.min(1, vary(opacity));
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
        if (p.kind == FLAME || p.kind == FLASH || p.kind == SPARK || p.kind == EMBER || p.kind == CORE) return 0xf000f0;
        CELL.set(p.x, p.y, p.z);
        return world.hasChunkAt(CELL) ? LevelRenderer.getLightColor(world, CELL) : 0xc00000;
    }

    private static void advance(CannonPuff p) {
        if (p.kind == FLAME || p.kind == FLASH || p.kind == SHOCK || p.kind == CORE) return;
        p.ox = p.x;
        p.oy = p.y;
        p.oz = p.z;
        if (p.bounces >= 2) return;
        if (p.kind == SMOKE) {
            // Inherit the carrier, then surrender momentum to the slipstream.
            // Stationary guns have no slipstream, leaving only buoyancy and curl.
            double wind = .14*Math.pow(.66, p.age-1);
            p.vx += p.windX*wind;
            p.vy += p.windY*wind;
            p.vz += p.windZ*wind;
        }
        p.x += p.vx+p.dx;
        p.y += p.vy+p.dy;
        p.z += p.vz+p.dz;
        p.vx *= p.drag;
        p.vy *= p.drag;
        p.vz *= p.drag;
        // Fast propellant escape, rapid braking, then slip behind the carrier and disperse.
        double slip = p.kind == CASE ? .962 : p.kind == SPARK ? .87 : p.kind == SMOKE ? .46 : .71;
        p.dx *= slip;
        p.dy *= slip;
        p.dz *= slip;
        if (p.kind == CASE) {
            p.vy -= .032;
            bounce(p);
        } else if (p.kind == SPARK) p.vy -= .026;
        else {
            double curl = p.kind == WISP ? .003 : (.008+.009*p.size);
            p.vy += p.kind == SMOKE ? .019 + .012*p.size : .006;
            p.vx += curl*Math.cos(p.angle+p.age*p.roll);
            p.vz += curl*Math.sin(p.angle+p.age*p.roll);
        }
        if ((p.age & 3) == 0) p.light = light(p);
    }

    private static void bounce(CannonPuff p) {
        if (p.bounces >= 2 || p.y >= p.oy) return;
        double clearance = p.diameter*.5;
        CELL.set(p.x, p.y-clearance, p.z);
        if (!world.hasChunkAt(CELL)) return;
        var shape = world.getBlockState(CELL).getCollisionShape(world, CELL);
        if (shape.isEmpty()) return;
        double top = CELL.getY() + shape.max(net.minecraft.core.Direction.Axis.Y) + clearance;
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
        farHits=farFlashes=0;
        POOL.tick();
        CASINGS.tick();
        for (int i = 0; i < CASINGS.size(); ++i) advance(CASINGS.get(i));
        for (int i = 0; i < POOL.size(); ++i) advance(POOL.get(i));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        if ((POOL.size() != 0 || CASINGS.size() != 0) && CannonFxDraw.stage(event)
                && world == Minecraft.getInstance().level) CannonFxDraw.draw(event, world, POOL, CASINGS);
    }

    private static void reset() {
        world = null;
        farHits=farFlashes=0;
        POOL.clear();
        CASINGS.clear();
    }

    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (world == event.getLevel()) reset();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }
}

final class CannonPuff {
    int age, kind, light, tint, bounces, rest;
    double rx, ry, rz, distance, windX, windY, windZ;
    double life, size, alpha, angle, roll, drag, diameter;
    double x, y, z, ox, oy, oz, vx, vy, vz, dx, dy, dz;
    ShipAnchorPoint anchor;
}

/** Reserve the last slots for muzzle light and detonation flashes. */
final class CannonPuffs {
    static final int CAPACITY = 384, MAX_BIRTHS = 88;
    private final CannonPuff[] slots = new CannonPuff[CAPACITY];
    private int live, births;

    int size() { return live; }
    int births() { return births; }
    boolean full() { return births >= MAX_BIRTHS || live >= CAPACITY; }
    CannonPuff get(int i) { return slots[i]; }

    CannonPuff next(boolean urgent, double life) {
        if (births >= MAX_BIRTHS - (urgent ? 0 : 8) || live >= CAPACITY - (urgent ? 0 : 28)) return null;
        CannonPuff p = slots[live];
        if (p == null) slots[live] = p = new CannonPuff();
        live++;
        births++;
        p.age = 0;
        p.life = life;
        return p;
    }

    void tick() {
        births = 0;
        for (int i = live - 1; i >= 0; --i) {
            CannonPuff p = slots[i];
            if (++p.age - 1 >= p.life) {
                p.anchor = null;
                slots[i] = slots[--live];
                slots[live] = p;
            }
        }
    }

    void clear() {
        for (int i = 0; i < live; ++i) slots[i].anchor = null;
        live = births = 0;
    }
}

/** Fixed lifetime makes expiration FIFO. Recycle the oldest slot under sustained fire. */
final class CannonCasings {
    static final int MAX_CASINGS = 160, LIFE = 28;
    private final CannonPuff[] slots = new CannonPuff[MAX_CASINGS];
    private int head, size;

    int size() { return size; }
    CannonPuff get(int i) { return slots[(head+i)%MAX_CASINGS]; }

    CannonPuff next() {
        int slot = (head+size)%MAX_CASINGS;
        if (size == MAX_CASINGS) head = (head+1)%MAX_CASINGS;
        else ++size;
        CannonPuff p = slots[slot];
        if (p == null) slots[slot] = p = new CannonPuff();
        p.age = 0;
        p.life = LIFE;
        return p;
    }

    void tick() {
        for (int i = 0; i < size; ++i) ++get(i).age;
        while (size != 0 && get(0).age > LIFE) {
            head = (head+1)%MAX_CASINGS;
            --size;
        }
    }

    void clear() { head = size = 0; }
}
