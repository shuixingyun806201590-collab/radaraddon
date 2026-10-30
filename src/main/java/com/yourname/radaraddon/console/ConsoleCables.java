package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 接线 / 剪线的服务端入口（TK-007 §3.3 / §3.4 / §3.9）。两次点击都是普通方块 {@code use}（物品 {@code useOn}），
 * 服务端自己从命中点算端口，<b>不需要 C2S 包</b>；每个玩家的"已选端口 A"只存在服务端（30 s 超时）。
 * 坐标规则（TK-004）：距离判定一律先换算到世界坐标；剪线射线同样在世界坐标里算。
 * 静态状态：待选表；玩家下线 {@link #forget}、停服 {@link #clear}。
 */
public final class ConsoleCables {

    public static final long SELECT_TIMEOUT_MS = 30_000L;
    /** 端口操作距离 = 部件操作距离（TK-007 §3.9：6 格） */
    public static final double MAX_REACH = ConsoleActRules.MAX_REACH;
    /** 剪线钳找线的范围（以点击方块为中心） */
    public static final int CUT_SCAN = 2;

    private record Pending(BlockPos core, ConsolePort port, long expiresMs) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    private ConsoleCables() {}

    // ------------------------------------------------------------------ 线缆物品

    /**
     * 线缆右键面板 / 核心：第一次选端口 A（{@code SELECTED}），第二次校验并建线（{@code CONNECTED} / 错误码）。
     *
     * @return 是否消耗了这次点击（没端口 → false，让别的交互继续）
     */
    public static boolean clickPort(ServerLevel sl, ServerPlayer player, BlockPos pos, @Nullable Direction side, Vec3 hitLoc) {
        if (!VsPhysics.isLiveLevel(sl) || player == null || !player.isAlive() || player.isSpectator()) return false;
        long now = System.currentTimeMillis();
        ConsolePortLookup.Hit hit = ConsolePortLookup.hit(sl, pos, side,
                hitLoc.x - pos.getX(), hitLoc.y - pos.getY(), hitLoc.z - pos.getZ());
        if (hit == null) {
            ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.NO_PORT, "");
            return false;
        }
        if (hit.core() == null) {
            ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.NO_CORE, "");
            return true;
        }
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, hit.core());
        if (core == null || (!hit.port().end().core() && !core.members().contains(pos))) {
            ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.NO_CORE, "");
            return true;
        }
        int reach = reach(player, sl, pos, hit.core());
        if (reach != ConsoleFeedbackPacket.CONNECTED) {
            ConsoleNetwork.feedback(player, reach, "");
            return true;
        }
        Pending a = PENDING.get(player.getUUID());
        if (a != null && a.expiresMs < now) a = null;
        if (a == null) {
            PENDING.put(player.getUUID(), new Pending(hit.core(), hit.port(), now + SELECT_TIMEOUT_MS));
            ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.SELECTED, hit.port().labelKey());
            return true;
        }
        PENDING.remove(player.getUUID());
        if (!a.core.equals(hit.core())) {
            ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.RANGE, "");
            return true;
        }
        // 端口 A 可能在等待期间被拆 / 改类型：重新解析一次
        ConsolePort fresh = ConsolePortLookup.resolve(sl, hit.core(), a.port.end());
        if (fresh == null) {
            ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.NO_PORT, "");
            return true;
        }
        int code = core.graph().connect(fresh, hit.port());
        if (code == ConsoleFeedbackPacket.CONNECTED) core.cablesChanged(sl);
        ConsoleNetwork.feedback(player, code, code == ConsoleFeedbackPacket.CONNECTED ? hit.port().type().code : "");
        return true;
    }

    /** Shift 右键 / 超时：取消已选端口。 */
    public static boolean cancel(ServerPlayer player) {
        if (player == null) return false;
        boolean had = PENDING.remove(player.getUUID()) != null;
        if (had) ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.CANCELLED, "");
        return had;
    }

    public static boolean hasPending(UUID player) {
        Pending p = PENDING.get(player);
        return p != null && p.expiresMs >= System.currentTimeMillis();
    }

    // ------------------------------------------------------------------ 剪线钳

    /** 剪线钳右键端口：删该端口全部线。没命中端口 → 试射线剪中段。 */
    public static boolean cut(ServerLevel sl, ServerPlayer player, BlockPos pos, @Nullable Direction side, Vec3 hitLoc) {
        if (!VsPhysics.isLiveLevel(sl) || player == null || !player.isAlive() || player.isSpectator()) return false;
        ConsolePortLookup.Hit hit = ConsolePortLookup.hit(sl, pos, side,
                hitLoc.x - pos.getX(), hitLoc.y - pos.getY(), hitLoc.z - pos.getZ());
        if (hit != null && hit.core() != null) {
            ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, hit.core());
            if (core == null) return false;
            int reach = reach(player, sl, pos, hit.core());
            if (reach != ConsoleFeedbackPacket.CONNECTED) {
                ConsoleNetwork.feedback(player, reach, "");
                return true;
            }
            List<ConsoleCable> gone = core.graph().removePort(hit.port().end());
            if (!gone.isEmpty()) {
                for (ConsoleCable c : gone) ConsoleGraph.resetInput(core, c);
                core.cablesChanged(sl);
                ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.CUT, Integer.toString(gone.size()));
                return true;
            }
            // 端口上没线：落到射线剪中段
        }
        return cutRay(sl, player, pos, hitLoc);
    }

    /**
     * 射线剪中段（TK-007 §3.4"射线与线缆胶囊相交，半径 0.1 格"）：眼睛 → 命中点这段射线（世界坐标）
     * 与点击方块周围 ±2 格内操作台的线缆求交，剪最近的一条。A3：每条线测两条折线——背面实际走线与正面接线示意（§3.10）。
     */
    public static boolean cutRay(ServerLevel sl, ServerPlayer player, BlockPos around, @Nullable Vec3 hitLoc) {
        double[] eye = ConsoleActServer.playerEyeWorld(player);
        if (eye == null) return false;
        double[] end = hitLoc == null ? null
                : ConsoleActServer.blockPointWorld(sl, around, new double[]{hitLoc.x - around.getX(), hitLoc.y - around.getY(), hitLoc.z - around.getZ()});
        if (end == null) {
            Vec3 look = player.getViewVector(1f);
            end = new double[]{eye[0] + look.x * MAX_REACH, eye[1] + look.y * MAX_REACH, eye[2] + look.z * MAX_REACH};
        }
        double dx = end[0] - eye[0], dy = end[1] - eye[1], dz = end[2] - eye[2];
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6) return false;
        dx /= len;
        dy /= len;
        dz /= len;
        double tMax = Math.min(len + ConsoleCablePath.CUT_RADIUS, MAX_REACH);
        ConsoleCoreBlockEntity bestCore = null;
        ConsoleCable bestCable = null;
        double bestT = Double.NaN;
        for (ConsoleCoreBlockEntity core : coresAround(sl, around)) {
            java.util.List<double[]> fronts = ConsoleCableGeometry.fronts(sl, core);
            java.util.List<int[]> solids = ConsoleCableGeometry.solids(core);
            for (ConsoleCable c : core.graph().cables()) {
                // A3：背面实际走线 + 正面接线示意都算命中（手持剪线钳 = 接线模式，正面示意可见）
                double t = hitWorld(sl, core, ConsoleCableGeometry.points(sl, core, c, fronts, solids), eye, dx, dy, dz, tMax);
                double tg = hitWorld(sl, core, ConsoleCableGeometry.ghostPoints(sl, core, c), eye, dx, dy, dz, tMax);
                if (Double.isNaN(t) || (!Double.isNaN(tg) && tg < t)) t = tg;
                if (!Double.isNaN(t) && (Double.isNaN(bestT) || t < bestT)) {
                    bestT = t;
                    bestCore = core;
                    bestCable = c;
                }
            }
        }
        if (bestCable == null) return false;
        if (bestCore.graph().remove(bestCable)) {
            ConsoleGraph.resetInput(bestCore, bestCable);
            bestCore.cablesChanged(sl);
            ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.CUT, "1");
        }
        return true;
    }

    /** 相对核心的折线换世界坐标后与射线求交；折线为 null / 换算失败 → NaN。 */
    private static double hitWorld(ServerLevel sl, ConsoleCoreBlockEntity core, @Nullable double[] pts, double[] eye,
                                   double dx, double dy, double dz, double tMax) {
        if (pts == null) return Double.NaN;
        double[] world = new double[pts.length];
        for (int i = 0; i < pts.length; i += 3) {
            double[] w = ConsoleActServer.blockPointWorld(sl, core.getBlockPos(), new double[]{pts[i], pts[i + 1], pts[i + 2]});
            if (w == null) return Double.NaN;
            world[i] = w[0];
            world[i + 1] = w[1];
            world[i + 2] = w[2];
        }
        return ConsoleCablePath.rayHit(world, eye[0], eye[1], eye[2], dx, dy, dz, tMax);
    }

    /** 点击方块 ±{@link #CUT_SCAN} 格内的操作台核心（面板 → 其核心；核心 → 自己；只读已加载块）。 */
    static List<ConsoleCoreBlockEntity> coresAround(ServerLevel sl, BlockPos around) {
        Set<BlockPos> cores = new LinkedHashSet<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -CUT_SCAN; x <= CUT_SCAN; x++) {
            for (int y = -CUT_SCAN; y <= CUT_SCAN; y++) {
                for (int z = -CUT_SCAN; z <= CUT_SCAN; z++) {
                    m.set(around.getX() + x, around.getY() + y, around.getZ() + z);
                    ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, m);
                    if (panel != null) {
                        if (panel.corePos() != null) cores.add(panel.corePos());
                        continue;
                    }
                    if (ConsoleWorld.core(sl, m) != null) cores.add(m.immutable());
                }
            }
        }
        List<ConsoleCoreBlockEntity> out = new ArrayList<>();
        for (BlockPos c : cores) {
            ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, c);
            if (core != null) out.add(core);
        }
        return out;
    }

    // ------------------------------------------------------------------ 钩子（部件拆下 / 端子改类型）

    /** 部件被拆：它身上的线全删（TK-007 1.5 同规）。 */
    public static void onPartRemoved(ServerLevel sl, ConsolePanelBlockEntity panel, ConsolePart part) {
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, panel.corePos());
        if (core == null || core.graph().isEmpty()) return;
        ConsoleCableEnd owner = ConsoleCableEnd.part(core.getBlockPos(), panel.getBlockPos(), part.cell, "x");
        List<ConsoleCable> gone = core.graph().removeOwner(owner);
        if (gone.isEmpty()) return;
        for (ConsoleCable c : gone) ConsoleGraph.resetInput(core, c);
        core.cablesChanged(sl);
    }

    /** 接线端子改了信号类型：旧类型的线全部不再匹配，当场删（不等求值时 warnOnce）。 */
    public static void onPartRetyped(ServerLevel sl, ConsolePanelBlockEntity panel, ConsolePart part) {
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, panel.corePos());
        if (core == null || core.graph().isEmpty()) return;
        ConsoleCableEnd owner = ConsoleCableEnd.part(core.getBlockPos(), panel.getBlockPos(), part.cell, "x");
        List<ConsoleCable> gone = core.graph().removeIf(c -> {
            if (!c.touchesOwner(owner)) return false;
            ConsoleCableEnd mine = c.out().sameOwner(owner) ? c.out() : c.in();
            ConsolePort p = ConsolePartPorts.portOf(core.getBlockPos(), panel.getBlockPos(), part, mine.port());
            return p == null || p.type() != c.type();
        });
        if (gone.isEmpty()) return;
        for (ConsoleCable c : gone) ConsoleGraph.resetInput(core, c);
        core.cablesChanged(sl);
    }

    // ------------------------------------------------------------------ 距离（TK-004 链）

    /** 眼睛到点击方块中心 ≤ 6 格、到核心 ≤ 96 格；换算失败 = 超距。返回 CONNECTED(0) 或 RANGE。 */
    static int reach(ServerPlayer player, ServerLevel sl, BlockPos block, BlockPos core) {
        double[] eye = ConsoleActServer.playerEyeWorld(player);
        double[] b = ConsoleActServer.blockPointWorld(sl, block, new double[]{0.5, 0.5, 0.5});
        double[] c = ConsoleActServer.blockPointWorld(sl, core, new double[]{0.5, 0.5, 0.5});
        int d = ConsoleActRules.checkDistance(eye, b, true, c);
        return d == ConsoleActRules.OK ? ConsoleFeedbackPacket.CONNECTED : ConsoleFeedbackPacket.RANGE;
    }

    // ------------------------------------------------------------------ 清理

    public static void forget(UUID player) {
        PENDING.remove(player);
    }

    public static void clear() {
        PENDING.clear();
    }

    public static int pendingCount() {
        return PENDING.size();
    }
}
