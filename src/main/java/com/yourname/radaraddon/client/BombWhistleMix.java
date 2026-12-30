package com.yourname.radaraddon.client;

import com.yourname.radaraddon.bread.BombWhistleTier;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** One acoustic state per bomb across native, virtual and distant poses. */
final class BombWhistleMix {
    final BombWhistleTier tier;
    private final double tuning;
    Entity source;
    boolean logical;
    final UUID key;
    Vec3 echoPosition, echoVelocity;
    long echoTick;
    BombWhistleRelease release;
    private JdamFallLoopSound carrier, incoming;
    private long lastSample=Long.MIN_VALUE, missingSince=Long.MIN_VALUE;
    private float groundVolume, releaseCrossfade;
    BombWhistleMix(UUID key, BombWhistleTier tier) {
        this.key=key;
        this.tier=tier;
        tuning=BombWhistlePcmMixer.detune(key);
    }

    private static double ramp(double fraction) {
        double t=Math.max(0,Math.min(1,fraction));
        return t*t*(3-2*t);
    }

    boolean update(Minecraft mc, Vec3 listener, Vec3 listenerVelocity, long now) {
        ClientLevel level=mc.level;
        if (level==null || MunitionDisplay.finished(key)) return false;
        if (source!=null) {
            if (level!=source.level()) return false;
            if (logical) {
                if (!source.isAlive() || !MunitionDisplay.effectActive(source)) return false;
            } else if (source.isInWater() || source.isUnderWater()) {
                JdamFallLoopSound.rememberTerminal(key);
                return false;
            } else if (!source.isAlive() || level.getEntity(source.getId())!=source) {
                if (missingSince==Long.MIN_VALUE) missingSince=now;
                if (!freshEcho(now) && MunitionDisplay.tracked(key) && now-missingSince<2) return true;
                if (!source.isAlive() && !freshEcho(now) && !MunitionDisplay.tracked(key)) return false;
                detach(now);
            }
        }
        float partial=mc.getFrameTime();
        Vec3 at,motion;
        if (source!=null) {
            missingSince=Long.MIN_VALUE;
            at=logical?MunitionDisplay.soundPosition(key,partial):MunitionSmoothing.drawPosition(source,partial);
            motion=logical?MunitionDisplay.soundVelocity(key):source.getDeltaMovement();
        } else if (freshEcho(now)) {
            at=echoPosition;
            motion=echoVelocity;
            BlockPos cell=BlockPos.containing(at.x,at.y,at.z);
            if (level.hasChunkAt(cell) && level.getFluidState(cell).is(FluidTags.WATER)) {
                // A projected point may enter water before the next authoritative update.
                return false;
            }
        } else {
            endGround();
            updateCarrier(mc,listener,now);
            return releasing(now);
        }
        if (at==null || now==lastSample) return true;
        lastSample=now;
        double distance=at.distanceTo(listener);
        double speed=motion.length()*20;
        if (speed<.3 || distance>=tier.range || !Double.isFinite(distance+speed)) {
            endGround();
        } else {
            // All three sources report blocks per tick. Listener velocity is already in blocks per second.
            double closing=motion.scale(20).subtract(listenerVelocity).dot(listener.subtract(at))/Math.max(1,distance);
            double pitch=BombWhistlePcmMixer.incomingPitch(tuning,speed,closing);
            double falloff=ramp((tier.range-distance)/(.90*tier.range));
            // A listener beside the rack hears the release before the departing whistle.
            double arrival=releasing(now) ? ramp((now-release.tick()+1)/12.) : 1;
            groundVolume=(float)(tier.gain*falloff*arrival);
            incoming=voice(incoming,true,at,groundVolume,pitch);
        }
        updateCarrier(mc,listener,now);
        return true;
    }

    private boolean releasing(long now) {
        return release!=null && now>=release.tick() && now-release.tick()<JdamFallLoopSound.RELEASE_TICKS;
    }

    private boolean freshEcho(long now) { return echoPosition!=null && now-echoTick<=2; }

    boolean detach(long now) {
        source=null;
        if (freshEcho(now)) return true;
        endGround();
        return releasing(now);
    }

    private void endGround() {
        groundVolume=0;
        if (incoming!=null) { incoming.end(); incoming=null; }
    }

    private void updateCarrier(Minecraft mc,Vec3 listener,long now) {
        if (release==null) return;
        long age=now-release.tick();
        if (age<0 || age>=JdamFallLoopSound.RELEASE_TICKS) {
            if (carrier!=null) { carrier.end(); carrier=null; }
            return;
        }
        Vec3 rail=VsPhysics.pointToWorld(VsPhysics.loadedShipById(mc.level,release.ship()),release.mount(),true);
        if (rail==null) {
            if (carrier!=null) carrier.fadeUnavailable();
            return;
        }
        double elapsed=age/(double)JdamFallLoopSound.RELEASE_TICKS;
        double fade=1-ramp(elapsed);
        releaseCrossfade=Math.max(releaseCrossfade,groundVolume);
        float gain=(float)(fade*(1-releaseCrossfade)*ramp((400-listener.distanceTo(rail))/340));
        if (carrier!=null || gain>.012f)
            carrier=voice(carrier,false,rail,gain,BombWhistlePcmMixer.carrierPitch(tuning,elapsed));
    }

    private JdamFallLoopSound voice(JdamFallLoopSound existing,boolean isIncoming,Vec3 position,float gain,double pitch) {
        if (existing==null) existing=new JdamFallLoopSound(key,isIncoming,tier);
        existing.move(position,gain,pitch);
        return existing;
    }

    void end() {
        if (carrier!=null) carrier.end();
        if (incoming!=null) incoming.end();
    }
}
