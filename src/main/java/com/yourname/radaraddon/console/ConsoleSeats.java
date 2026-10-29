package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * 席位服务端（TK-007 §5）。席位表 {@code Seats} 只存在核心 BE（{@link ConsoleCoreBlockEntity#rawSeats()}，相对核心偏移）；
 * "谁坐着"不存档，靠乘坐实体实时查（椅子 ≤ 4 把，每次 ≤ 4 次方块大小的实体查询）。
 * <p>坐标（TK-004）：入席距离用 {@link ConsoleActServer#playerEyeWorld} 与椅子中心 pointToWorld 后的世界坐标；
 * 视角基准（yaw/pitch）在椅子局部算——椅子、面板、乘客同在一个坐标系（船上都是船坞），直接相减。
 * <p>给别的卡：{@link #anySeated}（D3b "在用"）、{@link #isSeatedAt}（天线页操作权）。
 */
public final class ConsoleSeats {

    /** 坐着时每隔多少 tick 复核核心与席位表（核心没了/椅子被移出表 → 下席）。 */
    static final int RECHECK_TICKS = 20;

    private ConsoleSeats() {}

    // ---------------------------------------------------------------- 查询（D3b / 天线页）

    /** 这台核心有没有人坐在席位上（活着、非旁观、正骑着本台登记的椅子）。 */
    public static boolean anySeated(@Nullable ServerLevel sl, @Nullable BlockPos corePos) {
        ConsoleCoreBlockEntity core = sl == null ? null : ConsoleWorld.core(sl, corePos);
        if (core == null) return false;
        ListTag seats = core.rawSeats();
        for (int i = 0; i < seats.size(); i++) {
            BlockPos seat = ConsoleSeatRules.seatAt(core.getBlockPos(), seats.getCompound(i));
            ServerPlayer p = seatedAt(sl, seat);
            if (p != null && core.getBlockPos().equals(seatEntityCore(p))) return true;
        }
        return false;
    }

    /** 坐在这把椅子上的玩家（不算死人/旁观者）。 */
    @Nullable
    public static ServerPlayer seatedAt(ServerLevel sl, BlockPos seat) {
        if (ConsoleWorld.stateIfLoaded(sl, seat) == null) return null;
        for (ConsoleSeatEntity e : seatEntities(sl, seat)) {
            for (Entity rider : e.getPassengers()) {
                if (rider instanceof ServerPlayer p && counts(p, e)) return p;
            }
        }
        return null;
    }

    public static boolean isSeatedAt(@Nullable ServerPlayer p, @Nullable BlockPos corePos) {
        return p != null && corePos != null && corePos.equals(seatEntityCore(p));
    }

    @Nullable
    private static BlockPos seatEntityCore(ServerPlayer p) {
        return p.getVehicle() instanceof ConsoleSeatEntity e && counts(p, e) ? e.corePos() : null;
    }

    private static boolean counts(ServerPlayer p, ConsoleSeatEntity e) {
        return ConsoleSeatRules.counts(p.isAlive(), p.isSpectator(), p.isRemoved() || e.isRemoved(), p.getVehicle() == e);
    }

    private static List<ConsoleSeatEntity> seatEntities(Level level, BlockPos seat) {
        return level.getEntitiesOfClass(ConsoleSeatEntity.class, new AABB(seat),
                e -> e.isAlive() && seat.equals(e.seatPos()));
    }

    // ---------------------------------------------------------------- 找面板 / 放置

    /** 椅子正前方朝着椅子的、已通电的面板（{@link ConsoleSeatRules#panelCandidates} 优先级）。 */
    @Nullable
    public static ConsolePanelBlockEntity panelFor(Level level, BlockPos seat, Direction facing) {
        for (int[] c : ConsoleSeatRules.panelCandidates(facing.getStepX(), facing.getStepZ())) {
            BlockPos p = seat.offset(c[0], c[1], c[2]);
            BlockState s = ConsoleWorld.stateIfLoaded(level, p);
            if (s == null || !(s.getBlock() instanceof ConsolePanelBlock b)) continue;
            Direction n = ConsolePanelBlock.normal(s);
            if (!ConsoleSeatRules.faces(b.kind(), n.getStepX(), n.getStepY(), n.getStepZ(),
                    facing.getStepX(), facing.getStepZ(), c[1])) continue;
            ConsolePanelBlockEntity pe = ConsoleWorld.panel(level, p);
            if (pe != null && pe.corePos() != null) return pe;
        }
        return null;
    }

    /**
     * 放置判定（双端；客户端只能判面板，满席由服务端判）。
     * @return {@link ConsoleSeatRules#SIT_OK} / {@code SIT_NO_PANEL} / {@code SIT_FULL}
     */
    public static int placeCode(Level level, BlockPos seat, Direction facing) {
        ConsolePanelBlockEntity panel = panelFor(level, seat, facing);
        if (panel == null) return ConsoleSeatRules.SIT_NO_PANEL;
        if (level.isClientSide) return ConsoleSeatRules.SIT_OK;
        ConsoleCoreBlockEntity core = ConsoleWorld.core(level, panel.corePos());
        if (core == null) return ConsoleSeatRules.SIT_NO_PANEL;
        BlockPos c = core.getBlockPos();
        ListTag seats = core.rawSeats();
        boolean known = ConsoleSeatRules.indexOf(seats, seat.getX() - c.getX(), seat.getY() - c.getY(), seat.getZ() - c.getZ()) >= 0;
        return known || seats.size() < ConsoleSeatRules.MAX_SEATS ? ConsoleSeatRules.SIT_OK : ConsoleSeatRules.SIT_FULL;
    }

    /** 椅子放下：登记到核心（满了放置早已被拒）。 */
    static void placed(ServerLevel sl, BlockPos seat, Direction facing) {
        ConsoleCoreBlockEntity core = coreFor(sl, seat, facing);
        if (core != null) register(core, seat);
    }

    /** 椅子被拆：从核心表删掉，坐着的人下席。核心找不到时由核心周期校验清掉。 */
    static void removed(ServerLevel sl, BlockPos seat, Direction facing) {
        for (ConsoleSeatEntity e : seatEntities(sl, seat)) {
            e.ejectPassengers();
            e.discard();
        }
        ConsoleCoreBlockEntity core = coreFor(sl, seat, facing);
        if (core != null) unregister(core, seat);
    }

    @Nullable
    private static ConsoleCoreBlockEntity coreFor(Level level, BlockPos seat, Direction facing) {
        ConsolePanelBlockEntity panel = panelFor(level, seat, facing);
        return panel == null ? null : ConsoleWorld.core(level, panel.corePos());
    }

    /** @return {@link ConsoleSeatRules#OK}/{@code DUP}/{@code FULL} */
    static int register(ConsoleCoreBlockEntity core, BlockPos seat) {
        BlockPos c = core.getBlockPos();
        int r = ConsoleSeatRules.add(core.rawSeats(), seat.getX() - c.getX(), seat.getY() - c.getY(), seat.getZ() - c.getZ());
        if (r == ConsoleSeatRules.OK) core.setChanged();
        return r;
    }

    static void unregister(ConsoleCoreBlockEntity core, BlockPos seat) {
        BlockPos c = core.getBlockPos();
        if (ConsoleSeatRules.remove(core.rawSeats(), seat.getX() - c.getX(), seat.getY() - c.getY(), seat.getZ() - c.getZ())) {
            core.setChanged();
        }
    }

    /** 核心周期校验（{@link ConsoleCoreBlockEntity#VALIDATE_TICKS}）：已加载且不再是椅子的条目删掉；未加载的留着。 */
    static void validate(ServerLevel sl, ConsoleCoreBlockEntity core) {
        ListTag seats = core.rawSeats();
        boolean changed = false;
        for (int i = seats.size() - 1; i >= 0; i--) {
            BlockPos seat = ConsoleSeatRules.seatAt(core.getBlockPos(), seats.getCompound(i));
            BlockState s = ConsoleWorld.stateIfLoaded(sl, seat);
            if (s != null && !(s.getBlock() instanceof ConsoleSeatBlock)) {
                seats.remove(i);
                changed = true;
            }
        }
        if (changed) core.setChanged();
    }

    // ---------------------------------------------------------------- 入席 / 下席

    /** 右键椅子入席。@return {@link ConsoleSeatRules} 的 SIT_* 码 */
    public static int sit(ServerLevel sl, BlockPos seat, BlockState state, ServerPlayer player) {
        if (!VsPhysics.isLiveLevel(sl)) return ConsoleSeatRules.SIT_DEAD;
        if (player.getVehicle() instanceof ConsoleSeatEntity e && seat.equals(e.seatPos())) return ConsoleSeatRules.SIT_OK;
        Direction facing = state.getValue(ConsoleSeatBlock.FACING);
        ConsolePanelBlockEntity panel = panelFor(sl, seat, facing);
        ConsoleCoreBlockEntity core = panel == null ? null : ConsoleWorld.core(sl, panel.corePos());
        if (core == null) return ConsoleSeatRules.SIT_NO_PANEL;
        if (!ConsoleAccess.mayOperate(player, core)) return ConsoleSeatRules.SIT_NOT_OWNER;

        // TK-004：两点都换成世界坐标再量；换算失败 → 拒绝，不拿船坞坐标凑距离
        double[] eye = ConsoleActServer.playerEyeWorld(player);
        double[] seatW = ConsoleSeatRules.seatCenterWorld(seat, abs -> ConsoleActServer.blockPointWorld(sl, seat,
                new double[]{abs[0] - seat.getX(), abs[1] - seat.getY(), abs[2] - seat.getZ()}));
        int code = ConsoleSeatRules.sitCode(player.isAlive(), player.isSpectator(), eye, seatW, ConsoleSeatRules.SIT_RANGE);
        if (code != ConsoleSeatRules.SIT_OK) return code;

        ServerPlayer other = seatedAt(sl, seat);
        if (other != null && other != player) return ConsoleSeatRules.SIT_TAKEN;
        if (register(core, seat) == ConsoleSeatRules.FULL) return ConsoleSeatRules.SIT_FULL;

        for (ConsoleSeatEntity stale : seatEntities(sl, seat)) {
            if (stale.getPassengers().isEmpty()) stale.discard();
        }
        ConsoleSeatEntity ent = ConsoleSeatContent.SEAT_ENTITY.create(sl);
        if (ent == null) return ConsoleSeatRules.SIT_TAKEN;
        float yaw = ConsoleSeatRules.baseYaw(facing.get2DDataValue());
        ent.moveTo(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, yaw, 0f);
        ent.bind(seat, core.getBlockPos());
        sl.addFreshEntity(ent);
        if (!player.startRiding(ent, true)) {
            ent.discard();
            return ConsoleSeatRules.SIT_TAKEN;
        }
        double[] eyeLocal = {seat.getX() + 0.5, seat.getY() + ConsoleSeatRules.EYE_Y, seat.getZ() + 0.5};
        double[] c = panel.frame().partCenterLocal(0, 0, ConsoleFaceFrame.CELLS, ConsoleFaceFrame.CELLS);
        BlockPos pp = panel.getBlockPos();
        double[] target = {pp.getX() + c[0], pp.getY() + c[1], pp.getZ() + c[2]};
        float pitch = ConsoleSeatRules.pitchTo(eyeLocal, target);
        ConsoleNetwork.sendTo(player, ConsoleSeatPacket.enter(core.getBlockPos(), seat, facing.get2DDataValue(), pitch));
        return ConsoleSeatRules.SIT_OK;
    }

    /** 实体 tick（服务端）：没人了 / 椅子没了 / 乘客死亡或旁观 / 核心没了或不再登记 → 下席并消失。 */
    static void tickSeat(ConsoleSeatEntity e) {
        if (!(e.level() instanceof ServerLevel sl)) return;
        BlockPos seat = e.seatPos();
        BlockState s = seat == null ? null : sl.getBlockState(seat);
        if (s == null || !(s.getBlock() instanceof ConsoleSeatBlock)) {
            e.ejectPassengers();
            e.discard();
            return;
        }
        if (e.getPassengers().isEmpty()) {
            if (++e.emptyTicks > 1) e.discard();
            return;
        }
        e.emptyTicks = 0;
        for (Entity rider : e.getPassengers()) {
            if (rider instanceof ServerPlayer p && !counts(p, e)) {
                p.stopRiding();
                return;
            }
        }
        if (e.tickCount % RECHECK_TICKS == 0) {
            ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, e.corePos());
            BlockPos c = core == null ? null : core.getBlockPos();
            boolean listed = core != null && ConsoleSeatRules.indexOf(core.rawSeats(),
                    seat.getX() - c.getX(), seat.getY() - c.getY(), seat.getZ() - c.getZ()) >= 0;
            if (!listed) {
                for (Entity rider : e.getPassengers()) {
                    if (rider instanceof ServerPlayer p) p.displayClientMessage(Component.translatable("console.err.no_core"), true);
                }
                e.ejectPassengers();
            }
        }
    }

    /** 下席（任何原因：Shift、死亡、旁观、断线、椅子/核心没了）：通知客户端恢复视角。 */
    static void dismounted(ServerPlayer p, ConsoleSeatEntity e) {
        BlockPos seat = e.seatPos(), core = e.corePos();
        if (seat == null || core == null) return;
        ConsoleNetwork.sendTo(p, ConsoleSeatPacket.exit(core, seat));
    }

    public static void feedback(ServerPlayer p, int code) {
        if (code == ConsoleSeatRules.SIT_OK || code == ConsoleSeatRules.SIT_DEAD) return;
        p.displayClientMessage(Component.translatable(ConsoleSeatRules.langKey(code)), true);
    }
}
