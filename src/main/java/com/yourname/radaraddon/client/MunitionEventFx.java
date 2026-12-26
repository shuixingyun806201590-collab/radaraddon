package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.munition.runtime.MunitionPresentationPolicy;
import com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.bread.client.particle.DetachedBreadExplosionParticle;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class MunitionEventFx {
    private static final int MAX_SOUNDS=8,MAX_SEEN=256;
    private static final LinkedHashMap<MunitionFxStamp,Long> SEEN=new LinkedHashMap<>();
    private static final ArrayList<MunitionPendingSound> SOUNDS=new ArrayList<>();
    private static ClientLevel world;
    private static long ticks;
    private MunitionEventFx() {}
    private static boolean ensureWorld(Minecraft mc) {
        if(world!=mc.level) {
            for(var p:SOUNDS) if(p.played) mc.getSoundManager().stop(p.sound);
            SOUNDS.clear(); SEEN.clear(); ticks=0; world=mc.level;
        }
        return world!=null;
    }
    public static void accept(MunitionEventPacket p) {
        Minecraft mc=Minecraft.getInstance();
        if(!ensureWorld(mc)||!p.valid()||!world.dimension().location().equals(p.dimension()))return;
        var stamp=new MunitionFxStamp(p.id(),p.tick(),p.eventType(),p.x(),p.y(),p.z());
        if(SEEN.containsKey(stamp))return;
        while(SEEN.size()>=MAX_SEEN)SEEN.remove(SEEN.keySet().iterator().next());
        SEEN.put(stamp,ticks);
        if(p.eventType()==1 && p.kind()>=0) {
            MunitionDisplay.detonated(p.id());
            com.yourname.radaraddon.client.director.DirectorRecorder.impact(world, p.id(), p.x(), p.y(), p.z());
        }
        if(p.eventType()==1 && p.kind()<0)JdamFallLoopSound.terminalIfBound(p.id());
        Vec3 cam=mc.gameRenderer.getMainCamera().getPosition();
        double dist=cam.distanceToSqr(p.x(),p.y(),p.z());
        if(!MunitionPresentationPolicy.detachedFx(dist,world.hasChunkAt(BlockPos.containing(p.x(),p.y(),p.z()))))return;
        if(p.eventType()!=1)return;
        double distance = Math.sqrt(dist);
        // Same large and small animated sheets as Bread's AGM and ground missile detonations.
        int large = p.radius() < 8 ? 2 : p.radius() < 32 ? 4 : 8;
        int small = large == 8 ? 14 : large * 2;
        if (MissileSmokeBudget.reserveBurst(world, world.getGameTime(), large, 360))
            burst(mc, p, distance, large, true);
        if (MissileSmokeBudget.reserveBurst(world, world.getGameTime(), small, 120))
            burst(mc, p, distance, small, false);
        if(SOUNDS.size()<MAX_SOUNDS) {
            float volume=(float)Math.max(.05,Math.min(1.0,1.0/(1+distance/128)));
            // Non-positionally attenuated audio would be louder than nearby native sound; use the real source.
            // Move attenuation into the bounded volume curve for long-distance cosmetic playback.
            var sound=new SimpleSoundInstance(MianbaosModernwarfareModSounds.EXPLODE_FAR_SOUND3.get().getLocation(),SoundSource.BLOCKS,volume,
                    p.radius()<8?1.2f:p.radius()<32?1f:.8f,RandomSource.create(),false,0,
                    net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,p.x(),p.y(),p.z(),false);
            SOUNDS.add(new MunitionPendingSound(sound,ticks+(long)Math.ceil(distance/343*20)));
        }
    }
    private static void burst(Minecraft mc, MunitionEventPacket event, double distance, int count, boolean large) {
        var type = large ? MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get()
                : MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
        var random = world.random;
        float scale = (float)Math.max(1, Math.min(8, Math.sqrt(event.radius() / 4.0)));
        float minimum = (float)(distance * (large ? .050 : .032));
        double spread = Math.max(large ? .8 : 1.2, Math.max(event.radius() * .12, distance * .011));
        for (int i = 0; i < count; i++) {
            var particle = mc.particleEngine.createParticle(type, event.x() + random.nextGaussian() * spread,
                    event.y() + random.nextGaussian() * spread * .75, event.z() + random.nextGaussian() * spread,
                    random.nextGaussian() * .08, random.nextGaussian() * .08, random.nextGaussian() * .08);
            if (particle instanceof DetachedBreadExplosionParticle bread) bread.displayAtDistance(scale, minimum);
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();if(!ensureWorld(mc))return;
        ticks++;
        if (SEEN.isEmpty() && SOUNDS.isEmpty()) return;
        SEEN.entrySet().removeIf(x->ticks-x.getValue()>200);
        for(var it=SOUNDS.iterator();it.hasNext();) {
            var p=it.next();
            if(!p.played && ticks>=p.due){mc.getSoundManager().play(p.sound);p.played=true;p.started=ticks;}
            else if(p.played && ticks-p.started>5 && !mc.getSoundManager().isActive(p.sound))it.remove();
            else if(p.played && ticks-p.started>200){mc.getSoundManager().stop(p.sound);it.remove();}
        }
    }
}
