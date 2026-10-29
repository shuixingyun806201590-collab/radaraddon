package com.yourname.radaraddon.console;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 面板 BE（TK-007 1.1/3.7）：只持有 {@code CoreX/CoreY/CoreZ}（所属核心，缺省 = 未通电）与本面板的部件 {@code Parts}。
 * 没有 ticker；成员关系由核心写入。D1 只把 {@code Parts} 原样往返，部件语义由 D2a 填。
 */
public class ConsolePanelBlockEntity extends BlockEntity {

    @Nullable
    private BlockPos corePos;
    /** D2a 接管：{@code {Cell(b), Type(s), W(b), H(b), State(compound), Label(s)}}。 */
    private ListTag parts = new ListTag();

    public ConsolePanelBlockEntity(BlockPos pos, BlockState state) {
        super(ConsoleContent.PANEL_ENTITY, pos, state);
    }

    /** 所属核心；null = 未连到任何核心（部件全部"未通电"）。 */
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

    public ListTag rawParts() {
        return parts;
    }

    public void setRawParts(ListTag parts) {
        this.parts = parts == null ? new ListTag() : parts;
        setChanged();
    }

    /** 客户端收到 {@link ConsolePanelSyncPacket}。 */
    public void applySync(@Nullable BlockPos core, ListTag parts) {
        this.corePos = core;
        this.parts = parts == null ? new ListTag() : parts;
    }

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
            tag.putInt("CoreX", corePos.getX());
            tag.putInt("CoreY", corePos.getY());
            tag.putInt("CoreZ", corePos.getZ());
        }
        if (!parts.isEmpty()) tag.put("Parts", parts.copy());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        corePos = tag.contains("CoreX", Tag.TAG_INT) && tag.contains("CoreY", Tag.TAG_INT)
                && tag.contains("CoreZ", Tag.TAG_INT)
                ? new BlockPos(tag.getInt("CoreX"), tag.getInt("CoreY"), tag.getInt("CoreZ"))
                : null;
        parts = tag.contains("Parts", Tag.TAG_LIST) ? tag.getList("Parts", Tag.TAG_COMPOUND).copy() : new ListTag();
    }

    /** 船坞方块的原版更新包发不出去（ArrayCoreEntity 已证）；同步走 radaraddon:console。 */
    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return null;
    }
}
