package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.ScreenShakePacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-side effects at actual world contacts. No event registration or persistent shock objects. */
final class S50Impact {
    private S50Impact() {}

    /** Negative duration selects a camera-only pulse. Positive durations remain gun recoil. */
    static void shake(ServerLevel level,Vec3 at,double radius,float amplitude,int ticks) {
        if (!VsPhysics.isLiveLevel(level) || at==null || !(radius>0) || !Double.isFinite(at.lengthSqr())) return;
        for (var player:level.players()) {
            double d2=player.distanceToSqr(at);
            if (d2>=radius*radius) continue;
            float strength=(float)(amplitude*(1-Math.sqrt(d2)/radius));
            if (strength>0) RadarAddonNetwork.sendToClient(player,new ScreenShakePacket(strength,-ticks));
        }
    }

    /** An annular front. A packet with count zero carries directed velocity. Sample
     * locally at each ray, skipping holes and absent chunks instead of inventing dirt. */
    static void burst(ServerLevel level,Vec3 ground,double radius,int count) {
        if (!VsPhysics.isLiveLevel(level) || ground==null || !Double.isFinite(ground.lengthSqr()+radius)) return;
        int rays=Math.min(24,count);
        double phase=level.random.nextDouble()*.5;
        for (int i=0;i<rays;i++) {
            double angle=i*Math.PI*2/rays+phase, dx=Math.cos(angle), dz=Math.sin(angle);
            double x=ground.x+radius*dx, z=ground.z+radius*dz;
            BlockPos base=BlockPos.containing(x,ground.y-.12,z);
            for (int offset=1;offset>=-2;offset--) {
                BlockPos pos=base.above(offset);
                var block=LoadedBlocks.state(level,pos);
                if (block==null) break;
                if (block.isAir() || !block.getFluidState().isEmpty()) continue;
                double y=pos.getY()+1.12;
                level.sendParticles(ParticleTypes.CLOUD,x,y,z,0,dx,.13,dz,.68);
                if ((i&1)==0) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK,block),
                        x,y,z,0,dx,.8,dz,.48);
                if (i%6==0) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,x,y,z,2,.35,.15,.35,.025);
                break;
            }
        }
    }

    static void slam(ServerLevel level,Object ship,Vec3 at,boolean friendly) {
        if (!VsPhysics.isLiveLevel(level) || !Double.isFinite(at.lengthSqr())) return;
        BionicSounds.play(level,at,"land_impact");
        level.playSound(null,at.x,at.y,at.z,SoundEvents.ANVIL_LAND,SoundSource.HOSTILE,2.4f,.52f);
        level.playSound(null,at.x,at.y,at.z,SoundEvents.STONE_BREAK,SoundSource.HOSTILE,2.3f,.64f);
        shake(level,at,32,4.2f,14);
        burst(level,at,2,14);

        // Keep the same side, owner, seat, player-mode and PvP vetoes as the claw.
        var bodies=new ArrayList<LivingEntity>(24);
        level.getEntities(EntityTypeTest.forClass(LivingEntity.class),new AABB(at,at).inflate(14,4,14),
                e->(e instanceof Player || e instanceof SoldierMob) && e.isAlive() && !e.isPassenger(),bodies,128);
        for (LivingEntity e:bodies) {
            double x=e.getX()-at.x,z=e.getZ()-at.z,r=Math.hypot(x,z);
            if (r>=14 || Math.abs(e.getY()-at.y)>3 || !StalkerPerception.mayHold(level,ship,friendly,e)) continue;
            boolean inner=r<=6;
            double fade=inner ? 1 : (14-r)/8;
            if (!e.hurt(level.damageSources().generic(),inner ? 22f : (float)(14*fade))) continue;
            double speed=(inner ? .64 : 1.32*fade)/Math.max(.01,r);
            e.push(x*speed,inner ? 1.12 : .46*fade,z*speed);
            e.hurtMarked=true;
            if (inner && e.isAlive()) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,36,2));
        }
    }
}
