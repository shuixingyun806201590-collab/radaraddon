package com.yourname.radaraddon.client;

import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import org.jetbrains.annotations.Nullable;

/**
 * 潜望测距：先实体、后方块；跳过本舰方块与近端桅杆。
 */
public final class PeriscopeRangeHelper {

    public static final double RANGE_MAX = 512.0;

    public static final class Result {
        public final double meters;
        public final String label;
        @Nullable public final String targetName;

        public Result(double meters, String label, @Nullable String targetName) {
            this.meters = meters;
            this.label = label;
            this.targetName = targetName;
        }
    }

    private PeriscopeRangeHelper() {}

    public static Vec3 lookVector(float yawDeg, float pitchDeg) {
        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        float pitchRad = pitchDeg * Mth.DEG_TO_RAD;
        float cosP = Mth.cos(pitchRad);
        return new Vec3(
                -Mth.sin(yawRad) * cosP,
                -Mth.sin(pitchRad),
                Mth.cos(yawRad) * cosP).normalize();
    }

    public static Result measure(Level level, @Nullable Player player, Vec3 from, Vec3 look,
                                 @Nullable Object ownShip) {
        if (level == null || from == null || look == null) {
            return new Result(-1, "---", null);
        }
        look = look.normalize();
        long ownShipId = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
        Vec3 end = from.add(look.scale(RANGE_MAX));

        EntityHitResult ent = clipEntity(level, player, from, end);
        BlockHitResult block = clipBlocks(level, player, from, look, end, ownShipId);

        double entDist = ent != null ? from.distanceTo(ent.getLocation()) : Double.POSITIVE_INFINITY;
        double blkDist = (block != null && block.getType() != HitResult.Type.MISS)
                ? from.distanceTo(block.getLocation()) : Double.POSITIVE_INFINITY;

        if (entDist <= blkDist && ent != null && Double.isFinite(entDist)) {
            return new Result(entDist, formatMeters(entDist), ent.getEntity().getName().getString());
        }
        if (Double.isFinite(blkDist) && blkDist < RANGE_MAX) {
            return new Result(blkDist, formatMeters(blkDist), null);
        }
        return new Result(-1, ">" + (int) RANGE_MAX + "m", null);
    }

    private static String formatMeters(double m) {
        if (m < 10) return String.format("%.1fm", m);
        return String.format("%.0fm", m);
    }

    @Nullable
    private static EntityHitResult clipEntity(Level level, @Nullable Player player, Vec3 from, Vec3 end) {
        AABB box = new AABB(from, end).inflate(1.25);
        Entity shooter = player != null ? player : null;
        if (shooter == null) {
            // 无玩家时仍扫实体
            EntityHitResult best = null;
            double bestD = Double.POSITIVE_INFINITY;
            for (Entity e : level.getEntities((Entity) null, box, PeriscopeRangeHelper::isRangeTarget)) {
                AABB bb = e.getBoundingBox().inflate(0.15);
                var opt = bb.clip(from, end);
                if (opt.isEmpty()) continue;
                double d = from.distanceToSqr(opt.get());
                if (d < bestD) {
                    bestD = d;
                    best = new EntityHitResult(e, opt.get());
                }
            }
            return best;
        }
        return ProjectileUtil.getEntityHitResult(
                shooter, from, end, box, PeriscopeRangeHelper::isRangeTarget, 0.0);
    }

    private static boolean isRangeTarget(Entity e) {
        if (e == null || !e.isAlive() || e.isSpectator()) return false;
        if (e instanceof PeriscopeCameraEntity) return false;
        return e.isPickable();
    }

    @Nullable
    private static BlockHitResult clipBlocks(Level level, @Nullable Player player, Vec3 from, Vec3 look,
                                             Vec3 end, long ownShipId) {
        WorldShipRayHit hit = WorldShipRayClip.clip(level, from, end, ownShipId);
        if (hit.miss()) return null;
        if (from.distanceTo(hit.location()) >= 1.2) {
            return hit.toBlockHit();
        }
        Vec3 next = hit.location().add(look.scale(0.15));
        WorldShipRayHit again = WorldShipRayClip.clip(level, next, end, ownShipId);
        return again.miss() ? null : again.toBlockHit();
    }
}
