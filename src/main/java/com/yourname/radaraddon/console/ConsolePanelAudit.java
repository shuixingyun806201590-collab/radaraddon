package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 读档核对（TK-007 1.2 "读档 onLoad 延迟 1 tick"）：面板带着 CorePos 读进来，
 * 核心那时可能已经不在（核心在面板区块卸载期间被拆）。服务端 tick 末核对一次：
 * 核心区块已加载且核心不存在 / 核心重算完仍不认这块 → 清空 CorePos。核心区块没加载 → 留着不判。
 * 面板仍然没有 ticker；队列停服清空。
 */
public final class ConsolePanelAudit {

    private static final int MAX_TRIES = 5;
    private static final ConcurrentLinkedQueue<ConsoleAuditEntry> QUEUE = new ConcurrentLinkedQueue<>();

    private ConsolePanelAudit() {}

    public static void enqueue(ServerLevel level, BlockPos pos) {
        QUEUE.add(new ConsoleAuditEntry(level, pos.immutable(), 0));
    }

    public static void drain() {
        if (QUEUE.isEmpty()) return;
        List<ConsoleAuditEntry> again = new ArrayList<>();
        ConsoleAuditEntry e;
        while ((e = QUEUE.poll()) != null) {
            if (!check(e)) again.add(new ConsoleAuditEntry(e.level(), e.pos(), e.tries() + 1));
        }
        for (ConsoleAuditEntry a : again) {
            if (a.tries() < MAX_TRIES) QUEUE.add(a);
        }
    }

    /** @return true = 已判完（或无需再判） */
    private static boolean check(ConsoleAuditEntry e) {
        ConsolePanelBlockEntity panel = ConsoleWorld.panel(e.level(), e.pos());
        if (panel == null || panel.corePos() == null) return true;
        BlockPos core = panel.corePos();
        if (ConsoleWorld.probe(e.level()).apply(core) == ConsoleNodeKind.UNLOADED) return true;
        ConsoleCoreBlockEntity c = ConsoleWorld.core(e.level(), core);
        if (c == null) {
            panel.setCorePos(null);
            return true;
        }
        if (c.membersDirty()) return false;
        if (!c.members().contains(e.pos())) panel.clearCoreIf(core);
        return true;
    }

    public static void reset() {
        QUEUE.clear();
    }
}
