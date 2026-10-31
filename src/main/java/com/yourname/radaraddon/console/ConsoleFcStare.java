package com.yourname.radaraddon.console;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.radar.AntennaIndex;
import net.minecraft.world.level.Level;

/**
 * 客户端碟（PL-008 FC-5）：火控席核心自带的跟踪雷达锁定时，服务端碟在盯目标，客户端碟照包 7 的方位盯过去
 * （同跟踪雷达方块 {@code clientMirrorLock}；优先级同火控锁定）。脱锁后交回搜索转碟，{@code RadarSetScan.drive} 自己 endStare。
 */
public final class ConsoleFcStare {

    private ConsoleFcStare() {}

    /** @return true = 本 tick 碟在盯目标，别再按搜索转 */
    public static boolean drive(Level l, ConsoleCoreBlockEntity core) {
        if (l == null || core == null) return false;
        float az = core.clientStareAz(l.getGameTime());
        if (Float.isNaN(az)) return false;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(l, core.getBlockPos());
        if (ant != null) ant.commandStare(RadarAntennaBlockEntity.PRI_TRACK_STARE, ant.headingFromWorldAzimuth(az), core.getBlockPos());
        return true;
    }
}
