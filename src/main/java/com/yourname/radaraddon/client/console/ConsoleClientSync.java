package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleFeedbackPacket;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePanelSyncPacket;
import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsoleValueEntry;
import com.yourname.radaraddon.console.ConsoleValuePacket;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 把 {@link ConsolePanelSyncPacket} / {@link ConsoleValuePacket} 写进客户端面板 BE（只读已加载块，照 {@code ArrayClient.sync}）。
 * 客户端不求值，只按同步到的状态渲染（TK-007 §3.5）。
 */
public final class ConsoleClientSync {

    private ConsoleClientSync() {}

    public static void applyPanel(ConsolePanelSyncPacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || p == null) return;
        BlockEntity be = ExistingBlockEntities.get(mc.level, p.panelPos());
        if (!(be instanceof ConsolePanelBlockEntity panel)) return;
        panel.applySync(p.corePos(), p.parts());
        ConsoleClientLease.clearPanel(p.panelPos());
    }

    /** 包 5：接线/操作反馈 → action bar + 短音 + 已选端口状态（{@link ConsoleClientCable}）。 */
    public static void feedback(ConsoleFeedbackPacket p) {
        if (p != null) ConsoleClientCable.onFeedback(p);
    }

    public static void applyValues(ConsoleValuePacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || p == null) return;
        BlockEntity be = ExistingBlockEntities.get(mc.level, p.panelPos());
        if (!(be instanceof ConsolePanelBlockEntity panel)) return;
        long now = System.currentTimeMillis();
        for (ConsoleValueEntry e : p.entries()) {
            ConsolePart part = panel.parts().anchored(e.cell());
            if (part == null || part.type != e.type()) continue; // 与全量同步不一致：等下一次 PanelSync
            part.type.applySynced(part.state, e.state());
            ConsoleClientLease.note(p.panelPos(), e.cell(), e.leaseEntity(), now);
        }
    }
}
