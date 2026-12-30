package com.yourname.radaraddon.client;

import com.yourname.radaraddon.bread.BombWhistleTier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** One moving source per bomb, with one clock across native, logical and echo handoffs. */
final class BombWhistleMix {
    private static final int WAIT_FOR_POSE = 40;
    final BombWhistleTier tier;
    private final double tuning;
    private final long firstSeen;
    private final UUID key;
    Entity source;
    boolean logical;
    Vec3 echoPosition, echoVelocity;
    long echoTick, releaseShip;
    private boolean playing, receivedPose;
    private long lastSample=Long.MIN_VALUE, missingSince=Long.MIN_VALUE;

    BombWhistleMix(UUID key, BombWhistleTier tier, boolean overlap, long firstSeen) {
        this.key=key;
        this.tier=tier;
        this.firstSeen=firstSeen;
        tuning=overlap ? BombWhistlePcmMixer.detune(key) : 1;
    }

    private static double ramp(double fraction) {
        double t=Math.max(0,Math.min(1,fraction));
        return t*t*(3-2*t);
    }

    static double sampleApproach(long age, double downward) {
        if (age<=14 || downward<=.75 || !Double.isFinite(downward)) return 0;
        return ramp((age-14)/6.) * ramp((downward-.75)/1.45);
    }

    static double volume(BombWhistleTier tier, long age, double descent, double distance, boolean sameShip) {
        if (!Double.isFinite(distance) || distance>=tier.range) return 0;
        double gain=tier.gain*sampleApproach(age,descent)*ramp((tier.range-distance)/(.90*tier.range));
        return sameShip ? gain*.30*(1-ramp(distance/240)) : gain;
    }

    boolean update(Minecraft mc, Vec3 listener, long listenerShip, long now) {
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
                if (!detach(now)) return false;
            }
        }
        Vec3 at,motion;
        if (source!=null) {
            missingSince=Long.MIN_VALUE;
            float partial=mc.getFrameTime();
            at=logical?MunitionDisplay.soundPosition(key,partial):MunitionSmoothing.drawPosition(source,partial);
            motion=logical?MunitionDisplay.soundVelocity(key):source.getDeltaMovement();
        } else if (freshEcho(now)) {
            at=echoPosition;
            motion=echoVelocity;
            BlockPos cell=BlockPos.containing(at.x,at.y,at.z);
            if (level.hasChunkAt(cell) && level.getFluidState(cell).is(FluidTags.WATER)) {
                JdamFallLoopSound.rememberTerminal(key);
                return false;
            }
        } else {
            // A release can arrive before the projectile. Never substitute the mount for its position.
            return !receivedPose && releaseShip!=0 && now-firstSeen<WAIT_FOR_POSE;
        }
        receivedPose=true;
        if (at==null || motion==null) { end(); return true; }
        if (now==lastSample) return true;
        lastSample=now;
        double descent=-motion.y;
        double distance=at.distanceTo(listener);
        double gain=volume(tier,now-firstSeen,descent,distance,releaseShip!=0 && releaseShip==listenerShip);
        if (gain<=0) { end(); return true; }
        double pitch=BombWhistlePcmMixer.incomingPitch(tuning,descent*20,distance);
        FlightSoundPlayback.whistle(key,true,at,(float)gain,!playing,pitch,tier);
        playing=true;
        return true;
    }

    private boolean freshEcho(long now) { return echoPosition!=null && now-echoTick<=2; }

    boolean detach(long now) {
        source=null;
        return freshEcho(now);
    }

    void end() {
        if (playing) BombWhistleOutput.stop(key,true);
        playing=false;
    }
}
