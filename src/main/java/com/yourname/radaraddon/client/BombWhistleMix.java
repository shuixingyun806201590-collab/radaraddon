package com.yourname.radaraddon.client;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Per-listener acoustic state. The ground footprint is used only for sound positioning. */
final class BombWhistleMix {
    private static final double GROUND_RANGE = 640, FOOTPRINT_RADIUS = 72;
    static final double MAX_HORIZONTAL_RANGE_SQR = (GROUND_RANGE + FOOTPRINT_RADIUS) * (GROUND_RANGE + FOOTPRINT_RADIUS);
    Entity source;
    boolean logical;
    final UUID key;
    Vec3 echoPosition, echoVelocity;
    long echoTick;
    BombWhistleRelease release;
    private JdamFallLoopSound carrier, incoming;
    private Vec3 previous, ground;
    private long lastSample=Long.MIN_VALUE, missingSince=Long.MIN_VALUE;
    private float groundVolume;
    BombWhistleMix(UUID key) { this.key=key; }

    private static double ramp(double fraction) {
        double t=Math.max(0,Math.min(1,fraction));
        return t*t*(3-2*t);
    }

    boolean update(Minecraft mc, Vec3 listener, long now) {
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
                // An extrapolated echo may cross the waterline before the server. Its carrier tail is independent.
                endGround();
                updateCarrier(mc,listener,now);
                return true;
            }
        } else {
            endGround();
            updateCarrier(mc,listener,now);
            return carrier!=null;
        }
        if (at==null || now==lastSample) return true;
        if (source!=null && previous!=null && now>lastSample && now-lastSample<=4 && at.distanceTo(previous)>.015)
            motion=new Vec3((at.x-previous.x)/(now-lastSample),(at.y-previous.y)/(now-lastSample),(at.z-previous.z)/(now-lastSample));
        boolean parked=motion.lengthSqr()<.02 || (previous!=null && at.distanceTo(previous)<1);
        previous=at;
        lastSample=now;
        double target=approach(level,at,motion,listener,parked);
        groundVolume += (target-groundVolume)*.35f;
        if (ground!=null && (incoming!=null || groundVolume>.012f))
            incoming=voice(mc,incoming,true,ground,groundVolume);
        updateCarrier(mc,listener,now);
        return true;
    }

    private boolean freshEcho(long now) { return echoPosition!=null && now-echoTick<=2; }

    boolean detach(long now) {
        source=null;
        previous=null;
        if (freshEcho(now)) return true;
        endGround();
        return carrier!=null;
    }

    private void endGround() {
        ground=null;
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
        // The recorded wave itself swells in its opening half-second.
        double fade=(1-ramp(age/(double)JdamFallLoopSound.RELEASE_TICKS))*Math.exp(-.1*Math.min(age,10));
        float gain=(float)(fade*ramp((400-listener.distanceTo(rail))/340)*(1-groundVolume));
        if (carrier!=null || gain>.012f) carrier=voice(mc,carrier,false,rail,gain);
    }

    private JdamFallLoopSound voice(Minecraft mc,JdamFallLoopSound existing,boolean isIncoming,Vec3 position,float gain) {
        if (existing!=null) { existing.move(position,gain); return existing; }
        var sound=new JdamFallLoopSound(key,isIncoming);
        sound.move(position,gain);
        mc.getSoundManager().play(sound);
        return sound;
    }

    private double approach(ClientLevel level,Vec3 at,Vec3 motion,Vec3 listener,boolean parked) {
        if (parked && ground!=null && incoming!=null && Math.abs(at.y-ground.y)<=4
                && Math.hypot(ground.x-at.x,ground.z-at.z)<=FOOTPRINT_RADIUS
                && level.hasChunkAt(BlockPos.containing(ground.x,ground.y,ground.z))) {
            // A grounded bomb may remain present throughout its fuse delay.
            return ramp((GROUND_RANGE-listener.distanceTo(ground))/560);
        }
        if (motion.y>=-.015) return 0;
        double extent=Math.min(220,Math.max(96,-motion.y*12));
        if (ground==null || Math.hypot(ground.x-at.x,ground.z-at.z)>FOOTPRINT_RADIUS) {
            // Limit the acoustic footprint to nearby, already-loaded terrain in the observed direction of motion.
            double lead=Math.min(6,48/Math.max(1,Math.hypot(motion.x,motion.z)));
            double x=at.x+motion.x*lead, z=at.z+motion.z*lead;
            BlockPos column=BlockPos.containing(x,at.y,z);
            if (!level.hasChunkAt(column)) return 0;
            int y=level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,column.getX(),column.getZ());
            double height=at.y-y;
            if (y<=level.getMinBuildHeight() || height>extent || height < -8) return 0;
            ground=new Vec3(x,y,z);
        } else if (!level.hasChunkAt(BlockPos.containing(ground.x,ground.y,ground.z))) return 0;
        double height=at.y-ground.y;
        if (height < -8) return 0;
        return ramp((extent-height)/Math.max(1,extent-12))*ramp((GROUND_RANGE-listener.distanceTo(ground))/560);
    }

    void end() {
        if (carrier!=null) carrier.end();
        if (incoming!=null) incoming.end();
    }
}
