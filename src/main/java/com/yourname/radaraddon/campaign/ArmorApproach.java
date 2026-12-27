package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.GroundTacTest;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One transient movement owner per AI tank. No out-of-sight target queries or chunk requests. */
final class ArmorApproach {
    private long target, nextProbe, nextOrder;
    private boolean covered, holding;
    private Vec3 waypoint;
    private int failures;

    boolean engaged() { return target > 0; }
    Vec3 waypoint() { return waypoint; }
    boolean holding() { return holding; }
    double speed() { return covered ? 7 : 12; }

    private void clear() {
        target = nextProbe = nextOrder = 0;
        failures = 0;
        covered = holding = false;
        waypoint = null;
    }

    void cancel(long id) {
        if (engaged() && waypoint != null && GroundNavGoto.frontOrder(id)) GroundNavGoto.stop(id);
        clear();
    }

    // Fronts, summoned test tanks and automatic support use GroundNavGoto. A manually
    // assigned route, test driver or convoy always retains ownership of its own pilot.
    void update(ServerLevel level, long id, boolean replaceAutoRoute) {
        var pilot = GroundPilots.pilot(id);
        if (pilot == null || pilot.hasDebugOrder() || pilot.model() == GroundModel.TRUCK
                || GroundTacTest.owns(id) || CampaignGroundTanks.byShip(id) != null
                || (!replaceAutoRoute && GroundNavGoto.active(id) && !GroundNavGoto.frontOrder(id))) {
            cancel(id);
            return;
        }
        long opponent = GroundGuardCombat.approachTarget(level, id);
        long now = level.getGameTime();
        if (opponent <= 0 || opponent == id) {
            if (engaged()) {
                cancel(id);
                GroundPilots.post(id, GroundDriveIntent.STOP, now);
            }
            return;
        }
        if (!engaged() && replaceAutoRoute) GroundNavGoto.stop(id);
        if (waypoint != null && !GroundNavGoto.frontOrder(id)) {
            // A slot can disappear on unload or a world change.
            waypoint = null;
            nextOrder = 0;
        }
        boolean wasHolding = holding;
        boolean replan = plan(level, id, opponent, now, GroundNavGoto.needsRetry(id));
        if (holding) {
            if (GroundNavGoto.frontOrder(id)) GroundNavGoto.stop(id);
            if (!wasHolding) GroundPilots.reset(id);
            GroundPilots.post(id, GroundDriveIntent.STOP, now);
        } else if (replan) {
            VsPhysics.wakeById(id);
            if (!GroundNavGoto.approachFront(level, id, waypoint.x, waypoint.z, speed())) {
                waypoint = null;
                GroundPilots.post(id, GroundDriveIntent.STOP, now);
            }
        }
    }

    // Campaign platoons own a different navigator. They consume only the computed
    // waypoint and brake state and never allocate a competing GroundNavGoto slot.
    boolean plan(ServerLevel level, long id, long opponent, long now, boolean retry) {
        if (opponent <= 0 || opponent == id) {
            clear();
            return false;
        }
        if (opponent != target) {
            target = opponent;
            nextOrder = 0;
            failures = 0;
            holding = false;
        }
        Object own = VsPhysics.loadedShipById(level, id), enemy = VsPhysics.loadedShipById(level, opponent);
        Vec3 a = VsPhysics.worldPos(own), b = VsPhysics.worldPos(enemy);
        AABB self = VsPhysics.worldBounds(own), other = VsPhysics.worldBounds(enemy);
        if (!CampaignIntel.inWorld(a) || !CampaignIntel.inWorld(b) || self == null || other == null) return halt();
        double dx = b.x - a.x, dz = b.z - a.z, distance = Math.hypot(dx, dz);
        if (!(distance > .01)) return halt();
        dx /= distance;
        dz /= distance;
        if (now >= nextProbe) {
            boolean updated = cover(level, a, self);
            if (covered != updated) {
                covered = updated;
                waypoint = null;
                nextOrder = 0;
            }
            nextProbe = now + 12 + (id & 3);
        }
        double clearance = distance - extent(self, a, dx, dz) - extent(other, b, -dx, -dz);
        double available = clearance - ArmorSpacing.gap(covered);
        Vec3 v = VsPhysics.linearVelocity(own), w = VsPhysics.linearVelocity(enemy);
        double brake = ArmorSpacing.brake(v.x * dx + v.z * dz, -w.x * dx - w.z * dz,
                GroundPilots.modelOf(id).brakeDecel);
        if (!Double.isFinite(available + brake) || ArmorSpacing.hold(available, brake, holding)) return halt();
        holding = false;
        if (now < nextOrder) return false;
        nextOrder = now + 12;
        double step = ArmorSpacing.step(available);
        // Alternate a small lateral detour after a failed leg. Never advance the
        // longitudinal goal through the clearance boundary to get around cover.
        failures = retry ? failures % 4 + 1 : 0;
        double side = failures == 0 ? 0 : (failures % 2 == 1 ? 1 : -1) * ((failures + 1) / 2) * 5;
        Vec3 next = a.add(dx * step - dz * side, 0, dz * step + dx * side);
        if (!retry && waypoint != null) {
            if (waypoint.distanceToSqr(next) < 16) return false;
            double wx = waypoint.x - a.x, wz = waypoint.z - a.z;
            double forward = wx * dx + wz * dz;
            if (forward > 9 && forward <= available && Math.abs(wx * dz - wz * dx) < 6) return false;
        }
        waypoint = next;
        return true;
    }

    private boolean halt() {
        holding = true;
        waypoint = null;
        nextOrder = 0;
        return false;
    }

    private static double extent(AABB box, Vec3 origin, double dx, double dz) {
        return ArmorSpacing.extent(dx, dz, box.minX - origin.x, box.maxX - origin.x,
                box.minZ - origin.z, box.maxZ - origin.z);
    }

    private static boolean cover(ServerLevel level, Vec3 a, AABB hull) {
        int mask = 0;
        int y = (int)Math.floor(hull.minY) + 2;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; ++i) {
            double x = Math.cos(i * Math.PI / 4), z = Math.sin(i * Math.PI / 4);
            for (int r = 4; r <= 20; r += 2) {
                int px = (int)Math.floor(a.x + r * x), pz = (int)Math.floor(a.z + r * z);
                LevelChunk chunk = level.getChunkSource().getChunkNow(px >> 4, pz >> 4);
                if (chunk == null) break;
                if (wall(chunk, pos.set(px, y, pz)) && wall(chunk, pos.set(px, y + 1, pz))) {
                    mask |= 1 << i;
                    break;
                }
            }
        }
        return ArmorSpacing.covered(mask);
    }

    private static boolean wall(LevelChunk chunk, BlockPos pos) {
        var state = chunk.getBlockState(pos);
        return !state.isAir() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)
                && state.isCollisionShapeFullBlock(chunk, pos);
    }
}
