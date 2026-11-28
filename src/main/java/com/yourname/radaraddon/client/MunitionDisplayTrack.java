package com.yourname.radaraddon.client;

import com.yourname.radaraddon.munition.runtime.net.MunitionSnapshot;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;

/** Client presentation history; never runs guidance, collision or damage. */
final class MunitionDisplayTrack {
    private final FlightSnapshotHistory<MunitionSnapshot> history = new FlightSnapshotHistory<>();
    private final FlightPlayout playout = new FlightPlayout(2, 12);
    MunitionSnapshot previous, current;
    long previousTick, currentTick, receivedTick;
    long lastFxTick = Long.MIN_VALUE;
    Entity actual, proxy;
    double x, y, z;
    double shownX, shownY, shownZ;
    long poseFrame = Long.MIN_VALUE;
    float shownYaw, shownPitch;
    final Quaternionf shownRotation = new Quaternionf();
    private double shownAt=Double.NaN;
    private double lastReceiptTime;
    final Quaternionf rotation = new Quaternionf();
    final Quaternionf nextRotation = new Quaternionf();

    void update(MunitionSnapshot state, long serverTick, long clientTick, double clock, long receiptNanos, double rate) {
        playout.observe(serverTick, receiptNanos, rate);
        history.add(serverTick, state);
        lastReceiptTime=clock;
        if (current == null) {
            previous = state;
            previousTick = serverTick;
        } else {
            previous = current;
            previousTick = currentTick;
        }
        current = state;
        currentTick = serverTick;
        receivedTick = clientTick;
    }

    double presentationTime(double clock) {
        return playout.sample(clock);
    }

    // Client tick updates compatibility fields; only a rendered frame can advance the presentation cursor.
    double tickTime(double clock) { return clock - playout.delay(); }

    /** All client representations of this UUID share one world-space origin for the frame. */
    void present(double clock, double targetX, double targetY, double targetZ, net.minecraft.world.phys.Vec3 handoff) {
        if (handoff!=null || !Double.isFinite(shownAt) || clock-shownAt>20) {
            shownX=handoff==null?targetX:handoff.x;
            shownY=handoff==null?targetY:handoff.y;
            shownZ=handoff==null?targetZ:handoff.z;
            shownAt=clock;
            return;
        }
        // A world-time correction may rebase the presentation clock between two visible frames.
        if (clock<shownAt) { shownAt=clock; return; }
        double dt=clock-shownAt;
        if (dt<=0) return;
        shownAt=clock;
        double vx=current.vx()/20, vy=current.vy()/20, vz=current.vz()/20;
        double speed=Math.sqrt(vx*vx+vy*vy+vz*vz);
        double horizon=Math.max(2,Math.min(12,currentTick-previousTick));
        boolean waiting=previousTick<currentTick && previous.x()==current.x()
                && previous.y()==current.y() && previous.z()==current.z();
        if ((waiting && speed>0.01) || clock-lastReceiptTime>2*horizon+1) {
            // During a short terrain or packet wait keep the last displayed position. Repeated
            // authoritative coordinates must not pull a just-released model back to the rack.
            return;
        }
        double dx=targetX-(shownX+vx*dt), dy=targetY-(shownY+vy*dt), dz=targetZ-(shownZ+vz*dt);
        double error=Math.sqrt(dx*dx+dy*dy+dz*dz);
        double blend=-Math.expm1(-dt/1.5);
        if (speed>0.01 && error>0.001) blend=Math.min(blend,.6*speed*dt/error);
        shownX+=vx*dt+dx*blend;
        shownY+=vy*dt+dy*blend;
        shownZ+=vz*dt+dz*blend;
    }

    void sample(double tick) {
        int left = history.floor(tick);
        int right = left == history.newest() ? left : history.next(left);
        MunitionSnapshot a = history.get(left), b = history.get(right);
        long from = history.tick(left), to = history.tick(right);
        if (tick <= to && to > from) {
            double alpha = Math.max(0, Math.min(1, (tick - from) / (to - from)));
            x = a.x() + (b.x() - a.x()) * alpha;
            y = a.y() + (b.y() - a.y()) * alpha;
            z = a.z() + (b.z() - a.z()) * alpha;
            rotation.set(a.qx(), a.qy(), a.qz(), a.qw()).normalize();
            nextRotation.set(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
            rotation.slerp(nextRotation, (float)alpha).normalize();
        } else {
            // Never fabricate prolonged flight after a dropped/late lifecycle update.
            double horizon = Math.max(2, Math.min(12, currentTick-previousTick));
            boolean stopped = previousTick < currentTick && previous.x()==current.x()
                    && previous.y()==current.y() && previous.z()==current.z();
            double seconds = stopped ? 0 : Math.max(0, Math.min(horizon, tick - currentTick)) / 20.0;
            x = b.x() + b.vx() * seconds;
            y = b.y() + b.vy() * seconds;
            z = b.z() + b.vz() * seconds;
            rotation.set(b.qx(), b.qy(), b.qz(), b.qw()).normalize();
        }
    }
}
