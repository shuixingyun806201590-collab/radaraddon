package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.sfx.hit.HitSfxKind;
import com.yourname.radaraddon.sfx.hit.HitSfxMaterial;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Minecraft;
import com.yourname.radaraddon.cannon.client.CannonAudioClient;
import com.yourname.radaraddon.cannon.client.CannonEffects;
import com.yourname.radaraddon.cannon.client.CannonTraces;
import com.yourname.radaraddon.cannon.seat.CannonAudioPacket;
import com.yourname.radaraddon.vs2.ShipAnchor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import static com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes.*;

/** Client side only. All local feedback comes from the same resolved contact. */
public final class CannonImpactFx {
    private CannonImpactFx() {}

    private static void sound(CannonHitPacket hit, int cue) {
        CannonAudioClient.receive(new CannonAudioPacket(hit.dimension(),hit.id(),hit.gun(),cue,hit.point()));
    }

    public static void receive(CannonHitPacket hit) {
        Minecraft mc=Minecraft.getInstance();
        ClientLevel level=mc.level;
        if (level==null || !level.dimension().location().equals(hit.dimension())) return;
        Vec3 at=ShipAnchor.resolve(level,hit.point());
        double distance=mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(at);
        boolean visible=distance<128*128 && (!hit.gun().rapid() || hit.tracer() || hit.debris());
        var ammo=hit.ammo();
        var material=hit.material();
        if (material!=HitSfxMaterial.WATER) {
            var p=hit.point();
            CannonTraces.stop(hit.id(),new Vec3(p.wx,p.wy,p.wz));
        }
        if (hit.burst()==CannonImpact.Burst.NONE || hit.burst()==CannonImpact.Burst.CONTACT) {
            sound(hit,CannonImpact.cue(hit.kind(),material));
            if (visible) contact(level,at,hit.flight(),hit.normal(),ammo,material,hit.kind(),false);
            if (ammo==CannonAmmo.API && hit.kind()!=HitSfxKind.RICOCHET &&
                    (material==HitSfxMaterial.STEEL || material==HitSfxMaterial.WOOD))
                sound(hit,CannonAudioPacket.IGNITE);
        }
        switch (hit.burst()) {
            case NONE -> { return; }
            case INTERNAL -> {
                sound(hit,CannonAudioPacket.INTERNAL);
                if (visible) internal(level,at);
            }
            case AIR -> {
                sound(hit,CannonAudioPacket.AIRBURST);
                CannonEffects.emit(new CannonFxPacket(hit.gun(),true,hit.point(),hit.flight(),EAST,Vec3.ZERO,hit.sourceShip()));
                if (visible) {
                    cloud(level,NEWSMOKE_2.get(),at,2,.18,.04);
                    cloud(level,SHELLRACKEXPLODEPRACTICLEBLACKSMALL.get(),at,2,.12,.05);
                    cloud(level,SHELLRACKEXPLODEPRACTICLEORANGESMALL.get(),at.add(.13,.08,-.14),1,.04,.03);
                }
            }
            case CONTACT -> {
                sound(hit,CannonAudioPacket.BLAST);
                if (visible) {
                    cloud(level,EXPLOSIONBLAST.get(),at,1,.08,.08);
                    cloud(level,SHELLRACKEXPLODEPRACTICLEORANGESMALL.get(),at,2,.10,.04);
                    if (hit.debris()) cloud(level,SHELLRACKEXPLODEPRACTICLEGRAY.get(),at,3,.12,.06);
                }
            }
        }
    }


    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final class Dust {
        static final DustColorTransitionOptions STONE = dust(.81f,.81f,.78f, .54f,.55f,.57f, .84f);
        static final DustColorTransitionOptions SOIL = dust(.48f,.35f,.22f, .30f,.22f,.15f, .78f);
        static final DustColorTransitionOptions EMBER = dust(1,.31f,.045f, .51f,.07f,.015f, .56f);
        static final BlockParticleOption CHALK = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIORITE.defaultBlockState());
        static final BlockParticleOption DIRT = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState());
        static final BlockParticleOption WOOD = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState());

        private static DustColorTransitionOptions dust(float r, float g, float b, float x, float y, float z, float size) {
            return new DustColorTransitionOptions(new Vector3f(r,g,b), new Vector3f(x,y,z), size);
        }
    }

    static void contact(ClientLevel level, Vec3 world, Vec3 direction, Vec3 normal,
                        CannonAmmo ammo, HitSfxMaterial material, HitSfxKind kind, boolean lite) {
        if (lite || level == null || material == null || kind == null || kind.flyby()
                || (ammo != CannonAmmo.APDS && ammo != CannonAmmo.API && ammo != CannonAmmo.APHE)
                || !finite(world)) return;

        Vec3 v = unit(direction, Vec3.ZERO);
        Vec3 n = unit(normal, v == Vec3.ZERO ? UP : v.scale(-1));
        if (v == Vec3.ZERO) v = n.scale(-1);
        if (v.dot(n) > 0) n = n.scale(-1);
        Vec3 at = world.add(n.scale(.045));
        switch (material) {
            case WOOD -> {
                cloud(level, Dust.WOOD, at, 7, .067, .13);
                if (ammo == CannonAmmo.API) {
                    cloud(level, ParticleTypes.SMALL_FLAME, at, 2, .04, .02);
                    cloud(level, Dust.EMBER, at, 3, .03, .02);
                }
            }
            case EARTH -> {
                cloud(level, Dust.DIRT, at, 5, .062, .10);
                cloud(level, Dust.SOIL, at.add(n.scale(.06)), 3, .10, .045);
            }
            case WATER -> {
                cloud(level, ParticleTypes.SPLASH, world.add(0,.035,0), 6, .046, .12);
                for (int i=1;i<=3;i++) ray(level, ParticleTypes.SPLASH, at.add(0,i*.12,0), UP.scale(i*.09));
            }
            case CONCRETE -> {
                cloud(level, Dust.CHALK, at, 6, .057, .12);
                cloud(level, Dust.STONE, at.add(n.scale(.065)), 3, .095, .041);
            }
            case STEEL -> steel(level, at, v, n, ammo, kind);
        }
    }

    private static void steel(ClientLevel level, Vec3 at, Vec3 v, Vec3 n,
                              CannonAmmo ammo, HitSfxKind kind) {
        if (kind == HitSfxKind.RICOCHET) {
            Vec3 bounce = reflected(v, n);
            // Offset the streak from the face so even a nearly tangential hit reads at low FPS.
            for (int i = 0; i < 4; i++)
                spark(level, at.add(bounce.scale(.025*i*i)), bounce, .105 + .088*i);
            ray(level, SPARKWHITE.get(), at.add(bounce.scale(.34)), bounce.scale(.46));
            return;
        }
        if (ammo == CannonAmmo.APHE) {
            cloud(level, SPARK.get(), at, 4, .021, .095);
            return;
        }
        Vec3 across = unit(v.cross(n), n.cross(Math.abs(n.y) < .95 ? UP : EAST).normalize());
        Vec3 along = n.cross(across);
        if (ammo == CannonAmmo.APDS) {
            // Wide, thin fan in the plane of incidence with one incandescent leading point.
            Vec3 axis = n.add(along.scale(.19)).normalize();
            for (int i = -2; i <= 2; ++i) {
                if (i == 0) continue;
                Vec3 fan = axis.add(along.scale(.55*i)).add(across.scale(i%2==0 ? .13 : -.11));
                spark(level, at, fan, .41 - .06*Math.abs(i));
            }
            ray(level, SPARKWHITE.get(), at, axis.scale(.39));
            ray(level, ParticleTypes.SMOKE, at, n.scale(.025).add(0,.022,0));
        } else {
            // Tight entry-face backspray. Only a reported penetration gets a forward spark.
            Vec3 jet = n.subtract(v.scale(1.8)).normalize();
            spark(level, at, jet.add(across.scale(.09)), .23);
            spark(level, at, jet.subtract(across.scale(.13)), .17);
            ray(level, SPARKWHITE.get(), at, jet.scale(.29));
            if (kind == HitSfxKind.PENETRATE) spark(level, at, v, .34);
            cloud(level, HEAVYMACHINEGUNFIREPARTICLE_2.get(), at, 1, 0, 0);
            cloud(level, Dust.EMBER, at, 3, .033, .015);
        }
    }

    /** Call once at the already resolved delayed APHE position. */
    static void internal(ClientLevel level, Vec3 at) {
        if (level == null || !finite(at)) return;
        cloud(level, HEAVYMACHINEGUNFIREPARTICLE_1.get(), at, 1, 0, 0);
        cloud(level, ParticleTypes.SMALL_FLAME, at, 3, .058, .029);
        cloud(level, SPARK.get(), at, 4, .048, .14);
        cloud(level, ParticleTypes.SMOKE, at, 2, .06, .036);
    }

    private static boolean finite(Vec3 p) {
        return p != null && Double.isFinite(p.lengthSqr());
    }

    private static Vec3 unit(Vec3 v, Vec3 fallback) {
        return finite(v) && v.lengthSqr() > 1e-8 ? v.normalize() : fallback;
    }

    private static Vec3 reflected(Vec3 v, Vec3 n) {
        return v.subtract(n.scale(2*v.dot(n))).normalize();
    }

    private static void spark(ClientLevel level, Vec3 at, Vec3 axis, double speed) {
        // The existing warm spark halves its initial velocity on the client.
        ray(level, SPARK.get(), at, axis.normalize().scale(2*speed));
    }

    private static void ray(ClientLevel level, ParticleOptions particle, Vec3 at, Vec3 velocity) {
        level.addParticle(particle,at.x,at.y,at.z,velocity.x,velocity.y,velocity.z);
    }

    private static void cloud(ClientLevel level, ParticleOptions particle, Vec3 at, int count,
                              double spread, double speed) {
        var r=level.random;
        for (int i=0; i<count; ++i) {
            level.addParticle(particle,at.x+r.nextGaussian()*spread,at.y+r.nextGaussian()*.72*spread,
                    at.z+r.nextGaussian()*spread,r.nextGaussian()*speed,r.nextGaussian()*speed,r.nextGaussian()*speed);
        }
    }
}
