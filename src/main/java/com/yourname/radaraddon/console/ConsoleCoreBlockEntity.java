package com.yourname.radaraddon.console;

import com.yourname.radaraddon.radar.AntennaBindOps;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;

/**
 * 操作台核心 BE（TK-007 1.3/3.7）：唯一 tick 源。D1 负责成员（BFS 连通）、天线绑定（第五种控制台）、
 * 布局快照与掉落物携带数据；线缆图 {@code Cables}（D2b）、雷达机 {@code RadarSet}（D3b）、
 * 席位 {@code Seats}（D5，{@link ConsoleSeats} 读写）；线缆与雷达机先原样往返，不解释内容。
 */
public class ConsoleCoreBlockEntity extends BlockEntity {

    /** 成员校验周期（参照 SensorDisplayBlockEntity）。 */
    public static final int VALIDATE_TICKS = 40;
    /** 布局快照格式版本。 */
    public static final int LAYOUT_VERSION = 1;
    /** 天线操作距离（TK-007 1.3："96 格内"）。 */
    public static final double OPERATE_RANGE = 96.0;

    private Set<BlockPos> members = new LinkedHashSet<>();
    private int panelCount;
    private int frameCount;
    /** 读档或成员变化后置位，下一 tick 重算（读档即"延迟 1 tick"）。 */
    private boolean membersDirty = true;
    private boolean complete;
    private boolean conflict;
    private boolean overflow;
    private long lastValidate = Long.MIN_VALUE;

    /** D2b：线缆表，属于核心。 */
    private ListTag cables = new ListTag();
    /** D3b：雷达机状态；D1 只用其中 AntX/AntY/AntZ/AntEx。 */
    private CompoundTag radarSet = new CompoundTag();
    /** D5：席位表 {@code [{DX,DY,DZ}]}（相对核心，≤ 4，{@link ConsoleSeats}）；谁坐着不存档。 */
    private ListTag seats = new ListTag();
    /** 最近一次完好布局（D6 修复/布局记录用），相对核心坐标。 */
    private CompoundTag layout = new CompoundTag();

    private int dirHash;
    private long dirBeatGt;

    public ConsoleCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ConsoleContent.CORE_ENTITY, pos, state);
    }

    // ---------------------------------------------------------------- 成员

    /** 成员方块（面板 + 框架），只读。区块未加载的旧成员保留，直到能判定。 */
    public Set<BlockPos> members() {
        return Collections.unmodifiableSet(members);
    }

    public int panelCount() {
        return panelCount;
    }

    public int frameCount() {
        return frameCount;
    }

    /** 上次重算没碰到未加载区块。 */
    public boolean membersComplete() {
        return complete;
    }

    /** 连到了另一个核心（只可能来自绕过放置判定的方式，如指令/结构/组装）。 */
    public boolean conflicted() {
        return conflict;
    }

    public boolean overflowed() {
        return overflow;
    }

    public boolean membersDirty() {
        return membersDirty;
    }

    public void markMembersDirty() {
        membersDirty = true;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ConsoleCoreBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl)) return;
        long gt = sl.getGameTime();
        if (be.membersDirty || gt - be.lastValidate >= VALIDATE_TICKS) be.recomputeMembers(sl);
        boolean beat = gt - be.dirBeatGt >= 40L;
        if (beat) be.dirBeatGt = gt;
        be.dirHash = AntennaBindOps.syncDirectoryToViewers(sl, pos, AntennaBindOps.Kind.CONSOLE, be.dirHash, beat);
    }

    void recomputeMembers(ServerLevel sl) {
        membersDirty = false;
        lastValidate = sl.getGameTime();
        Function<BlockPos, ConsoleNodeKind> probe = ConsoleWorld.probe(sl);
        ConsoleScan scan = ConsoleMembers.collect(worldPosition, probe);
        boolean yield = false;
        for (BlockPos o : scan.otherCores()) {
            if (o.asLong() < worldPosition.asLong()) yield = true;
        }
        if (!scan.otherCores().isEmpty()) {
            ConsoleLog.warnOnce("two_cores", worldPosition,
                    "connected to another core " + scan.otherCores().get(0).toShortString()
                            + (yield ? "; yielding members" : "; keeping members"));
        }
        if (scan.overflow()) {
            ConsoleLog.warnOnce("limit", worldPosition, "over panel/frame/depth limit; extra blocks are not members");
        }
        Set<BlockPos> next = new LinkedHashSet<>();
        int kept = 0;
        if (!yield) {
            next.addAll(scan.members());
            // 区块没加载 ≠ 已拆：旧成员留着（线缆不能因此被删）。
            for (BlockPos old : members) {
                if (!next.contains(old) && probe.apply(old) == ConsoleNodeKind.UNLOADED) {
                    next.add(old);
                    kept++;
                }
            }
        }
        Set<BlockPos> removed = new LinkedHashSet<>(members);
        removed.removeAll(next);
        Set<BlockPos> added = new LinkedHashSet<>(next);
        added.removeAll(members);
        for (BlockPos p : removed) {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, p);
            if (panel != null) panel.clearCoreIf(worldPosition);
        }
        for (BlockPos p : next) {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, p);
            if (panel != null) panel.setCorePos(worldPosition);
        }
        complete = scan.complete();
        conflict = !scan.otherCores().isEmpty();
        overflow = scan.overflow();
        int panels = yield ? 0 : scan.panels();
        int frames = yield ? 0 : scan.frames();
        boolean changed = !removed.isEmpty() || !added.isEmpty() || panels != panelCount || frames != frameCount;
        if (kept > 0 && complete) complete = false;
        if (changed) {
            members = next;
            panelCount = panels;
            frameCount = frames;
            setChanged();
            onMembersChanged(sl, removed, added);
            ConsoleNetwork.coreChanged(this);
        }
        if (!yield && (changed || layout.isEmpty())) captureLayoutIfIntact(sl);
        ConsoleSeats.validate(sl, this);
    }

    /**
     * 成员变化钩子：D2b 在这里删端点落在 {@code removed} 面板上的线缆（TK-007 1.5）。
     * {@code removed} 只含确定已不连通的方块，区块未加载的不在里面。
     */
    protected void onMembersChanged(ServerLevel sl, Set<BlockPos> removed, Set<BlockPos> added) {
    }

    // ---------------------------------------------------------------- 布局快照

    /**
     * "最近一次完好布局"（PL-008 第 7 段 D0 三问①）：只在台子不缺快照里任何方块时前进；
     * 被拆/被炸缺了块就停在缺块前那一版，留给 D6 修复。部件或线缆改动后由 D2a/D2b/D6 调本方法。
     * 键：{@code Layout{V(i), Facing(b), Time(l), Blocks[{DX,DY,DZ(i), S(blockstate), Parts(list 可缺)}], Cables(list)}}。
     */
    public boolean captureLayoutIfIntact(ServerLevel sl) {
        if (!complete || conflict) return false;
        ListTag old = layout.getList("Blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < old.size(); i++) {
            CompoundTag b = old.getCompound(i);
            BlockPos p = worldPosition.offset(b.getInt("DX"), b.getInt("DY"), b.getInt("DZ"));
            if (!members.contains(p)) return false;
            BlockState now = ConsoleWorld.stateIfLoaded(sl, p);
            if (now == null || !NbtUtils.writeBlockState(now).getString("Name")
                    .equals(b.getCompound("S").getString("Name"))) {
                return false;
            }
        }
        ListTag blocks = new ListTag();
        for (BlockPos p : members) {
            BlockState s = ConsoleWorld.stateIfLoaded(sl, p);
            if (s == null) return false;
            CompoundTag b = new CompoundTag();
            b.putInt("DX", p.getX() - worldPosition.getX());
            b.putInt("DY", p.getY() - worldPosition.getY());
            b.putInt("DZ", p.getZ() - worldPosition.getZ());
            b.put("S", NbtUtils.writeBlockState(s));
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, p);
            if (panel != null && !panel.rawParts().isEmpty()) b.put("Parts", panel.rawParts().copy());
            blocks.add(b);
        }
        if (blocks.equals(old) && cables.equals(layout.getList("Cables", Tag.TAG_COMPOUND))) return false;
        CompoundTag next = new CompoundTag();
        next.putInt("V", LAYOUT_VERSION);
        next.putByte("Facing", (byte) getBlockState().getValue(ConsoleCoreBlock.FACING).get2DDataValue());
        next.putLong("Time", sl.getGameTime());
        next.put("Blocks", blocks);
        next.put("Cables", cables.copy());
        layout = next;
        setChanged();
        return true;
    }

    /** 快照副本（空 = 还没有完好布局）。 */
    public CompoundTag layout() {
        return layout.copy();
    }

    // ---------------------------------------------------------------- 线缆 / 雷达机 / 席位（D2b / D3b / D5 接管）

    public ListTag rawCables() {
        return cables;
    }

    public void setRawCables(ListTag cables) {
        this.cables = cables == null ? new ListTag() : cables;
        setChanged();
    }

    public int cableCount() {
        return cables.size();
    }

    public CompoundTag rawRadarSet() {
        return radarSet;
    }

    /** 席位表（{@link ConsoleSeats} 读写；D2b 把它加进包 3 时注意这是活对象）。 */
    public ListTag rawSeats() {
        return seats;
    }

    // ---------------------------------------------------------------- 天线（AntennaBindOps.Kind.CONSOLE）

    @Nullable
    public BlockPos getBoundAntennaPos() {
        if (!radarSet.contains("AntX", Tag.TAG_INT)) return null;
        return new BlockPos(radarSet.getInt("AntX"), radarSet.getInt("AntY"), radarSet.getInt("AntZ"));
    }

    public boolean isAntennaExclusive() {
        return radarSet.getBoolean("AntEx") && radarSet.contains("AntX", Tag.TAG_INT);
    }

    public void setAntennaBind(@Nullable BlockPos dish, boolean exclusive) {
        if (dish == null) {
            radarSet.remove("AntX");
            radarSet.remove("AntY");
            radarSet.remove("AntZ");
            radarSet.remove("AntEx");
        } else {
            radarSet.putInt("AntX", dish.getX());
            radarSet.putInt("AntY", dish.getY());
            radarSet.putInt("AntZ", dish.getZ());
            radarSet.putBoolean("AntEx", exclusive);
        }
        setChanged();
    }

    /**
     * 天线页操作权（TK-007 1.3）：96 格内（船上按世界坐标换算），同船与开着核心界面由
     * {@link AntennaBindOps#operatesConsole} 通用分支判；坐在本台席位上也算（D5）。
     */
    public static boolean mayOperateAntenna(ServerPlayer player, ConsoleCoreBlockEntity core) {
        if (player == null || core == null || core.level == null) return false;
        if (!player.isAlive() || player.isSpectator()) return false;
        if (ConsoleSeats.isSeatedAt(player, core.worldPosition)) return true;
        return ShipBlockAccess.isPlayerNear(player, core.level, core.worldPosition, OPERATE_RANGE);
    }

    // ---------------------------------------------------------------- 拆除 / 掉落

    /** 核心方块真的被拆（不是区块卸载）：面板全部"未通电"，释放天线。 */
    void onBroken(ServerLevel sl) {
        for (BlockPos p : members) {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, p);
            if (panel != null) panel.clearCoreIf(worldPosition);
        }
        BlockPos dish = getBoundAntennaPos();
        if (dish != null) AntennaIndex.releaseConsole(sl, dish, worldPosition);
    }

    /**
     * 掉落物携带的数据（PL-008 第 7 段 D0 三问③，类似潜影盒）：{@code Cables} 与 {@code Layout}。
     * 雷达机状态与天线绑定不带（TK-007 1.5：核心即雷达机，拆了状态丢失；天线已在拆除时释放）。
     * 什么都没有时返回 null，掉落物保持可堆叠。
     */
    @Nullable
    public CompoundTag carriedData() {
        if (cables.isEmpty() && layout.isEmpty()) return null;
        CompoundTag t = new CompoundTag();
        if (!cables.isEmpty()) t.put("Cables", cables.copy());
        if (!layout.isEmpty()) t.put("Layout", layout.copy());
        return t;
    }

    // ---------------------------------------------------------------- 存档 / 同步

    @Override
    public void onLoad() {
        super.onLoad();
        membersDirty = true;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        long[] packed = new long[members.size()];
        int i = 0;
        for (BlockPos p : members) packed[i++] = p.asLong();
        tag.putLongArray("Members", packed);
        if (!cables.isEmpty()) tag.put("Cables", cables.copy());
        if (!radarSet.isEmpty()) tag.put("RadarSet", radarSet.copy());
        if (!seats.isEmpty()) tag.put("Seats", seats.copy());
        if (!layout.isEmpty()) tag.put("Layout", layout.copy());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        Set<BlockPos> m = new LinkedHashSet<>();
        for (long l : tag.getLongArray("Members")) m.add(BlockPos.of(l));
        members = m;
        cables = tag.getList("Cables", Tag.TAG_COMPOUND).copy();
        radarSet = tag.getCompound("RadarSet").copy();
        seats = tag.getList("Seats", Tag.TAG_COMPOUND).copy();
        layout = tag.getCompound("Layout").copy();
        membersDirty = true;
    }

    /** 客户端收到 {@link ConsoleCoreSyncPacket}。 */
    public void applySync(long[] packed) {
        Set<BlockPos> m = new LinkedHashSet<>();
        if (packed != null) for (long l : packed) m.add(BlockPos.of(l));
        members = m;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return null;
    }
}
