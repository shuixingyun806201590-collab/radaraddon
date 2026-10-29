package com.yourname.radaraddon.console;

import java.util.BitSet;
import java.util.HashSet;
import java.util.Set;
import com.yourname.radaraddon.RadarAddonLog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 面板 BE（TK-007 §1.1 / §3.7）。<b>D2a 最小桩</b>：D1 分支 {@code feat/pl008-d1-panel-core} 的同名类为准，
 * 合并时保留本类的 {@code Parts} 读写、{@link #parts()} / {@link #lease()} / {@link #markPartDirty} 与 {@link #frame()}，
 * {@code CoreX/Y/Z} 由 D1 的 {@code ConsoleMembers} 维护（本桩只读写键）。
 * <p>无 ticker（不变量 1）；{@link #getUpdatePacket()} 返回 null（不变量 7，船坞方块包发不出去），同步走 {@link ConsolePanelSyncPacket}。
 * <p>NBT：{@code CoreX/CoreY/CoreZ}（可缺省 = 无核心）、{@code Parts: list<compound>}。
 */
public final class ConsolePanelBlockEntity extends BlockEntity {

    public static final String KEY_CORE_X = "CoreX";
    public static final String KEY_CORE_Y = "CoreY";
    public static final String KEY_CORE_Z = "CoreZ";
    public static final String KEY_PARTS = "Parts";

    private static final Set<String> WARNED = new HashSet<>();

    @Nullable
    private BlockPos corePos;
    private final ConsolePanelParts parts = new ConsolePanelParts();
    /** 服务端瞬态：租约与待同步格子 */
    private final ConsolePartLease lease = new ConsolePartLease();
    private final BitSet dirty = new BitSet(ConsolePanelParts.MAX_PARTS);
    @Nullable
    private ConsoleFaceFrame frameCache;

    public ConsolePanelBlockEntity(BlockPos pos, BlockState state) {
        super(ConsoleD1Stub.PANEL_ENTITY, pos, state);
    }

    // ------------------------------------------------------------------ 形态

    public ConsolePanelKind kind() {
        return getBlockState().getBlock() instanceof ConsolePanelBlock b ? b.kind : ConsolePanelKind.WALL;
    }

    /** 面板面坐标系（随方块状态缓存）。 */
    public ConsoleFaceFrame frame() {
        ConsoleFaceFrame f = frameCache;
        BlockState s = getBlockState();
        Direction facing = s.hasProperty(ConsolePanelBlock.FACING) ? s.getValue(ConsolePanelBlock.FACING) : Direction.NORTH;
        ConsolePanelKind k = kind();
        if (f == null || f.kind != k || (k == ConsolePanelKind.DESK ? f.orientation != facing : f.facing != facing)) {
            f = ConsoleFaceFrame.of(k, facing, facing);
            frameCache = f;
        }
        return f;
    }

    @Override
    public void setBlockState(BlockState state) {
        super.setBlockState(state);
        frameCache = null;
    }

    // ------------------------------------------------------------------ 核心

    @Nullable
    public BlockPos corePos() {
        return corePos;
    }

    /** D1 的成员重算调用；失去核心 → null，部件保留但"未通电"。 */
    public void setCorePos(@Nullable BlockPos pos) {
        BlockPos next = pos == null ? null : pos.immutable();
        if (next == null ? corePos == null : next.equals(corePos)) return;
        corePos = next;
        setChanged();
    }

    /** 有核心 = 通电；未通电的部件灰显、不响应操作（TK-007 §1.2）。 */
    public boolean powered() {
        return corePos != null;
    }

    // ------------------------------------------------------------------ 部件

    public ConsolePanelParts parts() {
        return parts;
    }

    public ConsolePartLease lease() {
        return lease;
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

    // ------------------------------------------------------------------ NBT

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (corePos != null) {
            tag.putInt(KEY_CORE_X, corePos.getX());
            tag.putInt(KEY_CORE_Y, corePos.getY());
            tag.putInt(KEY_CORE_Z, corePos.getZ());
        }
        tag.put(KEY_PARTS, parts.toNbt());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        corePos = tag.contains(KEY_CORE_X, Tag.TAG_INT)
                ? new BlockPos(tag.getInt(KEY_CORE_X), tag.getInt(KEY_CORE_Y), tag.getInt(KEY_CORE_Z)) : null;
        ListTag list = tag.contains(KEY_PARTS, Tag.TAG_LIST) ? tag.getList(KEY_PARTS, Tag.TAG_COMPOUND) : null;
        parts.fromNbt(list, msg -> warnOnce(msg));
        frameCache = null;
    }

    private void warnOnce(String msg) {
        String key = msg.replaceAll("cell=\\d+", "");
        if (WARNED.add(key)) RadarAddonLog.warn("[console] " + worldPosition.toShortString() + " " + msg);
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

    /** 不变量 7：不走方块实体数据包。 */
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
