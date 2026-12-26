package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.EoOptics;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.eo.OpticalTargetRef;
import com.yourname.radaraddon.eo.net.EoPosePacket;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Local operator only. A rack can command a real illuminator, but can never be the beam origin. */
public record FlightPhotoBeam(Vec3 tip, Vec3 aim) {
    private static EoPosePacket pose;
    private static UUID identity;
    private static BlockPos emitter;
    private static long owner;
    private static int retry;

    static void clear() {
        identity = null;
        emitter = null;
        pose = null;
        owner = 0;
        retry = 0;
    }

    private static LaserTargetingPodBlockEntity loaded(Minecraft mc, BlockPos pos) {
        if (pos == null || mc.level == null) return null;
        var chunk = mc.level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null || !(chunk.getBlockEntities().get(pos) instanceof LaserTargetingPodBlockEntity pod)
                || pod.isRemoved() || !(pod.getBlockState().getBlock() instanceof LaserTargetingPodBlock)) return null;
        return pod;
    }

    // Source UUID already arrives in the EO snapshot and the pod's update tag. Do not guess by proximity.
    private static BlockPos resolve(Minecraft mc, Object ship) {
        var bounds = VsPhysics.localBounds(ship);
        if (bounds == null) return null;
        int x = (int)Math.floor(bounds.getCenter().x) >> 4, z = (int)Math.floor(bounds.getCenter().z) >> 4;
        int budget = 512;
        for (int r = 0; r <= 2; r++) for (int i = -r; i <= r; i++) for (int j = -r; j <= r; j++) {
            if (Math.max(Math.abs(i), Math.abs(j)) != r) continue;
            var chunk = mc.level.getChunkSource().getChunkNow(x + i, z + j);
            if (chunk == null) continue;
            for (var be : chunk.getBlockEntities().values()) {
                if (--budget < 0) return null;
                if (be instanceof LaserTargetingPodBlockEntity pod && !pod.isRemoved()
                        && identity.equals(pod.eo().sourceId())
                        && owner == VsPhysics.shipId(VsPhysics.shipAt(mc.level, pod.getBlockPos())))
                    return pod.getBlockPos().immutable();
            }
        }
        return null;
    }

    static void tick(Minecraft mc, EoStatePacket s, long ship, boolean delegated) {
        var rack = FlightPhotoWeapons.selected();
        if (rack == null || !FlightPhotoWeapons.laserKind(rack.kind()) || ship == 0
                || delegated && (s.selectedSource == null || !rack.rackPos().equals(s.pos))) {
            clear();
            return;
        }
        UUID id = delegated ? s.selectedSource : s.session;
        if (ship != owner || !id.equals(identity)) {
            clear();
            owner = ship;
            identity = id;
        }
        if (!delegated) { emitter = s.pos; return; }
        var known = loaded(mc, emitter);
        if (known != null && identity.equals(known.eo().sourceId())) return;
        emitter = null;
        pose = null;
        if (retry > 0) { retry--; return; }
        emitter = resolve(mc, VsPhysics.seatedShip(mc.player));
        retry = emitter == null ? 9 : 0;
    }

    // The operator packet carries the rack sight. The existing observer pose carries the
    // physical illuminator return, which can differ at short range or behind an obstacle.
    static void observe(EoPosePacket p, LaserTargetingPodBlockEntity pod) {
        if (identity == null || !identity.equals(pod.eo().sourceId()) || pod.isRemoved()
                || !p.pos().equals(pod.getBlockPos()) || !OpticalTargetRef.finite(p.aim())
                || !Double.isFinite(p.range()) || pose != null && p.tick() < pose.tick()) return;
        // The emitter can be outside the bounded lookup on a large craft. Its own update identifies it.
        if (emitter == null) {
            var level = Minecraft.getInstance().level;
            if (level == null || owner != VsPhysics.shipId(VsPhysics.shipAt(level, p.pos()))) return;
            emitter = p.pos().immutable();
        }
        if (emitter.equals(p.pos())) pose = p;
    }

    static Vec3 endpoint(EoStatePacket s) {
        if (s.laserHold != null) return s.laserHold;
        if (pose != null && pose.tick() >= s.tick - 4 && pose.tick() <= s.tick + 4
                && identity.equals(s.selectedSource) && pose.laser() && pose.range() > 0) return pose.aim();
        return s.aim;
    }

    /** No world search from rendering. Re-evaluate only the cached emitter in the interpolated craft frame. */
    public static FlightPhotoBeam current(Minecraft mc) {
        if (emitter == null || mc.player == null || !FlightPhotoOptics.illuminating()) return null;
        var s = EoClientSession.state();
        var pod = loaded(mc, emitter);
        if (pod == null || s == null || !mc.player.isAlive()) return null;
        boolean delegated = !emitter.equals(s.pos);
        if (delegated ? !identity.equals(s.selectedSource) || !identity.equals(pod.eo().sourceId())
                : !identity.equals(s.session)) return null;
        Object ship = VsPhysics.seatedShip(mc.player);
        if (owner != VsPhysics.shipId(ship) || owner != VsPhysics.shipId(VsPhysics.shipAt(mc.level, emitter))) return null;
        Vec3 aim = endpoint(s);
        if (!OpticalTargetRef.finite(aim)) return null;
        Vec3 shifted = Vec3.atCenterOf(emitter).add(pod.getShiftX() / 16., pod.getShiftY() / 16., pod.getShiftZ() / 16.);
        Vec3 mount = VsPhysics.pointToWorld(ship, shifted, true);
        if (!OpticalTargetRef.finite(mount)) return null;
        Vec3 tip = EoOptics.opticalTip(pod.getBlockState(), mount, aim.subtract(mount), ship);
        if (!OpticalTargetRef.finite(tip)) return null;
        double length = tip.distanceTo(aim);
        return length >= .5 && length <= LaserTargetingPodBlockEntity.MAX_LASE_RANGE + 1 ? new FlightPhotoBeam(tip, aim) : null;
    }
}
