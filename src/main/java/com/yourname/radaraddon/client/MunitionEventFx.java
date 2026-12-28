package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.runtime.MunitionPresentationPolicy;
import com.yourname.radaraddon.munition.runtime.net.MunitionEventPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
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
    public static boolean coversBlast(ClientLevel level,double x,double y,double z) {
        return world==level && MissileBlast.covers(level.getGameTime(),x,y,z);
    }
    public static void accept(MunitionEventPacket p) {
        Minecraft mc=Minecraft.getInstance();
        if(!ensureWorld(mc)||!p.valid()||!world.dimension().location().equals(p.dimension()))return;
        var stamp=new MunitionFxStamp(p.id(),p.tick(),p.eventType(),p.x(),p.y(),p.z());
        if(SEEN.containsKey(stamp))return;
        while(SEEN.size()>=MAX_SEEN)SEEN.remove(SEEN.keySet().iterator().next());
        SEEN.put(stamp,ticks);
        if(p.eventType()!=1)return;
        MissileFarTrail.impact(p);
        if(p.kind()>=0) {
            MunitionDisplay.detonated(p.id());
            com.yourname.radaraddon.client.director.DirectorRecorder.impact(world, p.id(), p.x(), p.y(), p.z());
        }
        if(p.kind()<0)JdamFallLoopSound.terminalIfBound(p.id());
        Vec3 cam=mc.gameRenderer.getMainCamera().getPosition();
        double dist=cam.distanceToSqr(p.x(),p.y(),p.z());
        BlockPos pos=BlockPos.containing(p.x(),p.y(),p.z());
        boolean loaded=world.hasChunkAt(pos);
        if(!MunitionPresentationPolicy.detachedFx(dist,loaded))return;
        MissileBlast.add(world,p,pos,loaded);
        double distance = Math.sqrt(dist);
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
