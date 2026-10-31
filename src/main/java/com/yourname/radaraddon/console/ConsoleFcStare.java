package com.yourname.radaraddon.console;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.radar.AntennaIndex;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 客户端碟（PL-008 FC-5）：火控席核心自带的跟踪雷达锁定 / 手动跟踪时，服务端碟在盯视（drive = STARE、伺服目标方位、
 * 轴角都随天线方块同步包下来，客户端照同一伺服算法跟）。这期间客户端上<b>任何</b>搜索（本台、同碟的搜索台、旧搜索雷达方块）
 * 都不能在本地转这面碟——它们的 {@code RadarSetScan.drive} 问 {@code TrackingRadarBlockEntity.isLockedUsingDish}，
 * 而这台火控只在服务端登记。所以这里按包 7 标志在客户端另记"这面碟被火控席占着"（{@link #holds}）。
 * <p>10-31 修（碟小幅来回抽搐）：① 原来还在客户端按"核心 → 目标"方位自己发盯视，和服务端"碟 → 目标"差几度，同步包一来就拉回；
 * 现在不发命令，方位以服务端为准。② 同碟的搜索台在客户端不让路，把盯视收回转圈，等同步包再拉回；现在经 {@link #holds} 让路。
 */
public final class ConsoleFcStare {

    /** 客户端：被火控席自带雷达占着的碟 → 有效到哪个 tick（每 tick 续；核心不再 tick / 标志清掉后自然过期） */
    private static final Map<BlockPos, Long> HELD = new HashMap<>();
    static final long HOLD_TICKS = 10L;

    private ConsoleFcStare() {}

    /** 火控核心客户端 tick：@return true = 本 tick 碟归服务端同步来的火控盯视，别按搜索转 */
    public static boolean drive(Level l, ConsoleCoreBlockEntity core) {
        if (l == null || core == null) return false;
        if (Float.isNaN(core.clientStareAz(l.getGameTime()))) return false;
        hold(l, core.getBlockPos());
        return true;
    }

    /** 记 / 续：这台火控核心绑的碟被占着（包 7 一到就记，不等核心下一拍——同碟的搜索台可能先 tick）。 */
    static void hold(Level l, BlockPos core) {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(l, core);
        if (ant == null) return;
        if (HELD.size() > 64) HELD.clear();
        HELD.put(ant.getBlockPos().immutable(), l.getGameTime() + HOLD_TICKS);
    }

    /** 客户端：这面碟正被某台火控席的自带雷达盯着（搜索在本地也要让路）。 */
    public static boolean holds(Level l, BlockPos dish) {
        if (l == null || dish == null || HELD.isEmpty()) return false;
        Long until = HELD.get(dish);
        return until != null && l.getGameTime() <= until;
    }

    /** 断线 / 退档 */
    public static void clear() {
        HELD.clear();
    }
}
