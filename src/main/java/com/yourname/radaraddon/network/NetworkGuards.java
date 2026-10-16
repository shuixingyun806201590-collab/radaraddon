package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 网络包通用校验：世界坐标距离门 + 有限数值。
 */
public final class NetworkGuards {

    public static final double DEFAULT_BLOCK_RANGE = 64.0;
    public static final double SENSOR_WATCH_RANGE = 96.0;
    public static final double HANGAR_RANGE = 16.0;
    /** 航线看板 GUI：操作时须靠近打开的那块 route_board */
    public static final double ROUTE_BOARD_RANGE = 16.0;
    /** 巨炮火控计算机：界面 stillValid 与操作包同一距离（同船/船体近旁仍由 ShipBlockAccess 放行）。 */
    public static final double NAVAL_FC_RANGE = 8.0;
    public static final double COORD_ABS_MAX = 3.0e7;

    private NetworkGuards() {}

    public static boolean isFinite(double v) {
        return Double.isFinite(v);
    }

    public static boolean isFiniteVec(double x, double y, double z) {
        return isFinite(x) && isFinite(y) && isFinite(z)
                && Math.abs(x) <= COORD_ABS_MAX
                && Math.abs(y) <= COORD_ABS_MAX
                && Math.abs(z) <= COORD_ABS_MAX;
    }

    public static boolean isFiniteVec(Vec3 v) {
        return v != null && isFiniteVec(v.x, v.y, v.z);
    }

    /**
     * 玩家靠近方块（VS 船用世界坐标 / 同船 AABB）。
     * EventBus / HUD 类必须走这里，禁止硬引用 {@link ShipBlockAccess}
     *（Forge ModuleClassLoader 会 CNF，即使 jar 里有 class）。
     */
    public static boolean isPlayerNear(Player player, Level level, BlockPos pos, double range) {
        if (player == null || level == null || pos == null) return false;
        double r = range > 0.0 ? range : DEFAULT_BLOCK_RANGE;
        try {
            return ShipBlockAccess.isPlayerNear(player, level, pos, r);
        } catch (NoClassDefFoundError e) {
            return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= r * r;
        }
    }

    /** 同维 + 玩家靠近方块（VS 船用世界坐标 / 同船 AABB）。 */
    public static boolean requireNearBlock(ServerPlayer player, BlockPos pos, double range) {
        if (player == null || pos == null) return false;
        if (player.level() == null || player.level().isClientSide) return false;
        return isPlayerNear(player, player.level(), pos, range);
    }

    public static boolean requireNearBlock(ServerPlayer player, BlockPos pos) {
        return requireNearBlock(player, pos, DEFAULT_BLOCK_RANGE);
    }

    /** 传感器 C2S：只接受真实服务端世界中、玩家当前可在墙屏/GUI 操作到的传感器。 */
    public static boolean allowSensorC2S(ServerPlayer player, BlockPos pos) {
        if (player == null || pos == null) return false;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(player.serverLevel())) return false;
        return requireNearBlock(player, pos, SENSOR_WATCH_RANGE);
    }

    /** 玩家是否处于指示器 RTS 会话。 */
    public static boolean inDesignatorRts(ServerPlayer player) {
        return player != null && player.getPersistentData().getBoolean("designator_rts_mode");
    }
}
