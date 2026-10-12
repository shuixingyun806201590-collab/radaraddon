package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * 关机/断电时一次性停辐射、拆数据链、停碟，避免每 tick 还在扫玩家/转天线。
 */
public final class SensorHalt {

    private SensorHalt() {}

    public static void haltRadar(@Nullable Level level, @Nullable BlockPos console) {
        if (!(level instanceof ServerLevel sl) || console == null) return;
        RadiatingEmitterIndex.remove(sl, console);
        DataLinkRegistry.unregister(sl, console);
        parkDish(sl, console);
    }

    public static void parkDish(@Nullable Level level, @Nullable BlockPos console) {
        if (level == null || console == null) return;
        AesaArrayBlockEntity aesa = AntennaIndex.findAesaForConsole(level, console);
        if (aesa != null) aesa.commandElectronic(0, 0, false);
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, console);
        if (ant != null) ant.park();
    }
}
