package com.yourname.radaraddon.display;

import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 按 VS2 船（或附近）枚举本船传感器 / 潜望镜。走 chunk BE，避免逐格卡 tick。
 */
public final class ShipSensorScan {

    public static final double FALLBACK_RADIUS = 64.0;

    private static final ThreadLocal<ShipSensorScanMemo> MEMO =
            ThreadLocal.withInitial(ShipSensorScanMemo::new);

    private ShipSensorScan() {}

    public static ShipSensorScanResult scan(Level level, BlockPos anchor) {
        ShipSensorScanResult out = new ShipSensorScanResult();
        if (level == null || anchor == null) return out;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return out;

        Object ship = VS2ReflectionHelper.getShipManagingPos(level, anchor);
        long shipId = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        long key = shipId != 0L ? shipId : anchor.asLong();
        ShipSensorScanMemo memo = MEMO.get();
        long gt = level.getGameTime();
        if (memo.level == level && memo.gameTime == gt && memo.key == key && memo.result != null) {
            return memo.result;
        }

        double[] best = {
                Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE,
                Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE,
                Double.MAX_VALUE, Double.MAX_VALUE
        };

        AABB yard = ship != null ? VS2ReflectionHelper.getShipyardAABB(ship) : null;
        if (yard != null) {
            int cx0 = (int) Math.floor(yard.minX) >> 4;
            int cz0 = (int) Math.floor(yard.minZ) >> 4;
            int cx1 = (int) Math.floor(yard.maxX) >> 4;
            int cz1 = (int) Math.floor(yard.maxZ) >> 4;
            for (int cx = cx0; cx <= cx1; cx++) {
                for (int cz = cz0; cz <= cz1; cz++) {
                    collectChunk(level, cx, cz, anchor, ship, shipId, yard, true, out, best);
                }
            }
        } else {
            int chunkR = (int) Math.ceil(FALLBACK_RADIUS / 16.0) + 1;
            int cx0 = anchor.getX() >> 4;
            int cz0 = anchor.getZ() >> 4;
            for (int cx = cx0 - chunkR; cx <= cx0 + chunkR; cx++) {
                for (int cz = cz0 - chunkR; cz <= cz0 + chunkR; cz++) {
                    collectChunk(level, cx, cz, anchor, ship, shipId, null, shipId != 0L, out, best);
                }
            }
        }
        memo.level = level;
        memo.gameTime = gt;
        memo.key = key;
        memo.result = out;
        return out;
    }

    private static void collectChunk(Level level, int cx, int cz, BlockPos anchor, Object ship, long shipId,
                                     @Nullable AABB yard, boolean requireShipMatch,
                                     ShipSensorScanResult out, double[] best) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return;
        Object chunkShip = VS2ReflectionHelper.getShipManagingChunk(level, cx, cz);
        long chunkShipId = chunkShip != null ? VS2ReflectionHelper.getShipId(chunkShip) : 0L;
        boolean chunkOurs = requireShipMatch && shipId != 0L && chunkShipId == shipId;
        if (requireShipMatch && shipId != 0L && chunkShipId != 0L && chunkShipId != shipId) {
            return;
        }
        if (requireShipMatch && shipId != 0L && !chunkOurs && yard == null) {
            return;
        }
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            BlockPos p = be.getBlockPos();
            double d = anchor.distSqr(p);
            if (shipId == 0L && d > FALLBACK_RADIUS * FALLBACK_RADIUS) continue;

            if (requireShipMatch && shipId != 0L) {
                if (chunkOurs) {
                    // 船坞 chunk claim 内整块属于本船
                } else if (yard != null && yard.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                    // AABB 边缘 chunk：格在船坞盒内即本船
                } else {
                    continue;
                }
            } else if (shipId == 0L) {
                if (chunkShip != null) continue;
            }

            int kind = classifyBe(be);
            if (kind < 0) continue;
            BlockPos imm = d < best[kind] ? p.immutable() : null;
            switch (kind) {
                case 0 -> {
                    out.searchN++;
                    if (imm != null) { best[0] = d; out.search = imm; }
                }
                case 1 -> {
                    out.sonarN++;
                    if (imm != null) { best[1] = d; out.sonar = imm; }
                }
                case 2 -> {
                    out.trackingN++;
                    if (imm != null) { best[2] = d; out.tracking = imm; }
                }
                case 3 -> {
                    out.airborneN++;
                    if (imm != null) { best[3] = d; out.airborne = imm; }
                }
                case 4 -> {
                    out.periN++;
                    if (imm != null) { best[4] = d; out.periscope = imm; }
                }
                case 5 -> {
                    out.designatorN++;
                    if (imm != null) { best[5] = d; out.designator = imm; }
                }
                case 6 -> {
                    out.laserPodN++;
                    if (imm != null) { best[6] = d; out.laserPod = imm; }
                }
                case 7 -> {
                    out.fcrN++;
                    if (imm != null) { best[7] = d; out.fcr = imm; }
                }
                default -> { }
            }
        }
    }

    /** 先认 BE 类型，避免整船每个方块实体都 getBlockState。 */
    private static int classifyBe(BlockEntity be) {
        if (be instanceof SearchRadarBlockEntity) return 0;
        if (be instanceof SonarBlockEntity) return 1;
        if (be instanceof TrackingRadarBlockEntity) return 2;
        if (be instanceof AirborneRadarBlockEntity) return 3;
        if (be instanceof PeriscopeBlockEntity) return 4;
        if (be instanceof CoordinateDesignatorBlockEntity) return 5;
        if (be instanceof LaserTargetingPodBlockEntity) return 6;
        if (be instanceof AirborneFcrBlockEntity) return 7;
        return -1;
    }

    public static String summarize(ShipSensorScanResult r) {
        if (r == null || r.isEmpty()) return "无";
        StringBuilder sb = new StringBuilder();
        if (r.searchN > 0) sb.append("搜索×").append(r.searchN).append(' ');
        if (r.sonarN > 0) sb.append("声纳×").append(r.sonarN).append(' ');
        if (r.trackingN > 0) sb.append("跟踪×").append(r.trackingN).append(' ');
        if (r.airborneN > 0) sb.append("机载×").append(r.airborneN).append(' ');
        if (r.fcrN > 0) sb.append("FCR×").append(r.fcrN).append(' ');
        if (r.periN > 0) sb.append("潜望×").append(r.periN).append(' ');
        if (r.laserPodN > 0) sb.append("吊舱×").append(r.laserPodN).append(' ');
        if (r.designatorN > 0) sb.append("垂发×").append(r.designatorN);
        return sb.toString().trim();
    }
}
