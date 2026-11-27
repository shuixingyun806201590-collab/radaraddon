package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.MissileSmokeBudget;
import com.yourname.radaraddon.munition.runtime.MunitionPresentationPolicy;
import com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.client.particle.HitGlowParticle;
import com.yourname.radaraddon.init.ModParticles;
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
        double distance = Math.sqrt(dist);
        // FarParticleCull draws beyond the camera far plane by pulling along the view ray.
        // Scale at the displayed depth: a small far flash still subtends ~2 degrees.
        double drawDepth = Math.min(distance, mc.gameRenderer.getDepthFar() * .62);
        float halfSize = (float)Math.max(drawDepth * .018,
                Math.min(48, Math.max(1.5, p.radius() * .55)) * drawDepth / Math.max(1, distance));
        int count = p.radius() < 8 ? 6 : p.radius() < 32 ? 12 : 24;
        int lifetime = 24 + Math.min(56, (int)p.radius());
        if (MissileSmokeBudget.reserveBurst(world, world.getGameTime(), 1, 4)) {
            burst(mc, p.x(), p.y(), p.z(), 0, 4, halfSize, halfSize * .65f, true);
        }
        if (MissileSmokeBudget.reserveBurst(world, world.getGameTime(), count, lifetime)) {
            double spread = Math.max(p.radius() * .3, distance * .005);
            for (int i = 0; i < count; i++) {
                double angle = i * Math.PI * 2 / count;
                burst(mc, p.x() + Math.cos(angle) * spread, p.y() + (i % 3) * spread * .3,
                        p.z() + Math.sin(angle) * spread, .08 + .04 * (i % 3), lifetime,
                        halfSize * .38f, halfSize * .9f, false);
            }
        }
        if(SOUNDS.size()<MAX_SOUNDS) {
            float volume=(float)Math.max(.05,Math.min(1.0,1.0/(1+distance/128)));
            // Non-positionally attenuated audio would be louder than nearby native sound; use the real source.
            // Move attenuation into the bounded volume curve for long-distance cosmetic playback.
            var sound=new SimpleSoundInstance(SoundEvents.GENERIC_EXPLODE.getLocation(),SoundSource.BLOCKS,volume,
                    p.radius()<8?1.2f:p.radius()<32?1f:.8f,RandomSource.create(),false,0,
                    net.minecraft.client.resources.sounds.SoundInstance.Attenuation.NONE,p.x(),p.y(),p.z(),false);
            SOUNDS.add(new MunitionPendingSound(sound,ticks+(long)Math.ceil(distance/343*20)));
        }
    }
    private static void burst(Minecraft mc, double x, double y, double z, double rise,
                              int life, float start, float end, boolean flash) {
        var particle = mc.particleEngine.createParticle(ModParticles.HIT_GLOW.get(), x, y, z, 0, rise, 0);
        if (particle instanceof HitGlowParticle glow) {
            glow.setup(life, start, end, flash ? 0xffdd98 : 0x726b65, flash ? 1f : .68f,
                    flash, true, flash ? HitGlowParticle.SPRITE_GLOW : HitGlowParticle.SPRITE_DUST, false);
            FarParticleCull.mark(glow, x, y, z);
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
