package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.BitSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 面板 BE（TK-007 1.1/3.7）：持有 {@code CoreX/CoreY/CoreZ}（所属核心，缺省 = 未通电）与本面板的部件 {@code Parts}。
 * 没有 ticker（不变量 1）；成员关系由核心写入（D1），部件实例、租约、待同步格子由 D2a 的交互链维护。
 * {@link #getUpdatePacket()} 返回 null（不变量 7，船坞方块包发不出去），同步走 {@link ConsolePanelSyncPacket}。
 */
public class ConsolePanelBlockEntity extends BlockEntity {

    public static final String KEY_CORE_X = "CoreX";
    public static final String KEY_CORE_Y = "CoreY";
    public static final String KEY_CORE_Z = "CoreZ";
    public static final String KEY_PARTS = "Parts";

    @Nullable
    private BlockPos corePos;
    private final ConsolePanelParts parts = new ConsolePanelParts();
    /** 服务端瞬态：租约与待同步格子 */
    private final ConsolePartLease lease = new ConsolePartLease();
    private final BitSet dirty = new BitSet(ConsolePanelParts.MAX_PARTS);
    @Nullable
    private ConsoleFaceFrame frameCache;

    public ConsolePanelBlockEntity(BlockPos pos, BlockState state) {
        super(ConsoleContent.PANEL_ENTITY, pos, state);
    }

    // ---------------------------------------------------------------- 形态

    /** 面板面坐标系（随方块状态缓存）。 */
    public ConsoleFaceFrame frame() {
        ConsoleFaceFrame f = frameCache;
        if (f == null) {
            f = ConsolePanelBlock.frameOf(getBlockState());
            frameCache = f;
        }
        return f;
    }

    @Override
    @SuppressWarnings("deprecation")
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        frameCache = null;
    }

    // ---------------------------------------------------------------- 核心

    /** 所属核心；null = 未连到任何核心（部件全部"未通电"：灰显、不响应操作）。 */
    @Nullable
    public BlockPos corePos() {
        return corePos;
    }

    public boolean powered() {
        return corePos != null;
    }

    /** 只由核心成员重算与读档核对调用。 */
    void setCorePos(@Nullable BlockPos core) {
        BlockPos next = core == null ? null : core.immutable();
        if (java.util.Objects.equals(next, corePos)) return;
        corePos = next;
        setChanged();
        if (level instanceof ServerLevel) ConsoleNetwork.panelChanged(this);
    }

    /** 核心不再认这块面板时清空；别的核心写进来的不动。 */
    void clearCoreIf(BlockPos core) {
        if (core != null && core.equals(corePos)) setCorePos(null);
    }

    // ---------------------------------------------------------------- 部件

    public ConsolePanelParts parts() {
        return parts;
    }

    public ConsolePartLease lease() {
        return lease;
    }

    /**
     * 服务端：部件增删后调用——存盘、全量同步给追踪者，并让所属核心尝试推进"最近一次完好布局"快照
     * （{@link ConsoleCoreBlockEntity#captureLayoutIfIntact}，只在台子完好时前进）。
     */
    public void partsChanged() {
        setChanged();
        if (!(level instanceof ServerLevel sl)) return;
        ConsoleNetwork.panelChanged(this);
        ConsoleCoreBlockEntity core = ConsoleWorld.core(sl, corePos);
        if (core != null && core.members().contains(worldPosition)) core.captureLayoutIfIntact(sl);
    }

    /** 服务端：该格部件状态变了，等 {@link ConsoleValueFlush} 在本 tick 末打包。 */
    public void markPartDirty(int cell) {
        if (!ConsoleHit.validCell(cell)) return;
        dirty.set(cell);
        ConsoleValueFlush.activate(this);
    }

    public boolean hasDirty() {
        return !dirty.isEmpty();
    }

    /** 取走并清空待同步格子。 */
    public int[] drainDirty() {
        int[] out = dirty.stream().toArray();
        dirty.clear();
        return out;
    }

    /** {@code Parts} 的 NBT 形式（核心布局快照、调试用）；每次新建副本。 */
    public ListTag rawParts() {
        return parts.toNbt();
    }

    /** 按 NBT 整体替换部件（读档规则：未知类型/坏几何丢弃并 warnOnce）。 */
    public void setRawParts(@Nullable ListTag list) {
        parts.fromNbt(list, this::warnOnce);
        setChanged();
    }

    /** 客户端收到 {@link ConsolePanelSyncPacket}：不发包、不存盘。 */
    public void applySync(@Nullable BlockPos core, List<ConsolePart> fresh) {
        this.corePos = core == null ? null : core.immutable();
        parts.replaceAll(fresh);
    }

    private void warnOnce(String msg) {
        ConsoleLog.warnOnce("part:" + msg.replaceAll("cell=-?\\d+", ""), worldPosition, msg);
    }

    // ---------------------------------------------------------------- 生命周期 / NBT

    @Override
    public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel sl && VsPhysics.isLiveLevel(sl) && corePos != null) {
            ConsolePanelAudit.enqueue(sl, worldPosition);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (corePos != null) {
            tag.putInt(KEY_CORE_X, corePos.getX());
            tag.putInt(KEY_CORE_Y, corePos.getY());
            tag.putInt(KEY_CORE_Z, corePos.getZ());
        }
        if (!parts.isEmpty()) tag.put(KEY_PARTS, parts.toNbt());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        corePos = tag.contains(KEY_CORE_X, Tag.TAG_INT) && tag.contains(KEY_CORE_Y, Tag.TAG_INT)
                && tag.contains(KEY_CORE_Z, Tag.TAG_INT)
                ? new BlockPos(tag.getInt(KEY_CORE_X), tag.getInt(KEY_CORE_Y), tag.getInt(KEY_CORE_Z))
                : null;
        parts.fromNbt(tag.contains(KEY_PARTS, Tag.TAG_LIST) ? tag.getList(KEY_PARTS, Tag.TAG_COMPOUND) : null,
                this::warnOnce);
        frameCache = null;
    }

    /** 区块包里的 BE 标签（船坞区块同样带），作为 {@link ConsolePanelSyncPacket} 之外的兜底。 */
    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        load(tag);
    }

    /** 船坞方块的原版更新包发不出去（ArrayCoreEntity 已证）；同步走 radaraddon:console。 */
    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return null;
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        lease.clear();
        dirty.clear();
    }

    /** 部件凸出面外 ≤ 2 px，斜台部件最高到方块上方 */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(0.5);
    }
}
