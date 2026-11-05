package com.yourname.radaraddon.console;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/**
 * 服务端每 tick 末（{@code ServerTickEvent END}）：对本 tick 有动作的面板做"沉降"（按钮自动弹起、手轮 rate 归零、租约过期），
 * 再把变化的格子打成 {@link ConsoleValuePacket} 发给追踪者（≤ 1 包/tick/面板，空闲面板 0 包；TK-007 §3.5 第 4 步）。
 * <p>面板本身没有 ticker（不变量 1）；这里是服务器 tick 事件，不是 BE tick。合并 D1/D3b 后核心的 {@code ConsoleSync.flush()}
 * 可以直接调 {@link #flushPanel}。静态集合在停服 {@link #clear} 时清空；已移除的 BE 自动剔除。
 */
public final class ConsoleValueFlush {

    private static final Set<ConsolePanelBlockEntity> ACTIVE = new LinkedHashSet<>();

    private ConsoleValueFlush() {}

    /** 面板有动作/变化：进入活跃集，直到没有待弹起按钮、没有脏格子。 */
    public static void activate(ConsolePanelBlockEntity panel) {
        if (panel != null && !panel.isRemoved()) ACTIVE.add(panel);
    }

    public static void tick(long nowMs) {
        if (ACTIVE.isEmpty()) return;
        for (Iterator<ConsolePanelBlockEntity> it = ACTIVE.iterator(); it.hasNext(); ) {
            ConsolePanelBlockEntity panel = it.next();
            if (panel.isRemoved() || !(panel.getLevel() instanceof ServerLevel sl)) {
                it.remove();
                continue;
            }
            long tick = sl.getGameTime();
            boolean stillBusy = false;
            for (ConsolePart p : panel.parts().list()) {
                if (p.type.serverSettle(p.state, tick)) panel.markPartDirty(p.cell);
                if ("button".equals(p.type.id) && p.state.getBoolean("Down")) stillBusy = true;
            }
            panel.lease().expire(nowMs);
            flushPanel(sl, panel, nowMs);
            if (!stillBusy && !panel.hasDirty()) it.remove();
        }
    }

    /** 把面板的脏格子打包发出（无脏格子不发）。 */
    public static void flushPanel(ServerLevel level, ConsolePanelBlockEntity panel, long nowMs) {
        if (!panel.hasDirty()) return;
        int[] cells = panel.drainDirty();
        List<ConsoleValueEntry> entries = new ArrayList<>(cells.length);
        for (int cell : cells) {
            ConsolePart p = panel.parts().anchored(cell);
            if (p == null) continue;
            entries.add(new ConsoleValueEntry(cell, p.type, p.state, panel.lease().holderEntity(cell, nowMs)));
        }
        if (entries.isEmpty()) return;
        ConsoleNetwork.sendTracking(level, panel.getBlockPos(), new ConsoleValuePacket(panel.getBlockPos(), entries));
    }

    /** 玩家下线：释放其在活跃面板上的全部租约。 */
    public static void releaseLeases(UUID player) {
        for (ConsolePanelBlockEntity panel : ACTIVE) panel.lease().release(player);
    }

    public static void clear() {
        for (ConsolePanelBlockEntity panel : ACTIVE) panel.lease().clear();
        ACTIVE.clear();
    }

    public static int activeCount() {
        return ACTIVE.size();
    }
}
