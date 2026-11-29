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
    private static final int APPROACH_GRACE_TICKS = 3;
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
    private long lastApproach=Long.MIN_VALUE;
    private double approachPeak;
    private float groundVolume;
    private float releaseCrossfade;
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
        Vec3 oldGround=ground;
        double approach=sampleApproach(level,at,motion,listener,parked);
        if (ground!=oldGround && (oldGround==null || ground.distanceTo(oldGround)>FOOTPRINT_RADIUS)) {
            // A new, distant footprint cannot inherit loudness from the previous surface.
            approachPeak=0;
            groundVolume=0;
        }
        if (approachPeak>0 && now-lastApproach>APPROACH_GRACE_TICKS) approachPeak=0;
        if (approach>0) {
            approachPeak=Math.max(approachPeak,approach);
            lastApproach=now;
        } else if (approachPeak>0 && Math.hypot(at.x-ground.x,at.z-ground.z)>FOOTPRINT_RADIUS) {
            approachPeak=0;
        }
        // Preserve descent progress across short display/terrain gaps while the listener can move independently.
        double target=ground==null?0:approachPeak*ramp((GROUND_RANGE-listener.distanceTo(ground))/560);
        groundVolume += (target-groundVolume)*.35f;
        if (ground!=null && (incoming!=null || groundVolume>.012f))
            incoming=voice(incoming,true,ground,groundVolume);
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
        approachPeak=0;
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
        // Once the release yields to the approach, losing the ground anchor must not swell its tail.
        releaseCrossfade=Math.max(releaseCrossfade,groundVolume);
        float gain=(float)(fade*(1-releaseCrossfade)*ramp((400-listener.distanceTo(rail))/340));
        if (carrier!=null || gain>.012f) carrier=voice(carrier,false,rail,gain);
    }

    private JdamFallLoopSound voice(JdamFallLoopSound existing,boolean isIncoming,Vec3 position,float gain) {
        if (existing!=null) { existing.move(position,gain); return existing; }
        var sound=new JdamFallLoopSound(key,isIncoming);
        sound.move(position,gain);
        return sound;
    }

    private double sampleApproach(ClientLevel level,Vec3 at,Vec3 motion,Vec3 listener,boolean parked) {
        if (parked) {
            // Tracking can start after contact. A stopped game entity can still report its old horizontal velocity.
            if (ground == null || Math.abs(at.y-ground.y)>4 ||
                    Math.hypot(ground.x-at.x,ground.z-at.z)>FOOTPRINT_RADIUS) {
                Vec3 surface=surface(level,at.x,at.z,at.y,4,4);
                if (surface!=null) ground=surface;
            }
            if (ground!=null && Math.abs(at.y-ground.y)<=4 &&
                    Math.hypot(ground.x-at.x,ground.z-at.z)<=FOOTPRINT_RADIUS &&
                    level.hasChunkAt(BlockPos.containing(ground.x,ground.y,ground.z)))
                return 1;
        }
        if (motion.y>=-.015) return 0;
        double extent=Math.min(220,Math.max(96,-motion.y*12));
        if (ground==null || Math.hypot(ground.x-at.x,ground.z-at.z)>FOOTPRINT_RADIUS) {
            // Limit the acoustic footprint to nearby, already-loaded terrain in the observed direction of motion.
            double lead=Math.min(6,48/Math.max(1,Math.hypot(motion.x,motion.z)));
            Vec3 next=surface(level,at.x+motion.x*lead,at.z+motion.z*lead,at.y,extent,8);
            // A high ridge ahead can already be above the bomb. Also check its present column.
            if (next==null) next=surface(level,at.x,at.z,at.y,extent,8);
            if (next==null) return 0;
            ground=next;
        } else if (!level.hasChunkAt(BlockPos.containing(ground.x,ground.y,ground.z))) return 0;
        double height=at.y-ground.y;
        if (height < -8) return 0;
        if (incoming==null && height>12) {
            // The unmodified recording lasts 2.908 seconds. Reserve it for the listener's close approach.
            double ticks=2.5*20*MunitionFrameClock.rate();
            if (height > -motion.y*ticks &&
                    !passesListener(at,motion,listener,ticks)) return 0;
        }
        return ramp((extent-height)/Math.max(1,extent-12));
    }

    private static boolean passesListener(Vec3 at,Vec3 motion,Vec3 listener,double ticks) {
        double speedSq=motion.x*motion.x+motion.z*motion.z;
        if (speedSq<1) return false;
        double x=listener.x-at.x,z=listener.z-at.z;
        double ahead=(x*motion.x+z*motion.z)/speedSq;
        return ahead>=0 && ahead<=ticks && Math.hypot(x-motion.x*ahead,z-motion.z*ahead)<=FOOTPRINT_RADIUS;
    }

    private static Vec3 surface(ClientLevel level,double x,double z,double y,double above,double below) {
        BlockPos cell=BlockPos.containing(x,y,z);
        if (!level.hasChunkAt(cell)) return null;
        int top=level.getHeight(Heightmap.Types.MOTION_BLOCKING,cell.getX(),cell.getZ());
        if (top<=level.getMinBuildHeight() || y-top>above || top-y>below) return null;
        return new Vec3(x,top,z);
    }

    void end() {
        if (carrier!=null) carrier.end();
        if (incoming!=null) incoming.end();
    }
}
