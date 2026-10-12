package com.yourname.radaraddon.carrier;

import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 航母 RTS 防呆：块强制加载、返回点相对指挥台、解析指挥台。
 */
public final class CarrierRtsSupport {

    /** 返回点相对指挥台的最大水平距离；过大则贴指挥台站 */
    private static final double MAX_RETURN_OFFSET = 48.0;
    private static final double SHIPYARD_COORD_ABS = 100_000.0;

    private CarrierRtsSupport() {}

    /** 进入：记下相对指挥台的站位偏移（跟船），并强制加载指挥台区块 */
    public static void beginSession(ServerPlayer player, ServerLevel level, BlockPos carrierPos) {
        CompoundTag tag = player.getPersistentData();
        tag.putBoolean("carrier_rts_mode", true);
        tag.putLong("carrier_rts_block", carrierPos.asLong());

        Vec3 carrierWorld = VsShipCache.getBlockWorldPos(level, carrierPos);
        Vec3 playerPos = player.position();
        // 船坞坐标绝不能当返回点（否则会落到别的船/陆地航母堆里）
        if (looksLikeShipyard(playerPos) || !isFinitePos(playerPos.x, playerPos.y, playerPos.z)) {
            playerPos = safeStandNear(carrierWorld);
        }
        if (looksLikeShipyard(carrierWorld) || !isFinitePos(carrierWorld.x, carrierWorld.y, carrierWorld.z)) {
            carrierWorld = playerPos;
        }

        double ox = playerPos.x - carrierWorld.x;
        double oy = playerPos.y - carrierWorld.y;
        double oz = playerPos.z - carrierWorld.z;
        if (ox * ox + oz * oz > MAX_RETURN_OFFSET * MAX_RETURN_OFFSET || Math.abs(oy) > 40) {
            ox = 0.5;
            oy = 1.0;
            oz = 0.5;
        }
        tag.putDouble("carrier_rts_off_x", ox);
        tag.putDouble("carrier_rts_off_y", oy);
        tag.putDouble("carrier_rts_off_z", oz);
        tag.putFloat("carrier_rts_ret_yaw", player.getYRot());
        tag.putFloat("carrier_rts_ret_pitch", player.getXRot());
        // 清掉旧绝对坐标，避免误用
        tag.remove("carrier_rts_ret_x");
        tag.remove("carrier_rts_ret_y");
        tag.remove("carrier_rts_ret_z");

        forceCarrierChunks(level, carrierPos, true);
    }

    /**
     * 退出：按「指挥台当前世界坐标 + 进入时偏移」送回。
     * 船移动后仍回到本舰指挥台旁，不会落到旧世界坐标/别的船。
     */
    public static void endSession(ServerPlayer player) {
        CompoundTag tag = player.getPersistentData();
        BlockPos carrierPos = null;
        if (tag.contains("carrier_rts_block")) {
            carrierPos = BlockPos.of(tag.getLong("carrier_rts_block"));
        }

        float ryaw = tag.contains("carrier_rts_ret_yaw") ? tag.getFloat("carrier_rts_ret_yaw") : player.getYRot();
        float rpitch = tag.contains("carrier_rts_ret_pitch") ? tag.getFloat("carrier_rts_ret_pitch") : player.getXRot();

        Vec3 dest = player.position();
        if (carrierPos != null && player.level() instanceof ServerLevel sl) {
            Vec3 cw = VsShipCache.getBlockWorldPos(sl, carrierPos);
            if (!looksLikeShipyard(cw) && isFinitePos(cw.x, cw.y, cw.z)) {
                double ox = tag.contains("carrier_rts_off_x") ? tag.getDouble("carrier_rts_off_x") : 0.5;
                double oy = tag.contains("carrier_rts_off_y") ? tag.getDouble("carrier_rts_off_y") : 1.0;
                double oz = tag.contains("carrier_rts_off_z") ? tag.getDouble("carrier_rts_off_z") : 0.5;
                dest = cw.add(ox, oy, oz);
                // 最终再钉一次：必须在本指挥台附近
                if (dest.distanceToSqr(cw) > (MAX_RETURN_OFFSET + 8) * (MAX_RETURN_OFFSET + 8)
                        || looksLikeShipyard(dest)) {
                    dest = safeStandNear(cw);
                }
            } else {
                // 指挥台世界坐标异常：尽量留在原地，不要乱传
                dest = player.position();
                if (looksLikeShipyard(dest)) {
                    dest = safeStandNear(player.position());
                }
            }
        }

        tag.putBoolean("carrier_rts_mode", false);
        tag.remove("carrier_rts_block");
        tag.remove("carrier_rts_off_x");
        tag.remove("carrier_rts_off_y");
        tag.remove("carrier_rts_off_z");
        tag.remove("carrier_rts_ret_x");
        tag.remove("carrier_rts_ret_y");
        tag.remove("carrier_rts_ret_z");
        tag.remove("carrier_rts_ret_yaw");
        tag.remove("carrier_rts_ret_pitch");
        tag.putLong("carrier_rts_exit_until", player.level().getGameTime() + 15);

        if (Double.isFinite(dest.x) && Double.isFinite(dest.y) && Double.isFinite(dest.z)
                && !looksLikeShipyard(dest)) {
            player.teleportTo(dest.x, dest.y, dest.z);
        }
        player.setYRot(ryaw);
        player.setXRot(rpitch);
        player.setDeltaMovement(0, 0, 0);

        if (carrierPos != null && player.level() instanceof ServerLevel sl) {
            if (!anyOtherRtsOn(sl, carrierPos, player)) {
                forceCarrierChunks(sl, carrierPos, false);
            }
        }
    }

    private static Vec3 safeStandNear(Vec3 carrierWorld) {
        if (carrierWorld == null) return Vec3.ZERO;
        return carrierWorld.add(0.5, 1.0, 0.5);
    }

    private static boolean looksLikeShipyard(Vec3 v) {
        return v != null && (Math.abs(v.x) > SHIPYARD_COORD_ABS || Math.abs(v.z) > SHIPYARD_COORD_ABS);
    }

    public static boolean isAlreadyInRts(ServerPlayer player) {
        return player.getPersistentData().getBoolean("carrier_rts_mode");
    }

    public static void forceCarrierChunks(ServerLevel level, BlockPos pos, boolean forced) {
        if (level == null || pos == null) return;
        int cx = SectionPos.blockToSectionCoord(pos.getX());
        int cz = SectionPos.blockToSectionCoord(pos.getZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setChunkForced(cx + dx, cz + dz, forced);
            }
        }
    }

    public static CarrierBlockEntity resolveCarrier(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) return null;
        ServerLevel sl = player.serverLevel();
        sl.getChunk(pos);
        if (player.getPersistentData().getBoolean("carrier_rts_mode")) {
            forceCarrierChunks(sl, pos, true);
        }
        BlockEntity be = sl.getBlockEntity(pos);
        return be instanceof CarrierBlockEntity c ? c : null;
    }

    private static boolean anyOtherRtsOn(ServerLevel level, BlockPos pos, ServerPlayer except) {
        if (level.getServer() == null) return false;
        long key = pos.asLong();
        for (ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            if (p == except) continue;
            CompoundTag tag = p.getPersistentData();
            if (!tag.getBoolean("carrier_rts_mode")) continue;
            if (tag.getLong("carrier_rts_block") == key) return true;
        }
        return false;
    }

    public static boolean isFinitePos(double x, double y, double z) {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z)
        && Math.abs(x) < 3.0e7 && Math.abs(z) < 3.0e7 && y > -2048 && y < 4096;
    }

    public static Vec3 clampCamDelta(Vec3 from, Vec3 to, double maxDist) {
        if (from == null || to == null) return to;
        double d2 = from.distanceToSqr(to);
        double max = maxDist * maxDist;
        if (d2 <= max || d2 < 1e-6) return to;
        double t = maxDist / Math.sqrt(d2);
        return from.add(to.subtract(from).scale(t));
    }
}
