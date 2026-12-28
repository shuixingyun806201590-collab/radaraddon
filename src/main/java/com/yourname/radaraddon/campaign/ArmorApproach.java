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
    private int failures, flank;
    // Anchor the first close pass. A continuing lock must not turn into an
    // endless orbit, or launch both wings out of the defended sector.
    private double anchorX, anchorZ, acrossX, acrossZ;
    private boolean cutting, formed;
    private double pace;
    private long started;

    boolean engaged() { return target > 0; }
    Vec3 waypoint() { return waypoint; }
    boolean holding() { return holding; }
    double speed() { return pace; }

    private void clear() {
        target = nextProbe = nextOrder = 0;
        failures = 0;
        covered = holding = cutting = formed = false;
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
        boolean replan = plan(level, id, opponent, now, GroundNavGoto.needsRetry(id), 0);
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
    boolean plan(ServerLevel level, long id, long opponent, long now, boolean retry, double fallbackLane) {
        if (opponent <= 0 || opponent == id) {
            clear();
            return false;
        }
        double wing = GroundGuardCombat.assaultLane(level, id, now, fallbackLane);
        if (!engaged()) {
            flank = (id & 1) == 0 ? 1 : -1;
            nextOrder = 0;
            failures = 0;
            holding = cutting = false;
        }
        // A turret changing targets must not tear down the current route every scan.
        target = opponent;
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
        double available = ArmorSpacing.maneuverRoom(clearance, covered);
        Vec3 v = VsPhysics.linearVelocity(own), w = VsPhysics.linearVelocity(enemy);
        double closing = v.x * dx + v.z * dz;
        double brake = ArmorSpacing.brake(closing, -w.x * dx - w.z * dz, GroundPilots.modelOf(id).brakeDecel);
        if (!Double.isFinite(available + brake) || ArmorSpacing.mustBrake(available, brake, closing, holding))
            return halt();

        holding = false;
        boolean cut = ArmorSpacing.cut(available, brake, covered, cutting);
        // The platoon is formed on a five-tick cadence, often after our first leg.
        // Spread once at join, without restarting on every reshuffle or turret handoff.
        if (!formed && !cut && Math.abs(wing) > .1) {
            formed = true;
            waypoint = null;
        }
        if (waypoint != null && cut == cutting) {
            double wx = waypoint.x - a.x, wz = waypoint.z - a.z;
            double remaining = Math.hypot(wx, wz);
            double forward = wx * dx + wz * dz;
            // Give the shared planner time to finish and the hull time to pivot.
            // Preserve a safe leg even if the turret picks a neighbouring target.
            if (forward <= Math.max(0, available - 1) && forward >= -remaining * .7) {
                if (now < nextOrder) return false;
                if (!retry && remaining > (cut ? 5 : 10) && now - started < 180) return false;
            }
        }
        if (retry && now < nextOrder && waypoint != null) return false;
        if (cut && !cutting) {
            if (Math.abs(wing) > .1) flank = wing > 0 ? 1 : -1;
            anchorX = a.x;
            anchorZ = a.z;
            acrossX = -dz;
            acrossZ = dx;
        } else if (cut) {
            double offset = (a.x - anchorX) * acrossX + (a.z - anchorZ) * acrossZ;
            flank = ArmorSpacing.returnLeg(offset, dx * acrossZ - dz * acrossX, flank, covered);
        }
        if (retry || waypoint != null && now - started >= 180) {
            flank = -flank;
            failures = failures % 4 + 1;
        } else failures = 0;
        cutting = cut;
        started = now;
        nextOrder = now + 12 + (id & 3);
        pace = cut ? (covered ? 4 : 6) : (covered ? 6 : 10);
        double step = ArmorSpacing.forward(available, cut, covered);
        double side = ArmorSpacing.lateral(wing, flank, cut, covered, failures);
        waypoint = a.add(dx * step - dz * side, 0, dz * step + dx * side);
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
