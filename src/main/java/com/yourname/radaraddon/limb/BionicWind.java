package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** A four-tick heartbeat keeps the loop alive even outside VS tracking distance. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class BionicWind extends AbstractTickableSoundInstance implements com.yourname.radaraddon.audio.FrameSound {
    private static final Map<Long,BionicWind> ACTIVE=new HashMap<>();
    private final ClientLevel level;
    private final long id;
    private Vec3 point;
    private int ttl=12;

    private BionicWind(ClientLevel level,BionicGlide start) {
        super(BionicSounds.wind(),SoundSource.HOSTILE,RandomSource.create());
        this.level=level;
        this.id=start.id();
        looping=true;
        volume=BionicSounds.gain();
        move(point=start.point());
    }

    private void move(Vec3 p) { x=p.x; y=p.y; z=p.z; }

    static void update(BionicGlide pulse) {
        Minecraft mc=Minecraft.getInstance();
        BionicWind old=ACTIVE.get(pulse.id());
        if (old!=null && (old.level!=mc.level || !pulse.active() || old.isStopped()
                || !mc.getSoundManager().isActive(old))) {
            old.stop();
            ACTIVE.remove(pulse.id());
            old=null;
        }
        if (mc.level==null || !pulse.active()) return;
        if (old!=null) {
            old.point=pulse.point();
            old.ttl=12;
        } else if (ACTIVE.size()<64) {
            BionicWind sound=new BionicWind(mc.level,pulse);
            ACTIVE.put(pulse.id(),sound);
            mc.getSoundManager().play(sound);
        }
    }

    @Override public void sampleFrame(float partial) {
        var ship = VsPhysics.clientShip(level, id);
        if (ship == null) return;
        var pos = ship.getRenderTransform().getPositionInWorld();
        if (point.distanceToSqr(pos.x(), pos.y(), pos.z()) < 256) {
            x = pos.x(); y = pos.y(); z = pos.z();
        }
    }

    @Override public void tick() {
        Object hull=VsPhysics.shipById(level,id);
        Vec3 p=hull==null ? null : VsPhysics.worldPos(hull);
        if (p!=null && p.distanceToSqr(point)<256) move(p);
        else move(new Vec3(x,y,z).lerp(point,.5));
        if (ttl<5) volume=BionicSounds.gain()*Math.max(0,ttl)/5f;
        else volume=BionicSounds.gain();
    }

    @SubscribeEvent public static void expire(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        Minecraft mc=Minecraft.getInstance();
        ACTIVE.values().removeIf(w->{
            if (mc.level==w.level && !w.isStopped() && (mc.isPaused() || --w.ttl>0)) return false;
            w.stop();
            return true;
        });
    }
}
