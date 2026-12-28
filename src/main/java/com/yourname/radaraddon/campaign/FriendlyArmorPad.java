package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.body.GroundBlueprint;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A TAOV hull drops from above. Direct-build tel coordinates are not its ground datum. */
final class FriendlyArmorPad {
    private static final int[][] OFFSETS = {
        {0,0},{0,8},{0,-8},{8,0},{-8,0},{8,8},{-8,8},{8,-8},{-8,-8},
        {0,16},{0,-16},{16,0},{-16,0},{16,12},{-16,12},{16,-12},{-16,-12}
    };
    final int heading;
    private final ServerLevel level;
    private final GroundBlueprint bp;
    private final int rx, rz, distance;
    private int occupied, terrain;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    FriendlyArmorPad(ServerLevel level, GroundBlueprint bp, float yaw) {
        this.level = level;
        this.bp = bp;
        heading = Math.round(yaw / 90f) * 90;
        boolean across = (Math.round((heading - bp.localHeading()) / 90) & 1) != 0;
        rx = (across ? bp.size.getZ() : bp.size.getX()) / 2 + 1;
        rz = (across ? bp.size.getX() : bp.size.getZ()) / 2 + 1;
        distance = Math.max("n1000".equals(bp.name) ? 36 : 16, Math.max(rx, rz) + 8);
    }

    Vec3 find(Vec3 player) {
        Vec3 forward = Vec3.directionFromRotation(0, heading);
        for (int[] o : OFFSETS) {
            int d = distance + o[1];
            if (d <= Math.max(rx, rz) + 2) continue;
            double x = Math.floor(player.x + forward.x*d - forward.z*o[0]) + .5;
            double z = Math.floor(player.z + forward.z*d + forward.x*o[0]) + .5;
            if (GroundTankSpawner.reserved(level, bp, x, z)) { occupied++; continue; }
            Vec3 found = test(x, z);
            if (found != null) return found;
        }
        return null;
    }

    /** A service bay is an exact anchor. Never shift a replacement to another installation. */
    Vec3 serviceBay(Vec3 center) {
        if (GroundTankSpawner.reserved(level, bp, center.x, center.z)) return null;
        Vec3 ground = test(Math.floor(center.x) + .5, Math.floor(center.z) + .5);
        return ground != null && Math.abs(ground.y - center.y) <= 6 ? ground : null;
    }

    boolean stillClear(Vec3 pad) {
        Vec3 now = test(pad.x, pad.z);
        return now != null && now.y == pad.y;
    }

    String reason() {
        if (occupied > 0) return "附近落点有人、载具或正在生成的友军，请朝空旷方向呼叫";
        if (terrain > 0) return "附近有深水、树木或地面高差超过 3 格，请朝较缓的陆地呼叫";
        return "前方区块未加载或超出世界边界，请靠近后重试";
    }

    private Vec3 test(double x, double z) {
        int cx = (int)Math.floor(x), cz = (int)Math.floor(z);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        if (!level.getWorldBorder().isWithinBounds(cursor.set(cx-rx,0,cz-rz))
                || !level.getWorldBorder().isWithinBounds(cursor.set(cx+rx,0,cz+rz))) return null;
        for (int i = cx-rx; i <= cx+rx; i++) {
            for (int k = cz-rz; k <= cz+rz; k++) {
                var chunk = level.getChunkSource().getChunkNow(i >> 4, k >> 4);
                if (chunk == null) return null;
                int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, i & 15, k & 15);
                if (y < level.getMinBuildHeight() || y + bp.size.getY() + 2 >= level.getMaxBuildHeight()) return null;
                hi = Math.max(hi,y);
                lo = Math.min(lo,y);
                if (hi-lo > 3 || !chunk.getFluidState(cursor.set(i,y,k)).isEmpty()
                        || chunk.getBlockState(cursor).is(net.minecraft.tags.BlockTags.LEAVES)) {
                    terrain++;
                    return null;
                }
            }
        }
        AABB box = new AABB(cx-rx,lo+1,cz-rz,cx+rx+1,hi+bp.size.getY()+3,cz+rz+1);
        if (!level.getEntitiesOfClass(LivingEntity.class,box).isEmpty()) { occupied++; return null; }
        for (Object hull : VsPhysics.loadedShips(level)) {
            AABB bounds = VsPhysics.worldBounds(hull);
            if (bounds != null && bounds.intersects(box)) { occupied++; return null; }
        }
        return new Vec3(x,hi,z);
    }
}
