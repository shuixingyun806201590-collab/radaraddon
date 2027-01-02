package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.client.HitSfxClient;
import com.yourname.radaraddon.sfx.hit.HitSfxRules;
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

/** Client side only. All local feedback comes from the same resolved contact. */
public final class CannonImpactFx {
    private CannonImpactFx() {}

    private static void sound(CannonHitPacket hit, int cue) {
        if (hit.id() < 0) return; // Dual turret impact audio travels with its original contact.
        int range=CannonSoundRules.range(hit.gun());
        if (Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(
                hit.point().wx,hit.point().wy,hit.point().wz)>range*range) return;
        CannonAudioClient.receive(new CannonAudioPacket(hit.dimension(),hit.id(),hit.gun(),cue,hit.point()));
    }

    public static void receive(CannonHitPacket hit) {
        Minecraft mc=Minecraft.getInstance();
        ClientLevel level=mc.level;
        if (level==null || !level.dimension().location().equals(hit.dimension())) return;
        Vec3 at=ShipAnchor.resolve(level,hit.point());
        double distance=mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(at);
        boolean light=hit.gun()==AircraftCannonProfile.HMG_127;
        boolean distant=distance>200*200;
        boolean visible=distance<=CannonHitPacket.FX_RANGE*CannonHitPacket.FX_RANGE
                && (distant || light || !hit.gun().rapid() || hit.tracer() || hit.debris());
        var ammo=hit.ammo();
        var material=hit.material();
        if(light && hit.id()<0){
            var point=hit.point();
            CannonTraces.stop(hit.id(),new Vec3(point.wx,point.wy,point.wz));
            if(!visible)return;
            if(distant){
                level.addParticle(net.minecraft.core.particles.ParticleTypes.POOF,at.x,at.y,at.z,0,.015,0);
            }else contact(level,at,hit.flight(),hit.normal(),CannonAmmo.APDS,material,hit.kind(),.55);
            return;
        }
        boolean armor = HitSfxRules.armor(hit.domain());
        if (armor) {
            HitSfxClient.armor(hit.domain(), hit.kind(), CannonImpact.caliber(hit.gun().caliberMm), at, 1);
            if (hit.point().onShip() && distance < 16)
                com.yourname.radaraddon.client.ClientPacketHooks.screenShake(
                        new com.yourname.radaraddon.network.ScreenShakePacket((float)(.12*(1-Math.sqrt(distance)/4)),1),0);
        }
        if (hit.kind()==HitSfxKind.RICOCHET) {
            var point=hit.point();
            CannonTraces.ricochet(hit,new Vec3(point.wx,point.wy,point.wz));
            if (!armor) sound(hit,CannonAudioPacket.SKIP);
            if (distance<=CannonHitPacket.FX_RANGE*CannonHitPacket.FX_RANGE) {
                Vec3 v=unit(hit.flight(),UP.scale(-1));
                Vec3 face=unit(hit.normal(),UP);
                if (v.dot(face)>0) face=face.scale(-1);
                Vec3 spot=at.add(face.scale(.055));
                double scale=CannonVisuals.of(hit.gun()).impactScale();
                if (distant) CannonEffects.farRicochet(spot,reflected(v,face),Math.sqrt(distance));
                else {
                    CannonEffects.strike(spot,face,scale);
                    steel(level,spot,v,face,ammo,hit.kind(),scale);
                }
            }
            return;
        }
        // Only a loaded kinetic water entry can be nonterminal.
        if (material!=HitSfxMaterial.WATER || hit.debris() || hit.burst()!=CannonImpact.Burst.NONE) {
            var p=hit.point();
            CannonTraces.stop(hit.id(),new Vec3(p.wx,p.wy,p.wz));
        }
        CannonVisuals fx = CannonVisuals.of(hit.gun());
        var burst = hit.burst();
        boolean skin=(hit.point().onShip() || material==HitSfxMaterial.STEEL)
                && burst!=CannonImpact.Burst.AIR && burst!=CannonImpact.Burst.INTERNAL && material!=HitSfxMaterial.WATER;
        if (burst==CannonImpact.Burst.NONE || burst==CannonImpact.Burst.CONTACT) {
            // The per-bore HE sample already contains the initial strike.
            if (!armor && ammo!=CannonAmmo.HEI) sound(hit,CannonImpact.cue(hit.kind(),material));
            if (skin && !distant) {
                Vec3 v=unit(hit.flight(),UP.scale(-1));
                Vec3 face=unit(hit.normal(),v.scale(-1));
                Vec3 spot=at.add(face.scale(.055));
                CannonEffects.strike(spot,face,fx.impactScale());
                steel(level,spot,v,face,ammo,hit.kind(),fx.impactScale());
            } else if (visible && !distant && !skin) {
                if (light && ammo==CannonAmmo.API && material!=HitSfxMaterial.WATER) {
                    Vec3 face=unit(hit.normal(),unit(hit.flight().scale(-1),UP));
                    CannonEffects.ignition(at.add(face.scale(.055)),face);
                } else contact(level,at,hit.flight(),hit.normal(),ammo,material,hit.kind(),fx.impactScale());
            }
            if (ammo==CannonAmmo.API &&
                    (light && material!=HitSfxMaterial.WATER || material==HitSfxMaterial.STEEL || material==HitSfxMaterial.WOOD))
                sound(hit,CannonAudioPacket.IGNITE);
        }
        if (burst.explosionSfx()) {
            sound(hit,switch (burst) {
                case INTERNAL -> CannonAudioPacket.INTERNAL;
                case AIR -> CannonAudioPacket.AIRBURST;
                case CONTACT -> CannonAudioPacket.BLAST;
                case NONE -> throw new IllegalStateException("Unexpected blast cue");
            });
        }
        if (!visible) return;
        if (distant) {
            CannonEffects.farImpact(at,hit.gun(),material,skin,burst,Math.sqrt(distance));
            return;
        }
        if (skin || !burst.explosionFlash()) return;
        if (burst==CannonImpact.Burst.AIR) {
            CannonEffects.emit(new CannonFxPacket(hit.gun(),true,hit.point(),hit.flight(),EAST,Vec3.ZERO,hit.sourceShip()));
        } else {
            boolean delayed = burst==CannonImpact.Burst.INTERNAL;
            Vec3 face = unit(hit.normal(),unit(hit.flight().scale(-1),UP));
            Vec3 focus = delayed ? at : at.add(face.scale(ammo==CannonAmmo.HEI ? .055 : .08+.24*fx.burstFlash(ammo)));
            CannonEffects.burst(focus,hit.gun(),ammo,delayed,face);
            if (!light) debris(level,delayed ? focus : at.add(face.scale(.04)),face,material,fx,ammo,delayed);
        }
    }

    private static void debris(ClientLevel level, Vec3 at, Vec3 face, HitSfxMaterial material,
                               CannonVisuals fx, CannonAmmo ammo, boolean internal) {
        ParticleOptions chips = switch (material) {
            case WOOD -> Dust.WOOD;
            case EARTH -> Dust.DIRT;
            case WATER -> ParticleTypes.SPLASH;
            case CONCRETE -> Dust.CHALK;
            case STEEL -> Dust.METAL;
        };
        var r = level.random;
        double speed = fx.fragmentSpeed(ammo)*(internal ? .42 : .65);
        int fragments = 2 + fx.gunGasCount()/2;
        for (int i=0; i<fragments; i++) {
            Vec3 eject = face.scale(.2+r.nextDouble()*.5)
                    .add(r.nextGaussian()*.52,r.nextDouble()*.85,r.nextGaussian()*.52).scale(speed);
            ray(level,chips,at.add(eject.scale(.23)),eject);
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
        static final BlockParticleOption METAL = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState());
        static final BlockParticleOption WOOD = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState());

        private static DustColorTransitionOptions dust(float r, float g, float b, float x, float y, float z, float size) {
            return new DustColorTransitionOptions(new Vector3f(r,g,b), new Vector3f(x,y,z), size);
        }
    }

    private static void contact(ClientLevel level, Vec3 world, Vec3 direction, Vec3 normal,
                        CannonAmmo ammo, HitSfxMaterial material, HitSfxKind kind, double scale) {
        if (level == null || material == null || kind == null || kind.flyby()
                || (ammo != CannonAmmo.APDS && ammo != CannonAmmo.API && ammo != CannonAmmo.APHE)
                || !finite(world)) return;

        Vec3 v = unit(direction, Vec3.ZERO);
        Vec3 n = unit(normal, v == Vec3.ZERO ? UP : v.scale(-1));
        if (v == Vec3.ZERO) v = n.scale(-1);
        if (v.dot(n) > 0) n = n.scale(-1);
        Vec3 at = world.add(n.scale(.045));
        switch (material) {
            case WOOD -> {
                cloud(level, Dust.WOOD, at, 3+(int)(6*scale), .067*scale, .18*scale);
                if (ammo == CannonAmmo.API) {
                    cloud(level, ParticleTypes.SMALL_FLAME, at, 2, .04, .02);
                    cloud(level, Dust.EMBER, at, 3, .03, .02);
                }
            }
            case EARTH -> {
                cloud(level, Dust.DIRT, at, 2+(int)(5*scale), .062*scale, .22*scale);
                cloud(level, Dust.SOIL, at.add(n.scale(.06)), 3, .10*scale, .075*scale);
            }
            case WATER -> {
                cloud(level, ParticleTypes.SPLASH, world.add(0,.035,0), 6, .046*scale, .14*scale);
                for (int i=1;i<=3;i++) ray(level, ParticleTypes.SPLASH, at.add(0,i*.12*scale,0), UP.scale(i*.09*scale));
            }
            case CONCRETE -> {
                cloud(level, Dust.CHALK, at, 3+(int)(5*scale), .057*scale, .2*scale);
                cloud(level, Dust.STONE, at.add(n.scale(.065)), 3, .095*scale, .061*scale);
            }
            case STEEL -> steel(level, at, v, n, ammo, kind, scale);
        }
    }

    private static void steel(ClientLevel level, Vec3 at, Vec3 v, Vec3 n,
                              CannonAmmo ammo, HitSfxKind kind, double scale) {
        boolean skip = kind == HitSfxKind.RICOCHET;
        boolean needle = ammo == CannonAmmo.APDS;
        Vec3 axis = skip ? reflected(v,n) : n.subtract(v.scale(needle ? .42 : 1.55)).normalize();
        Vec3 across = unit(axis.cross(n),axis.cross(Math.abs(axis.y)<.9 ? UP : EAST).normalize());
        Vec3 along = axis.cross(across);
        double spread = skip ? .09 : needle ? .57 : .91;
        double speed = (skip ? 1.75 : needle ? 1.17 : 1.06)*scale;
        var r = level.random;
        int count = 10+r.nextInt(7);
        for (int i=0; i<count; i++) {
            Vec3 dir = axis.add(along.scale(spread*r.nextGaussian()))
                    .add(across.scale(spread*.45*r.nextGaussian())).normalize();
            if (dir.dot(n)<0) dir=reflected(dir,n);
            Vec3 jet = dir.scale(speed*(.4+.81*r.nextDouble()));
            CannonEffects.splinter(at.add(jet.scale(r.nextDouble()*(skip ? .61 : .18))),jet,
                    (.024+.014*r.nextDouble())*Math.max(.8,scale));
        }
        if (skip) return;
        if (ammo==CannonAmmo.API) {
            cloud(level,ParticleTypes.SMALL_FLAME,at,2,.045*scale,.015);
            cloud(level,Dust.EMBER,at,3,.033*scale,.015);
        } else ray(level,ParticleTypes.SMOKE,at,n.scale(.025).add(0,.022,0));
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
