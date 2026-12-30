package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.testflight.craft.FlightEngineAudio;
import com.yourname.radaraddon.testflight.craft.PropellerEngine;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.yourname.radaraddon.testflight.craft.FlightEngineAudio.*;

/** Each ship owns at most one transition and one fixed-wing bed. Rotors already have spatial loops. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID, value=Dist.CLIENT)
public final class FlightEngineSounds {
    private static final Long2ObjectOpenHashMap<FlightEngineSounds> ACTIVE=new Long2ObjectOpenHashMap<>();
    private static final int LIMIT=64, TIMEOUT=24;
    private static ClientLevel level;
    private FlightEngineSound bed, change;
    FlightEngineAudio state;
    private int age, missing;
    private boolean finishing;
    float spin, power, gain;

    private FlightEngineSounds(FlightEngineAudio packet) {
        state=packet;
        power=packet.throttle();
    }

    public static void receive(FlightEngineAudio p) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || !mc.level.dimension().location().equals(p.dimension())
                || p.phase()<0 || p.phase()>PropellerEngine.DURATION || p.kind()>ROTOR) return;
        if (level!=mc.level) clear(mc.level);
        var source=ACTIVE.get(p.ship());
        if (p.edge()==RELEASE) {
            if (source!=null) {
                // Do not cut the shutdown tail off when the pilot immediately dismounts.
                if (!source.state.on()) source.finishing=true;
                else source.retire();
            }
            return;
        }
        if (source!=null && (source.state.kind()!=p.kind() || source.finishing && p.on())) {
            source.retire();
            source=null;
        }
        if (source==null) {
            if (ACTIVE.size()>=LIMIT || (!p.on() && p.edge()!=STOP)) return;
            source=new FlightEngineSounds(p);
            ACTIVE.put(p.ship(),source);
        }
        source.state=p;
        source.age=0;
        source.finishing=!p.on() && p.phase()==0;
        if (p.edge()==START || p.edge()==STOP) {
            if (source.change!=null) source.change.retire();
            source.change=new FlightEngineSound(source,transition(p.kind(),p.edge()==START),false);
        }
    }

    private static SoundEvent transition(int kind,boolean starting) {
        return switch(kind) {
            case ROTOR -> (starting ? ModSounds.FLIGHT_ROTOR_START : ModSounds.FLIGHT_ROTOR_STOP).get();
            case PROP -> (starting ? ModSounds.FLIGHT_PROP_START : ModSounds.FLIGHT_PROP_STOP).get();
            default -> (starting ? ModSounds.FLIGHT_JET_START : ModSounds.FLIGHT_JET_STOP).get();
        };
    }

    private void retire() { ACTIVE.remove(state.ship()); stop(); }
    private void stop() {
        if (bed!=null) bed.retire();
        if (change!=null) change.retire();
    }
    private static void clear(ClientLevel next) {
        for (var source:ACTIVE.values()) source.stop();
        ACTIVE.clear();
        level=next;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(null); }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var mc=Minecraft.getInstance();
        if (level!=mc.level) { clear(mc.level); return; }
        if (mc.isPaused()) return;
        var carrier=VsPhysics.clientCarrier(mc.player);
        long passenger=carrier==null ? 0 : carrier.getId();
        float multiplier=HitSfxClientConfig.rotorVolume();
        for (var it=ACTIVE.values().iterator();it.hasNext();) {
            var s=it.next();
            if (!s.update(passenger,multiplier)) { s.stop(); it.remove(); }
        }
    }

    private boolean update(long passenger,float multiplier) {
        if (age>(finishing ? PropellerEngine.DURATION+160 : TIMEOUT)) return false;
        int phase=state.phase()+(state.on() ? age : -age);
        spin=(float)PropellerEngine.speed(phase);
        power+=.22f*(state.throttle()-power);
        gain=multiplier*(state.ship()==passenger ? .65f : 1f);
        age++;
        // A mount packet can precede its ship. Hold the transition briefly instead of losing it
        // and constructing a new loop every tick while the render transform is unavailable.
        if (VsPhysics.clientShip(level,state.ship())==null) return ++missing<=8;
        missing=0;
        if (change!=null && change.isStopped()) change=null;
        if (change!=null && !change.started) change.begin();
        if (phase<=0 && !state.on()) {
            if (bed!=null) { bed.retire(); bed=null; }
            return change!=null;
        }
        if (state.kind()!=ROTOR && (bed==null || bed.isStopped())) {
            var event=state.kind()==PROP ? ModSounds.FLIGHT_PROP_LOOP : ModSounds.FLIGHT_JET_LOOP;
            bed=new FlightEngineSound(this,event.get(),true);
            bed.begin();
        }
        return true;
    }
}
