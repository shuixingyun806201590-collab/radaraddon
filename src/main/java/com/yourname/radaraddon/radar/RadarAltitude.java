package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.sensor.RadarAltitudeGain;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * ALT-1：座舱 HUD 的 ALT 读数与机载雷达高度增益共用这一处（客户端 AirborneHmdHud.ownAlt 与服务端
 * ScanContext.forAirborne / AcmRadar 都调它）。船心 Y（雷达所在船；不在船上用 fallback 的 Y）
 * 减 fallback 水平位置那一列的海平面，最终减法在纯函数 {@link RadarAltitudeGain#altitudeM}。顶层类。
 */
public final class RadarAltitude {
    private RadarAltitude() {}

    /**
     * @param radarPos 雷达方块（船坞坐标也可：VS 按方块找所在船）
     * @param fallback 不在船上时的 Y，以及取海平面的那一列（HUD 传玩家位置，服务端传雷达原点）
     * @return 高度（米），fallback 为空返回 NaN
     */
    public static double shipAltM(Level level, BlockPos radarPos, Vec3 fallback) {
        if (fallback == null) return Double.NaN;
        double y = fallback.y;
        if (level != null && radarPos != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, radarPos);
            if (ship != null) {
                Vec3 p = VS2ReflectionHelper.getShipPos(ship);
                if (p != null) y = p.y;
            }
        }
        int sea = RadarSeaMask.seaLevel(level, new Vec3(fallback.x, y, fallback.z));
        return RadarAltitudeGain.altitudeM(y, sea);
    }
}
