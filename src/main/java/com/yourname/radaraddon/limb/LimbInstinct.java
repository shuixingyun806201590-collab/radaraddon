package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Idle attention only. No targeting, ownership, grip or automatic attack orders. */
final class LimbInstinct extends LimbInstinctMotion {
    private static final double RANGE = 16.0;
    private static final int MAX_CANDIDATES = 24;
    private static final EntityTypeTest<Entity, LivingEntity> LIVING = EntityTypeTest.forClass(LivingEntity.class);
    private static final Map<ServerLevel, LimbInstinctPool> POOLS = new WeakHashMap<>();

    /** Called on the server from the live-level tick, before standby IK. */
    void look(ServerLevel level, Object ship, BlockPos base, Vec3 mount, int facing, int[][] hinges,
              double[] desired, long now) {
        if (mount == null || rebounding()) {
            ignore();
            return;
        }
        long id = VsPhysics.shipId(ship);
        long group = id > 0 ? id : Long.MIN_VALUE | BlockPos.asLong(base.getX() >> 5, base.getY() >> 5, base.getZ() >> 5);
        LimbInstinctPool pool = POOLS.computeIfAbsent(level, k -> new LimbInstinctPool());
        LimbInstinctWatch watch = pool.watch(group, now);
        if (watch==null) { ignore(); return; }
        if (watch.sample(now)) {
            watch.target = find(level, mount, pool.near, watch.target);
        }
        if (watch.target == -1 || !(level.getEntity(watch.target) instanceof LivingEntity subject)
                || !subject.isAlive() || subject.isSpectator() || subject.distanceToSqr(mount) > RANGE * RANGE) {
            ignore();
            return;
        }
        int slot = watch.claim(base.asLong(), now);
        if (slot < 0) {
            ignore();
            return;
        }
        if (!notice(subject.getId(), slot, base.hashCode(), now)) return;
        double dx = subject.getX() - mount.x, dy = subject.getEyeY() - mount.y, dz = subject.getZ() - mount.z;
        if (ship != null) {
            Vec3 local = VsPhysics.directionToLocal(ship, new Vec3(dx, dy, dz), false);
            if (local == null) return;
            dx = local.x;
            dy = local.y;
            dz = local.z;
        }
        if (Double.isFinite(dx + dy + dz)) {
            glance(facing, LimbKinematics.mountYaw(hinges), hinges, desired, dx, dy, dz);
        }
    }

    private static boolean interesting(LivingEntity e) {
        if (!e.isAlive() || e.isSpectator() || e.isPassenger() || e.isInvisible()) return false;
        return e instanceof ServerPlayer || e instanceof Enemy || e.distanceToSqr(e.xo, e.yo, e.zo) > 0.0009;
    }

    private static int find(ServerLevel level, Vec3 mount, ArrayList<LivingEntity> near, int previous) {
        int choice = -1;
        double best = RANGE * RANGE;
        try {
            level.getEntities(LIVING, new AABB(mount, mount).inflate(RANGE),
                    LimbInstinct::interesting, near, MAX_CANDIDATES);
            for (int i = 0; i < near.size(); i++) {
                LivingEntity e = near.get(i);
                double d = e.distanceToSqr(mount);
                if (d > RANGE * RANGE) continue;
                // Retain a passing subject across scans instead of flickering between equally close players.
                double score = d * (e instanceof Enemy ? 0.5 : e instanceof ServerPlayer ? 0.7 : 1.0);
                if (e.getId() == previous) score *= 0.65;
                if (score < best) {
                    choice = e.getId();
                    best = score;
                }
            }
            return choice;
        } finally {
            near.clear(); // no retained entities or reference back to the weak level key
        }
    }
}
