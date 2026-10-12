package com.yourname.radaraddon.display;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/** 一次本舰传感器枚举结果；顶层类型避免 tick/渲染路径加载内部类。 */
public final class ShipSensorScanResult {
    @Nullable public BlockPos search;
    @Nullable public BlockPos sonar;
    @Nullable public BlockPos tracking;
    @Nullable public BlockPos airborne;
    @Nullable public BlockPos fcr;
    @Nullable public BlockPos periscope;
    @Nullable public BlockPos designator;
    @Nullable public BlockPos laserPod;
    @Nullable public BlockPos cannonTurret;
    public int searchN;
    public int sonarN;
    public int trackingN;
    public int airborneN;
    public int fcrN;
    public int periN;
    public int designatorN;
    public int laserPodN;
    public int cannonN;

    public boolean anySensor() {
        return search != null || sonar != null || tracking != null || airborne != null || fcr != null;
    }

    public boolean isEmpty() {
        return !anySensor() && periscope == null && designator == null && laserPod == null
                && cannonTurret == null;
    }

    @Nullable
    public BlockPos primary() {
        if (search != null) return search;
        if (sonar != null) return sonar;
        if (tracking != null) return tracking;
        if (airborne != null) return airborne;
        if (fcr != null) return fcr;
        return periscope;
    }

    @Nullable
    public BlockPos secondaryFor(@Nullable BlockPos primary) {
        if (primary == null) return null;
        if (primary.equals(search) && sonar != null) return sonar;
        if (primary.equals(sonar) && search != null) return search;
        if (!primary.equals(search) && search != null) return search;
        if (!primary.equals(sonar) && sonar != null) return sonar;
        if (!primary.equals(tracking) && tracking != null) return tracking;
        if (!primary.equals(airborne) && airborne != null) return airborne;
        if (!primary.equals(fcr) && fcr != null) return fcr;
        return null;
    }
}
