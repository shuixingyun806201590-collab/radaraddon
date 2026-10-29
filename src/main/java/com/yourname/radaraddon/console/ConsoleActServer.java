package com.yourname.radaraddon.console;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * {@link ConsoleActPacket} 的服务端入口：把 Minecraft 对象换算成世界坐标后交给 {@link ConsoleActRules}。
 * <p>坐标规则（TK-004 不变量）：玩家眼睛原始坐标在世界内直接用；在船坞（坐席）先 {@code VsPhysics.pointToWorld(ship, eye, false)}，
 * 不在世界内再试 render 变换，还不行就<b>拒绝</b>（不拿船坞坐标做距离判定，也不猜）。
 * 面板格子中心 / 核心中心：所在 level+pos 若由船管理，同样 pointToWorld。
 * <p>静态状态：序号门与反馈节流，玩家下线 {@link #forget}、停服 {@link #clear}。
 */
public final class ConsoleActServer {

    /** TK-004：VS 船坞从约 2870 万格起 */
    public static final double SHIPYARD_EDGE = 27_000_000;
    private static final long FEEDBACK_INTERVAL_MS = 500L;

    private static final ConsoleActGate GATE = new ConsoleActGate();
    private static final Map<UUID, Long> LAST_FEEDBACK = new HashMap<>();

    private ConsoleActServer() {}

    public static void handle(ConsoleActPacket p, @Nullable ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()) return;
        ServerLevel level = player.serverLevel();
        if (!VsPhysics.isLiveLevel(level)) return;
        long tick = level.getGameTime();
        long nowMs = System.currentTimeMillis();

        // 面板：人在主世界、面板在船坞时经玩家所在船找船坞（ExistingBlockEntities.sensorFor）
        BlockEntity be = ExistingBlockEntities.sensorFor(player, p.panelPos());
        ConsolePanelBlockEntity panel = be instanceof ConsolePanelBlockEntity c ? c : null;
        ConsolePart part = panel == null ? null : panel.parts().atCell(p.cell());

        double[] eye = playerEyeWorld(player);
        double[] cell = null, core = null;
        boolean hasCore = false;
        if (panel != null && part != null) {
            Level pl = panel.getLevel();
            cell = blockPointWorld(pl, panel.getBlockPos(), panel.frame().partCenterLocal(part.cx(), part.cy(), part.w, part.h));
            BlockPos cp = panel.corePos();
            hasCore = cp != null;
            if (hasCore) core = blockPointWorld(pl, cp, new double[]{0.5, 0.5, 0.5});
        }

        int code = ConsoleActRules.apply(GATE, player.getUUID(), player.getId(), p.seq(), tick, nowMs,
                part, p.action(), p.value(), eye, cell, hasCore, core, panel == null ? null : panel.lease());
        if (code == ConsoleActRules.OK) {
            panel.markPartDirty(part.cell);
            panel.setChanged();
            return;
        }
        if (ConsoleActRules.userVisible(code)) feedback(player, ConsoleActRules.langKey(code), nowMs);
    }

    /** 面板部件增删后：全量同步给追踪该块的所有玩家。 */
    public static void syncPanel(ServerLevel level, ConsolePanelBlockEntity panel) {
        if (level == null || panel == null || panel.isRemoved()) return;
        ConsoleNetwork.sendTracking(level, panel.getBlockPos(),
                new ConsolePanelSyncPacket(panel.getBlockPos(), panel.corePos(), panel.parts().list()));
    }

    public static void syncPanelTo(ServerPlayer player, ConsolePanelBlockEntity panel) {
        if (player == null || panel == null) return;
        ConsoleNetwork.sendTo(player, new ConsolePanelSyncPacket(panel.getBlockPos(), panel.corePos(), panel.parts().list()));
    }

    // ------------------------------------------------------------------ 坐标

    /** @return 世界坐标 {x,y,z}，换算失败 null */
    @Nullable
    public static double[] playerEyeWorld(ServerPlayer p) {
        Vec3 raw = p.getEyePosition();
        if (inWorld(raw)) return arr(raw);
        Object ship = ExistingBlockEntities.playerShip(p);
        if (ship == null) return null;
        Vec3 w = VsPhysics.pointToWorld(ship, raw, false);
        if (inWorld(w)) return arr(w);
        w = VsPhysics.pointToWorld(ship, raw, true);
        return inWorld(w) ? arr(w) : null;
    }

    /** 方块局部点 → 世界坐标；方块由船管理时先换算。 */
    @Nullable
    public static double[] blockPointWorld(@Nullable Level level, BlockPos pos, double[] local) {
        if (pos == null || local == null) return null;
        Vec3 pt = new Vec3(pos.getX() + local[0], pos.getY() + local[1], pos.getZ() + local[2]);
        Object ship = level == null ? null : VsPhysics.shipAt(level, pos);
        if (ship == null) return inWorld(pt) ? arr(pt) : null;
        Vec3 w = VsPhysics.pointToWorld(ship, pt, false);
        if (inWorld(w)) return arr(w);
        w = VsPhysics.pointToWorld(ship, pt, true);
        return inWorld(w) ? arr(w) : null;
    }

    public static boolean inWorld(@Nullable Vec3 v) {
        return v != null && Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z)
                && Math.abs(v.x) < SHIPYARD_EDGE && Math.abs(v.z) < SHIPYARD_EDGE;
    }

    private static double[] arr(Vec3 v) {
        return new double[]{v.x, v.y, v.z};
    }

    // ------------------------------------------------------------------ 反馈与清理

    /** action bar，每玩家 ≤ 2 条/s（D2b 的 ConsoleFeedbackPacket 到位后换成它）。 */
    private static void feedback(ServerPlayer player, String key, long nowMs) {
        Long last = LAST_FEEDBACK.get(player.getUUID());
        if (last != null && nowMs - last < FEEDBACK_INTERVAL_MS) return;
        LAST_FEEDBACK.put(player.getUUID(), nowMs);
        player.displayClientMessage(Component.translatable(key), true);
    }

    public static void forget(UUID player) {
        GATE.forget(player);
        LAST_FEEDBACK.remove(player);
        ConsoleValueFlush.releaseLeases(player);
    }

    public static void clear() {
        GATE.clear();
        LAST_FEEDBACK.clear();
    }

    /** 回归测试/诊断用 */
    public static ConsoleActGate gate() {
        return GATE;
    }
}
