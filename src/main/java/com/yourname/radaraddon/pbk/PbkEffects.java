package com.yourname.radaraddon.pbk;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

public final class PbkEffects {
    private PbkEffects(){}
    public static void burst(ServerLevel l,Vec3 p,boolean opening){
        l.sendParticles(ParticleTypes.FLASH,p.x,p.y,p.z,1,0,0,0,0);
        l.sendParticles(PbkContent.BURST,p.x,p.y,p.z,opening?1:3,.12,.12,.12,.035);
        l.sendParticles(PbkContent.SMOKE,p.x,p.y,p.z,opening?8:4,.2,.12,.2,.15);
        l.sendParticles(ParticleTypes.CRIT,p.x,p.y,p.z,opening?12:8,.25,.2,.25,.55);
        l.playSound(null,p.x,p.y,p.z,SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,opening?1.5f:2.5f,opening?1.35f:1.05f);
    }
}
