package com.yourname.radaraddon.network;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.AirStrikeControllerBlock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 旧 RTS 空袭视角（{@link RtsCameraMovePacket} / {@link ExitRtsModePacket}）的服务端会话。
 * <p>
 * 进入许可只在服务端 Shift+右键空袭控制器时发放，并记下返回点；
 * 镜头包只在许可/会话内生效且限制在返回点附近；退出只按服务端记下的返回点传送。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AirStrikeRtsSession {

    private static final String KEY_MODE = "rts_mode";
    private static final String KEY_GRANT_UNTIL = "rts_grant_until";
    private static final String KEY_RET_X = "rts_ret_x";
    private static final String KEY_RET_Y = "rts_ret_y";
    private static final String KEY_RET_Z = "rts_ret_z";
    private static final String KEY_RET_YAW = "rts_ret_yaw";
    private static final String KEY_RET_PITCH = "rts_ret_pitch";
    private static final String KEY_RET_DIM = "rts_ret_dim";

    /** 许可有效期：S2C EnterRtsModePacket → 客户端首个镜头包的往返余量 */
    private static final long GRANT_TICKS = 200L;
    /** 镜头离返回点的最大水平距离（控制器同步 300 格 / 扫船 500 格） */
    public static final double MAX_CAM_RADIUS = 512.0;
    /** 客户端镜头高度：进入时 玩家Y+800，滚轮夹在 100..1000 */
    private static final double MAX_CAM_ABOVE_RETURN = 900.0;
    private static final double MAX_CAM_Y_FLOOR = 1100.0;

    private AirStrikeRtsSession() {}

    /** 与 AirStrikeControllerBlock#use 的 Shift+右键分支对应：只在服务端发放进入许可并记返回点。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!player.isShiftKeyDown()) return;
        if (event.getLevel() == null || event.getLevel().isClientSide()) return;
        if (!(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof AirStrikeControllerBlock)) return;
        if (!NetworkGuards.isFiniteVec(player.getX(), player.getY(), player.getZ())) return;
        CompoundTag tag = player.getPersistentData();
        tag.putLong(KEY_GRANT_UNTIL, player.level().getGameTime() + GRANT_TICKS);
        tag.putDouble(KEY_RET_X, player.getX());
        tag.putDouble(KEY_RET_Y, player.getY());
        tag.putDouble(KEY_RET_Z, player.getZ());
        tag.putFloat(KEY_RET_YAW, player.getYRot());
        tag.putFloat(KEY_RET_PITCH, player.getXRot());
        tag.putString(KEY_RET_DIM, player.level().dimension().location().toString());
    }

    /**
     * 镜头包入口：有新许可则（重新）开会话；否则须已在会话中。
     * @return 是否允许本次镜头更新
     */
    static boolean acceptCamera(ServerPlayer player) {
        CompoundTag tag = player.getPersistentData();
        long now = player.level().getGameTime();
        if (tag.contains(KEY_GRANT_UNTIL)) {
            long until = tag.getLong(KEY_GRANT_UNTIL);
            tag.remove(KEY_GRANT_UNTIL);
            if (now <= until && sameDim(player, tag)) {
                tag.putBoolean(KEY_MODE, true);
                return true;
            }
        }
        return tag.getBoolean(KEY_MODE) && tag.contains(KEY_RET_X) && sameDim(player, tag);
    }

    /** 把镜头坐标限制在返回点附近；返回 {x,y,z}。 */
    static double[] clampCamera(ServerPlayer player, double x, double y, double z) {
        CompoundTag tag = player.getPersistentData();
        double rx = tag.getDouble(KEY_RET_X);
        double ry = tag.getDouble(KEY_RET_Y);
        double rz = tag.getDouble(KEY_RET_Z);
        double dx = x - rx;
        double dz = z - rz;
        double d2 = dx * dx + dz * dz;
        if (d2 > MAX_CAM_RADIUS * MAX_CAM_RADIUS) {
            double k = MAX_CAM_RADIUS / Math.sqrt(d2);
            x = rx + dx * k;
            z = rz + dz * k;
        }
        double minY = player.level().getMinBuildHeight();
        double maxY = Math.max(MAX_CAM_Y_FLOOR, ry + MAX_CAM_ABOVE_RETURN);
        y = Math.max(minY, Math.min(maxY, y));
        return new double[]{x, y, z};
    }

    /** 断线时会话还开着：放回返回点再存档，避免存在天上的镜头位置。 */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            end(player, false);
        }
    }

    /** 退出：清会话，按服务端返回点传送（忽略客户端坐标）。不在会话中则什么都不做。 */
    static void end(ServerPlayer player) {
        end(player, true);
    }

    private static void end(ServerPlayer player, boolean online) {
        CompoundTag tag = player.getPersistentData();
        tag.remove(KEY_GRANT_UNTIL);
        if (!tag.getBoolean(KEY_MODE)) return;
        tag.putBoolean(KEY_MODE, false);
        boolean has = tag.contains(KEY_RET_X) && tag.contains(KEY_RET_Y) && tag.contains(KEY_RET_Z);
        double rx = tag.getDouble(KEY_RET_X);
        double ry = tag.getDouble(KEY_RET_Y);
        double rz = tag.getDouble(KEY_RET_Z);
        float ryaw = tag.getFloat(KEY_RET_YAW);
        float rpitch = tag.getFloat(KEY_RET_PITCH);
        boolean dimOk = sameDim(player, tag);
        tag.remove(KEY_RET_X);
        tag.remove(KEY_RET_Y);
        tag.remove(KEY_RET_Z);
        tag.remove(KEY_RET_YAW);
        tag.remove(KEY_RET_PITCH);
        tag.remove(KEY_RET_DIM);
        if (!has || !dimOk || !NetworkGuards.isFiniteVec(rx, ry, rz)) return;
        if (!Float.isFinite(ryaw) || !Float.isFinite(rpitch)) {
            ryaw = player.getYRot();
            rpitch = player.getXRot();
        }
        if (!online) {
            // 断线中不发传送包，只改存档位置
            player.moveTo(rx, ry, rz, ryaw, rpitch);
            return;
        }
        // 覆盖掉 RtsCameraMovePacket 同步的天空位置
        player.teleportTo(rx, ry, rz);
        player.setYRot(ryaw);
        player.setXRot(rpitch);
    }

    private static boolean sameDim(ServerPlayer player, CompoundTag tag) {
        String dim = tag.getString(KEY_RET_DIM);
        return !dim.isEmpty() && dim.equals(player.level().dimension().location().toString());
    }
}
