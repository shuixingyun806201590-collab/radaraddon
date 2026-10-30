package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 说明书按钮的服务端（PL-008 D6，包 1）：摆放模板 / 只接线 / 修复 / 设为完好布局。第一期只限创造模式；
 * 玩家眼睛到核心 ≤ {@link #MAX_DIST} 格（TK-004：两点都先换到世界坐标）；每人每 {@link #COOLDOWN_TICKS} tick 一次。
 * 结果走包 5 反馈（arg = {@code 方块,部件,线,跳过}）。静态状态：限速表；下线 {@link #forget}、停服 {@link #clear}。
 */
public final class ConsoleTemplateServer {

    /** 右键核心打开说明书后按按钮：可及距离 + 余量 */
    public static final double MAX_DIST = 8.0;
    public static final long COOLDOWN_TICKS = 10L;

    private static final Map<UUID, Long> LAST = new HashMap<>();

    private ConsoleTemplateServer() {}

    public static void handle(ConsoleTemplatePacket p, @Nullable ServerPlayer player) {
        if (p == null || player == null || !player.isAlive() || player.isSpectator()) return;
        if (!(player.level() instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl)) return;
        int gate = gate(sl, player, p.corePos());
        if (gate != ConsoleFeedbackPacket.CONNECTED) {
            if (gate >= 0) ConsoleNetwork.feedback(player, gate, "");
            return;
        }
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, p.corePos());
        ConsoleBuild.Result r;
        int ok;
        switch (p.op()) {
            case ConsoleTemplatePacket.OP_PLACE: {
                ConsoleTemplate t = ConsoleTemplates.get(p.templateId());
                if (t == null) {
                    ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.NO_TEMPLATE, p.templateId());
                    return;
                }
                r = ConsoleBuild.apply(sl, core, new ConsoleBuildWorld(sl, core), t.blueprint, ConsoleBuild.Mode.TEMPLATE);
                ok = ConsoleFeedbackPacket.BUILT;
                break;
            }
            case ConsoleTemplatePacket.OP_WIRE: {
                ConsoleTemplate t = ConsoleTemplates.get(p.templateId());
                if (t == null) {
                    ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.NO_TEMPLATE, p.templateId());
                    return;
                }
                r = ConsoleBuild.wire(sl, core, t.blueprint);
                ok = ConsoleFeedbackPacket.WIRED;
                break;
            }
            case ConsoleTemplatePacket.OP_REPAIR: {
                ConsoleBlueprint bp = ConsoleBlueprint.fromLayout(core.layout(), null);
                if (bp.isEmpty()) {
                    ConsoleNetwork.feedback(player, ConsoleFeedbackPacket.NO_LAYOUT, "");
                    return;
                }
                r = ConsoleBuild.apply(sl, core, new ConsoleBuildWorld(sl, core), bp, ConsoleBuild.Mode.REPAIR);
                ok = ConsoleFeedbackPacket.REPAIRED;
                break;
            }
            case ConsoleTemplatePacket.OP_SAVE: {
                boolean saved = core.saveLayoutNow(sl);
                ConsoleNetwork.feedback(player, saved ? ConsoleFeedbackPacket.LAYOUT_SAVED : ConsoleFeedbackPacket.NO_LAYOUT,
                        saved ? ConsoleLayoutItem.summary(core.layout()) : "");
                return;
            }
            default:
                return;
        }
        ConsoleNetwork.feedback(player, r.ok() ? ok : r.code(), r.arg());
    }

    /**
     * 共用门槛（说明书按钮 / 布局记录物品）：创造模式、核心存在、操作权、距离、限速。
     * @return {@code CONNECTED}(0) 通过；正数 = 反馈错误码；-1 = 限速（静默丢弃）
     */
    static int gate(ServerLevel sl, ServerPlayer player, BlockPos corePos) {
        if (!player.getAbilities().instabuild) return ConsoleFeedbackPacket.CREATIVE_ONLY;
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, corePos);
        if (core == null) return ConsoleFeedbackPacket.NO_CORE;
        if (!ConsoleAccess.mayOperate(player, core)) return ConsoleFeedbackPacket.NOT_OWNER;
        if (!near(sl, player, corePos)) return ConsoleFeedbackPacket.RANGE;
        return rate(sl, player) ? ConsoleFeedbackPacket.CONNECTED : -1;
    }

    /** 限速：距上次操作 ≥ {@link #COOLDOWN_TICKS} 才放行，并记下这次。 */
    static boolean rate(ServerLevel sl, ServerPlayer player) {
        long now = sl.getGameTime();
        Long last = LAST.get(player.getUUID());
        if (last != null && now - last < COOLDOWN_TICKS && now >= last) return false;
        LAST.put(player.getUUID(), now);
        return true;
    }

    static boolean near(ServerLevel sl, ServerPlayer player, BlockPos pos) {
        double[] eye = ConsoleActServer.playerEyeWorld(player);
        double[] c = ConsoleActServer.blockPointWorld(sl, pos, new double[]{0.5, 0.5, 0.5});
        if (eye == null || c == null) return false;
        double dx = eye[0] - c[0], dy = eye[1] - c[1], dz = eye[2] - c[2];
        return dx * dx + dy * dy + dz * dz <= MAX_DIST * MAX_DIST;
    }

    public static void forget(UUID player) {
        LAST.remove(player);
    }

    public static void clear() {
        LAST.clear();
    }
}
