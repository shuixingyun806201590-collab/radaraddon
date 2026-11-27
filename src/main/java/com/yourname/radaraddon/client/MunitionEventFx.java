package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.munition.runtime.MunitionPresentationPolicy;
import com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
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
        Vec3 cam=mc.gameRenderer.getMainCamera().getPosition();
        double dist=cam.distanceToSqr(p.x(),p.y(),p.z());
        if(!MunitionPresentationPolicy.detachedFx(dist,world.hasChunkAt(BlockPos.containing(p.x(),p.y(),p.z()))))return;
        if(p.eventType()!=1)return;
        int count=p.radius()<8?6:p.radius()<32?12:24;
        // Preserve world size instead of a single tiny flash at long view distance.
        // This is a render-only scale, not a change to any damage radius.
        float scale=Math.max(1f,Math.min(32f,p.radius()*.35f));
        var flash=mc.particleEngine.createParticle(ParticleTypes.EXPLOSION,p.x(),p.y(),p.z(),0,0,0);
        if(flash!=null)flash.scale(scale);
        if(MissileSmokeBudget.tryReserve(world,world.getGameTime(),p.id(),p.x(),p.y(),p.z(),count,80)) {
            for(int i=0;i<count;i++) {
                double angle=i*Math.PI*2/count;
                double offset=Math.min(16,p.radius()*.2);
                var smoke=mc.particleEngine.createParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                        p.x()+Math.cos(angle)*offset,p.y(),p.z()+Math.sin(angle)*offset,
                        Math.cos(angle)*.12,.10,Math.sin(angle)*.12);
                if(smoke!=null)smoke.scale(Math.max(1f,scale*.5f));
            }
        }
        if(SOUNDS.size()<MAX_SOUNDS) {
            double distance=Math.sqrt(dist);
            float volume=(float)Math.max(.05,Math.min(1.0,1.0/(1+distance/128)));
            // Non-positionally attenuated audio would be louder than nearby native sound; use the real source.
            // Move attenuation into the bounded volume curve for long-distance cosmetic playback.
            var sound=new SimpleSoundInstance(SoundEvents.GENERIC_EXPLODE.getLocation(),SoundSource.BLOCKS,volume,
                    p.radius()<8?1.2f:p.radius()<32?1f:.8f,RandomSource.create(),false,0,
                    net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,p.x(),p.y(),p.z(),false);
            SOUNDS.add(new MunitionPendingSound(sound,ticks+(long)Math.ceil(distance/343*20)));
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END)return;
        Minecraft mc=Minecraft.getInstance();if(!ensureWorld(mc))return;
        ticks++;
        SEEN.entrySet().removeIf(x->ticks-x.getValue()>200);
        for(var it=SOUNDS.iterator();it.hasNext();) {
            var p=it.next();
            if(!p.played && ticks>=p.due){mc.getSoundManager().play(p.sound);p.played=true;p.started=ticks;}
            else if(p.played && ticks-p.started>5 && !mc.getSoundManager().isActive(p.sound))it.remove();
            else if(p.played && ticks-p.started>200){mc.getSoundManager().stop(p.sound);it.remove();}
        }
    }
}
