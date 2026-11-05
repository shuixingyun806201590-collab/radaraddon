package com.yourname.radaraddon.console;

import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.radar.AntennaBindOps;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

/**
 * PL-008 FC-4 天线部件（{@code ant_panel}）的服务端：给火控席绑定的那台火控雷达选碟、绑碟——等于原火控界面 ANT 页的
 * ID / SET（SHR 共享 / EXC 独占）/ CLR，A射B导里"A 船火控远程绑 B 船分享的碟"在操作台上就靠它。
 * <ul>
 *   <li>候选：火控 10 km 内、已加载、IFF 规则放行（同船 / 地面近距 / 双方同非零码）、没被别的控制台独占的碟；
 *       本船在前、再按距离，最多 {@link #MAX} 个；选择钮档位 = 序号。</li>
 *   <li>按钮：须坐在本台席位上；SHR / EXC 走 {@link AntennaBindOps#applyByCallsign}，CLR 走 {@link AntennaBindOps#apply}（UNBIND），
 *       席位已核过，所以用 {@link AntennaBindOps#withConsoleGrant} 让原"在操作这台控制台"判定放行（地面火控原规则只认开着界面）。</li>
 *   <li>显示：名牌窗 = 所选碟呼号（或结果码），BOUND 灯 = 火控已绑碟，REMOTE 灯 = 绑的是别船 / 96 格外的碟（原界面 RF REMOTE）。</li>
 * </ul>
 * 绑定状态是火控雷达自己的（NBT 照旧），部件只显示与发命令，不存绑定。
 */
public final class ConsoleAntPanel {

    public static final int MAX = ConsoleAntMsg.MAX_CHOICES;
    /** 显示刷新间隔（tick），由火控席 tick 驱动 */
    public static final long REFRESH_TICKS = 20L;
    public static final int BTN_SHR = ConsoleAntMsg.BTN_SHR, BTN_EXC = ConsoleAntMsg.BTN_EXC, BTN_CLR = ConsoleAntMsg.BTN_CLR;

    private ConsoleAntPanel() {}

    // ---------------------------------------------------------------- 纯逻辑（测试直接调）

    /** 本船在前，再按距离、呼号；最多 {@link #MAX} 个。 */
    public static List<ConsoleAntChoice> rank(List<ConsoleAntChoice> in) {
        List<ConsoleAntChoice> out = new ArrayList<>(in);
        out.sort(Comparator.comparing((ConsoleAntChoice c) -> !c.own()).thenComparingDouble(ConsoleAntChoice::dist)
                .thenComparing(ConsoleAntChoice::callsign));
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }

    /** 能进候选：已加载、IFF 放行、没被别人独占、在远程绑定距离内。 */
    public static boolean eligible(boolean present, boolean iffOk, boolean exclusiveOther, double dist) {
        return present && iffOk && !exclusiveOther && dist <= AntennaIndex.REMOTE_RANGE;
    }

    /** 选择钮档位对应的候选；越界 → null。 */
    @Nullable
    public static ConsoleAntChoice selected(List<ConsoleAntChoice> list, int pos) {
        return pos >= 0 && pos < list.size() ? list.get(pos) : null;
    }

    /** 把候选与绑定状态写进部件状态（Name / Count / Bound / Remote）；返回是否有变化。 */
    public static boolean writeDisplay(CompoundTag s, List<ConsoleAntChoice> list, String bound, boolean remote) {
        int pos = s.getByte("Pos");
        ConsoleAntChoice sel = selected(list, pos);
        String name = sel == null ? "" : sel.callsign();
        byte count = (byte) Math.min(MAX, list.size());
        String b = bound == null ? "" : bound;
        boolean changed = !name.equals(s.getString("Name")) || count != s.getByte("Count")
                || !b.equals(s.getString("Bound")) || remote != s.getBoolean("Remote");
        s.putString("Name", name);
        s.putByte("Count", count);
        s.putString("Bound", b);
        s.putBoolean("Remote", remote);
        return changed;
    }

    // ---------------------------------------------------------------- 世界

    /** 玩家对天线部件的动作已写进状态后调用（{@link ConsoleActServer}）。 */
    public static void onAct(ServerLevel sl, ConsolePanelBlockEntity panel, ConsolePart part, ServerPlayer player, int action) {
        CompoundTag s = part.state;
        BlockPos corePos = panel.corePos();
        BlockEntity cbe = corePos == null ? null : ExistingBlockEntities.get(sl, corePos);
        BlockPos fcr = cbe instanceof ConsoleCoreBlockEntity core && core.fireControl() != null ? core.fireControl().fcrPos() : null;
        if (action == ConsoleAct.KNOB_TO) s.putByte("Msg", (byte) ConsoleAntMsg.NONE);
        if (fcr == null) {
            s.putByte("Msg", (byte) ConsoleAntMsg.NO_FCR);
            writeDisplay(s, List.of(), "", false);
        } else {
            if (action == ConsoleAct.PRESS) s.putByte("Msg", (byte) press(sl, player, corePos, fcr, s));
            refresh(sl, s, fcr);
        }
        panel.markPartDirty(part.cell);
        panel.setChanged();
    }

    private static int press(ServerLevel sl, ServerPlayer player, BlockPos corePos, BlockPos fcr, CompoundTag s) {
        // 不要求坐着（10-30 用户）：能点到面板（ConsoleActServer 已核过够得着）就算在操作本台
        int btn = s.getByte("Btn");
        AntennaBindOps.Result r;
        if (btn == BTN_CLR) {
            r = AntennaBindOps.withConsoleGrant(fcr, () -> AntennaBindOps.apply(player, fcr, null, AntennaBindOps.Mode.UNBIND));
        } else if (btn == BTN_SHR || btn == BTN_EXC) {
            ConsoleAntChoice sel = selected(choices(sl, fcr), s.getByte("Pos"));
            if (sel == null) return ConsoleAntMsg.NOT_FOUND;
            AntennaBindOps.Mode mode = btn == BTN_EXC ? AntennaBindOps.Mode.EXCL : AntennaBindOps.Mode.SHARE;
            r = AntennaBindOps.withConsoleGrant(fcr, () -> AntennaBindOps.applyByCallsign(player, fcr, sel.callsign(), mode));
        } else {
            return ConsoleAntMsg.NONE;
        }
        return r == null ? ConsoleAntMsg.NONE : r.id;
    }

    /** 刷新一个天线部件的显示；返回是否有变化。 */
    public static boolean refresh(ServerLevel sl, CompoundTag s, BlockPos fcr) {
        BlockEntity be = ExistingBlockEntities.get(sl, fcr);
        // FC-5：火控 = 核心自己时，天线就是核心绑的那面
        BlockPos bound = be instanceof ConsoleCoreBlockEntity c ? c.getBoundAntennaPos()
                : be instanceof TrackingRadarBlockEntity t ? t.getBoundAntennaPos() : null;
        String boundName = "";
        boolean remote = false;
        if (bound != null) {
            for (AntennaIndex.Entry e : AntennaIndex.entries(sl)) {
                if (e.pos().equals(bound)) {
                    boundName = e.callsign();
                    break;
                }
            }
            if (boundName.isEmpty()) boundName = "?";
            remote = !sameSide(sl, fcr, bound);
        }
        return writeDisplay(s, choices(sl, fcr), boundName, remote);
    }

    /** 火控席 tick 每 {@link #REFRESH_TICKS} 调一次：本台所有天线部件跟着火控绑定状态走。 */
    public static void refreshAll(ServerLevel sl, ConsoleCoreBlockEntity core, @Nullable BlockPos fcr) {
        for (BlockPos p : core.members()) {
            if (!(ExistingBlockEntities.get(sl, p) instanceof ConsolePanelBlockEntity panel)) continue;
            for (ConsolePart part : panel.parts().list()) {
                if (part.type != ConsolePartTypes.ANT_PANEL) continue;
                boolean changed = fcr == null ? writeDisplay(part.state, List.of(), "", false) : refresh(sl, part.state, fcr);
                // 没绑到火控时名牌窗常显 NO FCR（不用先按钮才知道）；绑上后清掉
                int want = fcr == null ? ConsoleAntMsg.NO_FCR : (part.state.getByte("Msg") == ConsoleAntMsg.NO_FCR ? ConsoleAntMsg.NONE : part.state.getByte("Msg"));
                if (part.state.getByte("Msg") != want) {
                    part.state.putByte("Msg", (byte) want);
                    changed = true;
                }
                if (changed) {
                    panel.markPartDirty(part.cell);
                    panel.setChanged();
                }
            }
        }
    }

    /** 这块 ANT 部件的 ANT CTL（IN ctl）：没有这个键（旧存档）= 控制。 */
    public static boolean dishControl(CompoundTag s) {
        return !s.contains("Ctl") || s.getBoolean("Ctl");
    }

    /**
     * 火控席是否完全控制天线（PL-008 FC-6）：本台任一 ANT 部件的 ANT CTL 拨下 = 放开；没有 ANT 部件 / 都没接线 = 控制（原跟踪雷达行为）。
     * 每 tick 调：只查已加载的面板方块实体。
     */
    public static boolean dishControl(ServerLevel sl, ConsoleCoreBlockEntity core) {
        for (BlockPos p : core.members()) {
            if (!(ExistingBlockEntities.get(sl, p) instanceof ConsolePanelBlockEntity panel)) continue;
            for (ConsolePart part : panel.parts().list()) {
                if (part.type == ConsolePartTypes.ANT_PANEL && !dishControl(part.state)) return false;
            }
        }
        return true;
    }

    /** 火控的候选碟（已排好、截 {@link #MAX}）。 */
    public static List<ConsoleAntChoice> choices(ServerLevel sl, BlockPos fcr) {
        List<ConsoleAntChoice> all = new ArrayList<>();
        for (AntennaIndex.Entry e : AntennaIndex.entries(sl)) {
            if (e.callsign() == null || e.callsign().isEmpty()) continue;
            double d = AntennaIndex.worldDist(sl, fcr, e.pos());
            if (d > AntennaIndex.REMOTE_RANGE) continue;
            RadarAntennaBlockEntity ant = AntennaIndex.getIfPresent(sl, e.pos());
            boolean exclOther = ant != null && ant.isExclusive() && !ant.isOwner(fcr);
            boolean remote = !AntennaIndex.inWorldRange(sl, fcr, e.pos());
            if (!eligible(ant != null, AntennaBindOps.iffAllows(sl, fcr, e.pos(), null, remote), exclOther, d)) continue;
            all.add(new ConsoleAntChoice(e.pos().immutable(), e.callsign(), sameSide(sl, fcr, e.pos()), d));
        }
        return rank(all);
    }

    /** 同船；或都在地面且 96 格内。 */
    private static boolean sameSide(ServerLevel sl, BlockPos a, BlockPos b) {
        long sa = ScanContext.ownShipId(sl, a), sb = ScanContext.ownShipId(sl, b);
        if (sa != 0L || sb != 0L) return sa == sb;
        return AntennaIndex.inWorldRange(sl, a, b);
    }
}
