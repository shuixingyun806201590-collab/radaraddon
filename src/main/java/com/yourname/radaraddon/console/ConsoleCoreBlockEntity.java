package com.yourname.radaraddon.console;

import com.yourname.radaraddon.radar.AntennaBindOps;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.RadarSetState;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 操作台核心 BE（TK-007 1.3/3.5/3.7）：唯一 tick 源。D1 负责成员（BFS 连通）、天线绑定（第五种控制台）、
 * 布局快照与掉落物携带数据；D2b 在这里持有线缆图 {@link ConsoleGraph} 并每 tick 全量求值（本 BE 即 {@link ConsoleGraphHost}）；
 * D3b：雷达机状态 {@link RadarSetState}（存档键 {@code RadarSet}，含天线绑定）+ 扫描流程 {@link ConsoleRadar}，
 * 核心 IN 端口经 {@code RadarSetDriver} 驱动雷达机、OUT 端口读雷达机（{@link ConsoleRadarPorts}）；席位 {@code Seats}（D5，{@link ConsoleSeats} 读写）。
 */
public class ConsoleCoreBlockEntity extends BlockEntity implements ConsoleGraphHost {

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

    /** D2b：线缆图，只存在核心（不变量 1）。 */
    private final ConsoleGraph graph = new ConsoleGraph();
    /** 求值期间的面板缓存（每 tick 清） */
    private final Map<BlockPos, ConsolePanelBlockEntity> panelCache = new HashMap<>();
    /** D3b：雷达机状态（全关起步，不变量 2）；天线绑定也在这里（键 AntX/AntY/AntZ/AntEx）。 */
    private RadarSetState radarSet = ConsoleRadarPorts.offState();
    /** D3b：扫描缓存与 tick 流程（服务端；客户端只用它按包 7 镜像转碟）。 */
    private final ConsoleRadar radar = new ConsoleRadar(this);
    /** 上一 tick 末的雷达机实况（核心 OUT 端口读，§3.5） */
    private ConsoleRadarLive radarLive = ConsoleRadarLive.NONE;
    /** FC-1 火控席：绑定的火控雷达与 OUT 快照（不存档，读档后按同一规则重找） */
    final ConsoleFireControl fireControl = new ConsoleFireControl(this);
    private ConsoleFcLive fcLive = ConsoleFcLive.NONE;
    /** 上次发出的包 7（只发变化） */
    @Nullable
    private ConsoleRadarSyncPacket radarSent;
    /** D5：席位表 {@code [{DX,DY,DZ}]}（相对核心，≤ 4，{@link ConsoleSeats}）；谁坐着不存档。 */
    private ListTag seats = new ListTag();
    /** 最近一次完好布局（D6 修复/布局记录用），相对核心坐标。 */
    private CompoundTag layout = new CompoundTag();
    /** D6 摆放中：暂停推进快照 */
    private boolean layoutHeld;

    private int dirHash;
    private long dirBeatGt;
    /** 客户端：成员 + 线缆的渲染包围盒 */
    @Nullable
    private AABB renderBox;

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
        be.evaluateGraph(sl);
        be.radar.apply(sl, be.inputs());
        be.radar.tick(sl);
        be.fireControl.tick(sl, be.inputs());
        be.syncRadar(sl);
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
     * 成员变化钩子（TK-007 1.5）：端点落在 {@code removed} 面板上的线缆删除（{@code removed} 只含确定已不连通的方块，
     * 区块未加载的不在里面）。输出部件的 IN 端口写回默认值。
     */
    protected void onMembersChanged(ServerLevel sl, Set<BlockPos> removed, Set<BlockPos> added) {
        if (removed.isEmpty() || graph.isEmpty()) return;
        int before = graph.size();
        for (BlockPos p : removed) {
            List<ConsoleCable> gone = graph.removePanel(p.getX() - worldPosition.getX(),
                    p.getY() - worldPosition.getY(), p.getZ() - worldPosition.getZ());
            for (ConsoleCable c : gone) ConsoleGraph.resetInput(this, c);
        }
        if (graph.size() != before) setChanged();
    }

    // ---------------------------------------------------------------- 线缆图（D2b）

    public ConsoleGraph graph() {
        return graph;
    }

    public int cableCount() {
        return graph.size();
    }

    /** 最近一次求值的核心 IN 端口值（D3b 的 {@code RadarSetDriver.apply} 输入）。 */
    public ConsoleCoreInputs inputs() {
        return graph.inputs();
    }

    /** 线缆的 NBT 视图（布局快照 / 掉落物 / 调试）；每次新建副本。 */
    public ListTag rawCables() {
        return graph.toNbt();
    }

    /** 按 NBT 整体替换线缆（读档规则：坏线丢弃并 warnOnce）。 */
    public void setRawCables(@Nullable ListTag cables) {
        graph.load(cables, msg -> ConsoleLog.warnOnce("cable:" + msg.replaceAll("\\d+", ""), worldPosition, msg));
        setChanged();
    }

    /**
     * TK-007 §3.5 第 2 步：每 tick 全量求值。没有线缆也要求值一次（O(端口数)）：最后一根线拆掉后，
     * 核心 IN 端口要回到默认值并交给雷达机（拆线回默认 = 关）。
     */
    void evaluateGraph(ServerLevel sl) {
        panelCache.clear();
        int before = graph.version();
        graph.evaluate(this);
        panelCache.clear();
        if (graph.version() != before) {
            setChanged();
            ConsoleNetwork.coreChanged(this);
        }
    }

    /** 接线 / 剪线 / 删线之后：存盘、同步、推进布局快照。 */
    public void cablesChanged(ServerLevel sl) {
        setChanged();
        ConsoleNetwork.coreChanged(this);
        captureLayoutIfIntact(sl);
    }

    @Nullable
    private ConsolePanelBlockEntity panelAt(ConsoleCableEnd end) {
        BlockPos p = end.pos(worldPosition);
        ConsolePanelBlockEntity panel = panelCache.get(p);
        if (panel == null && level != null) {
            panel = ConsoleWorld.panel(level, p);
            if (panel != null) panelCache.put(p, panel);
        }
        return panel != null && worldPosition.equals(panel.corePos()) ? panel : null;
    }

    @Override
    public boolean unloaded(ConsoleCableEnd end) {
        return level != null && ConsolePortLookup.unloaded(level, worldPosition, end);
    }

    @Override
    @Nullable
    public ConsolePort partPort(ConsoleCableEnd end) {
        ConsolePanelBlockEntity panel = panelAt(end);
        if (panel == null) return null;
        ConsolePart part = panel.parts().anchored(end.code());
        return part == null ? null : ConsolePartPorts.portOf(worldPosition, panel.getBlockPos(), part, end.port());
    }

    @Override
    public double readPart(ConsoleCableEnd end, ConsolePort port) {
        ConsolePanelBlockEntity panel = panelAt(end);
        ConsolePart part = panel == null ? null : panel.parts().anchored(end.code());
        if (part == null) return 0;
        return port.type() == ConsoleSignal.T ? (double) part.type.readHandle(part.state, port.id())
                : part.type.read(part.state, port.id());
    }

    @Override
    public void writePart(ConsoleCableEnd end, ConsolePort port, double value) {
        ConsolePanelBlockEntity panel = panelAt(end);
        ConsolePart part = panel == null ? null : panel.parts().anchored(end.code());
        if (part == null) return;
        boolean changed = port.type() == ConsoleSignal.T ? part.type.setHandle(part.state, port.id(), (long) value)
                : part.type.setInput(part.state, port.id(), (float) value);
        if (changed) {
            panel.markPartDirty(part.cell);
            panel.setChanged();
        }
    }

    /** D3b：核心 OUT ← 上一 tick 末的雷达机状态与实况（V = 画面种类常量）。 */
    @Override
    public double coreOut(ConsoleCorePorts.Spec spec) {
        if (spec != null && ConsoleFireControlPorts.isFcPort(spec.id())) {
            return ConsoleFireControlPorts.out(spec, fcLive, level != null ? level.getGameTime() : 0L);
        }
        return ConsoleRadarPorts.out(spec, radarSet, radarLive, level != null ? level.getGameTime() : 0L);
    }

    @Override
    public void dropped(ConsoleCable cable, String why) {
        ConsoleLog.warnOnce("cable_drop:" + why, worldPosition, "cable " + cable + " dropped: " + why);
    }

    // ---------------------------------------------------------------- 布局快照

    /**
     * "最近一次完好布局"（PL-008 第 7 段 D0 三问①）：只在台子不缺快照里任何方块（含席位椅，D6）时前进；
     * 被拆/被炸缺了块就停在缺块前那一版，留给 D6 修复。部件或线缆改动后由 D2a/D2b/D6 调本方法；D6 摆放期间暂停（{@link #holdLayout}）。
     * 键：{@code Layout{V(i), Facing(b), Time(l), Blocks[{DX,DY,DZ(i), S(blockstate), Parts(list 可缺)}], Cables(list), Seats[{DX,DY,DZ(i), F(b)}](可缺，D6)}}。
     */
    public boolean captureLayoutIfIntact(ServerLevel sl) {
        if (!complete || conflict || layoutHeld) return false;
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
        ListTag oldSeats = layout.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < oldSeats.size(); i++) {
            BlockPos p = ConsoleSeatRules.seatAt(worldPosition, oldSeats.getCompound(i));
            if (ConsoleWorld.stateIfLoaded(sl, p) == null || ConsoleWorld.seatFacing(sl, p) == null) return false;
        }
        CompoundTag next = buildLayout(sl);
        if (next == null) return false;
        if (next.getList("Blocks", Tag.TAG_COMPOUND).equals(old)
                && next.getList("Cables", Tag.TAG_COMPOUND).equals(layout.getList("Cables", Tag.TAG_COMPOUND))
                && next.getList("Seats", Tag.TAG_COMPOUND).equals(oldSeats)) {
            return false;
        }
        layout = next;
        setChanged();
        return true;
    }

    /**
     * 当前整台布局（不管完好与否；"布局记录"物品存的就是它，D6）。成员里有未加载区块 → null。
     * 席位椅只记已登记且确实是椅子的（相对核心 + 朝向）。
     */
    @Nullable
    public CompoundTag buildLayout(ServerLevel sl) {
        ListTag blocks = new ListTag();
        for (BlockPos p : members) {
            BlockState s = ConsoleWorld.stateIfLoaded(sl, p);
            if (s == null) return null;
            CompoundTag b = new CompoundTag();
            b.putInt("DX", p.getX() - worldPosition.getX());
            b.putInt("DY", p.getY() - worldPosition.getY());
            b.putInt("DZ", p.getZ() - worldPosition.getZ());
            b.put("S", NbtUtils.writeBlockState(s));
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, p);
            if (panel != null && !panel.rawParts().isEmpty()) b.put("Parts", panel.rawParts().copy());
            blocks.add(b);
        }
        ListTag seatList = new ListTag();
        for (int i = 0; i < seats.size(); i++) {
            CompoundTag e = seats.getCompound(i);
            BlockPos p = ConsoleSeatRules.seatAt(worldPosition, e);
            Direction f = ConsoleWorld.seatFacing(sl, p);
            if (f != null) seatList.add(ConsoleBlueprint.seatTag(e.getInt("DX"), e.getInt("DY"), e.getInt("DZ"), f));
        }
        CompoundTag next = new CompoundTag();
        next.putInt("V", LAYOUT_VERSION);
        next.putByte("Facing", (byte) coreFacing().get2DDataValue());
        next.putLong("Time", sl.getGameTime());
        next.put("Blocks", blocks);
        next.put("Cables", graph.toNbt());
        if (!seatList.isEmpty()) next.put("Seats", seatList);
        return next;
    }

    /**
     * D6 说明书"设为完好布局"：玩家有意拆掉面板 / 椅子后，快照会一直停在旧版（修复会把它们补回来）；
     * 用这个把当前台子直接定为新的完好布局。成员有未加载区块或连到别的核心 → false。
     */
    public boolean saveLayoutNow(ServerLevel sl) {
        if (!complete || conflict) return false;
        CompoundTag next = buildLayout(sl);
        if (next == null) return false;
        layout = next;
        setChanged();
        return true;
    }

    /** D6：按图纸摆放期间暂停推进快照，摆完再统一推进（不会停在只摆了一半的版本上）。 */
    void holdLayout(boolean hold) {
        layoutHeld = hold;
    }

    /** 核心朝向（水平；端口座面 0 = 它）。 */
    public Direction coreFacing() {
        Direction d = getBlockState().getValue(ConsoleCoreBlock.FACING);
        return d == null || !d.getAxis().isHorizontal() ? Direction.NORTH : d;
    }

    /** 快照副本（空 = 还没有完好布局）。 */
    public CompoundTag layout() {
        return layout.copy();
    }

    // ---------------------------------------------------------------- 雷达机（D3b） / 席位（D5）

    /** 雷达机状态（活对象，服务端主线程改）。 */
    public RadarSetState radarSet() {
        return radarSet;
    }

    /** 雷达机（扫描缓存、setter；{@code RadarSetHost}，键 = 核心坐标）。 */
    public ConsoleRadar radar() {
        return radar;
    }

    public ConsoleRadarLive radarLive() {
        return radarLive;
    }

    public ConsoleFcLive fcLive() {
        return fcLive;
    }

    void setFcLive(ConsoleFcLive live) {
        fcLive = live == null ? ConsoleFcLive.NONE : live;
    }

    public ConsoleFireControl fireControl() {
        return fireControl;
    }

    void setRadarLive(ConsoleRadarLive live) {
        radarLive = live == null ? ConsoleRadarLive.NONE : live;
    }

    /** 客户端收到包 7：镜像开关与扫描模式（只给客户端转碟用；客户端不求值、不扫描）。 */
    public void clientMirror(ConsoleRadarSyncPacket p) {
        if (level == null || !level.isClientSide || p == null) return;
        radarSet.powered = p.has(ConsoleRadarSyncPacket.F_ACTIVE);
        radarSet.warmingUp = p.has(ConsoleRadarSyncPacket.F_WARM);
        radarSet.coolingDown = p.has(ConsoleRadarSyncPacket.F_COOL);
        radarSet.tws = p.has(ConsoleRadarSyncPacket.F_TWS);
        radarSet.sectorCtr = p.sectorCtr();
        radarSet.setSectorHalf(p.sectorHalf());
        // FC-5：核心自带火控锁定中 → 客户端碟盯目标方位（同跟踪雷达方块 clientMirrorLock；包只在变化时来，40 tick 没续就放）
        if ((p.fcFlags() & ConsoleRadarSyncPacket.FC_OWN_LOCK) != 0) {
            clientStareAz = p.fcAz();
            clientStareUntil = level.getGameTime() + 40L;
        } else {
            clientStareUntil = Long.MIN_VALUE;
        }
    }

    private float clientStareAz;
    private long clientStareUntil = Long.MIN_VALUE;

    /** 客户端：自带火控锁定中（包 7 {@code FC_OWN_LOCK} 40 tick 内续过）→ 碟该盯的世界方位，否则 NaN（{@link ConsoleFcStare}）。 */
    public float clientStareAz(long gameTime) {
        return gameTime <= clientStareUntil ? clientStareAz : Float.NaN;
    }

    /** 包 7：CRT 回退用的显示状态，变了才发（≤ 1 包/tick/台）。 */
    private void syncRadar(ServerLevel sl) {
        ConsoleRadarSyncPacket p = ConsoleRadarSyncPacket.of(this);
        if (p.equals(radarSent)) return;
        radarSent = p;
        ConsoleNetwork.radarChanged(this, p);
    }

    /** {@code SensorIdlePower} 闲置关机。 */
    public void idleSleep() {
        radar.idleSleep();
    }

    /** {@code SensorIdlePower.wake}（墙屏 / CRT 观众）：电源端口接着且为开才开机。 */
    public void wake() {
        radar.wake();
        fireControl.wake(inputs());
    }

    /** 拆除或区块卸载：自带跟踪雷达脱锁、注销（它不在区块里，不会自己收到 setRemoved）。 */
    @Override
    public void setRemoved() {
        if (level != null && !level.isClientSide) fireControl.dispose();
        super.setRemoved();
    }

    /** 席位表（{@link ConsoleSeats} 读写；D2b 把它加进包 3 时注意这是活对象）。 */
    public ListTag rawSeats() {
        return seats;
    }

    // ---------------------------------------------------------------- 天线（AntennaBindOps.Kind.CONSOLE）

    @Nullable
    public BlockPos getBoundAntennaPos() {
        return radarSet.boundAnt;
    }

    public boolean isAntennaExclusive() {
        return radarSet.antennaExclusive && radarSet.boundAnt != null;
    }

    public void setAntennaBind(@Nullable BlockPos dish, boolean exclusive) {
        radarSet.boundAnt = dish == null ? null : dish.immutable();
        radarSet.antennaExclusive = dish != null && exclusive;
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

    /** 核心方块真的被拆（不是区块卸载）：面板全部"未通电"，释放天线。线缆留在图里随掉落物走（PL-008 第 7 段 D0 三问③）。 */
    void onBroken(ServerLevel sl) {
        for (BlockPos p : members) {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(sl, p);
            if (panel != null) panel.clearCoreIf(worldPosition);
        }
        radar.onBroken(sl);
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
        if (graph.isEmpty() && layout.isEmpty()) return null;
        CompoundTag t = new CompoundTag();
        if (!graph.isEmpty()) t.put("Cables", graph.toNbt());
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
        if (!graph.isEmpty()) tag.put("Cables", graph.toNbt());
        radarSet.save(tag);
        if (!seats.isEmpty()) tag.put("Seats", seats.copy());
        if (!layout.isEmpty()) tag.put("Layout", layout.copy());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        Set<BlockPos> m = new LinkedHashSet<>();
        for (long l : tag.getLongArray("Members")) m.add(BlockPos.of(l));
        members = m;
        graph.load(tag.getList("Cables", Tag.TAG_COMPOUND),
                msg -> ConsoleLog.warnOnce("cable:" + msg.replaceAll("\\d+", ""), worldPosition, msg));
        RadarSetState rs = ConsoleRadarPorts.offState();
        rs.load(tag, ConsoleRadar::clampIff, ConsoleRadar::sanitizeCallsign);
        radarSet = rs;
        seats = tag.getList("Seats", Tag.TAG_COMPOUND).copy();
        layout = tag.getCompound("Layout").copy();
        membersDirty = true;
        renderBox = null;
    }

    /** 客户端收到 {@link ConsoleCoreSyncPacket}。 */
    public void applySync(long[] packed, @Nullable List<ConsoleCable> cables) {
        Set<BlockPos> m = new LinkedHashSet<>();
        if (packed != null) for (long l : packed) m.add(BlockPos.of(l));
        members = m;
        graph.replaceAll(cables);
        renderBox = null;
    }

    /** 核心 BER 画全台线缆（TK-007 §3.10），包围盒要盖住全部成员。 */
    @Override
    public AABB getRenderBoundingBox() {
        AABB box = renderBox;
        if (box == null) {
            box = new AABB(worldPosition);
            for (BlockPos p : members) box = box.minmax(new AABB(p));
            box = box.inflate(1.0);
            renderBox = box;
        }
        return box;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return null;
    }
}
