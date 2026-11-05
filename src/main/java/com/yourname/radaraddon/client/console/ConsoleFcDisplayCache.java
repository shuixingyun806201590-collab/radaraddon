package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleRadarSyncPacket;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 客户端：每台核心的火控席段（PL-008 FC-2，来自包 7）：绑定的火控坐标、手动指向、波门。FC 画面用。断线清空。
 */
public final class ConsoleFcDisplayCache {

    /** @param az 方位（PPI 数学角）；@param gateM 门中心（m；锁定时 = 斜距） */
    public record FcDisplay(BlockPos fcr, boolean manual, boolean inGate, float az, float el, float gateM) {}

    private static final Map<BlockPos, FcDisplay> MAP = new HashMap<>();

    private ConsoleFcDisplayCache() {}

    static void put(ConsoleRadarSyncPacket p) {
        if ((p.fcFlags() & ConsoleRadarSyncPacket.FC_BOUND) == 0) {
            MAP.remove(p.pos());
            return;
        }
        MAP.put(p.pos().immutable(), new FcDisplay(BlockPos.of(p.fcr()), (p.fcFlags() & ConsoleRadarSyncPacket.FC_MAN) != 0,
                (p.fcFlags() & ConsoleRadarSyncPacket.FC_IN_GATE) != 0, p.fcAz(), p.fcEl(), p.fcGate()));
    }

    @Nullable
    public static FcDisplay get(@Nullable BlockPos core) {
        return core == null ? null : MAP.get(core);
    }

    public static void clear() {
        MAP.clear();
    }
}
