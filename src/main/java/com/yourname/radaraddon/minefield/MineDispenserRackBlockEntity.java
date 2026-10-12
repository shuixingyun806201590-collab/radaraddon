package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 挂架抛洒高度。顶层类，禁止内部 record。 */
public final class MineDispenserRackBlockEntity extends BlockEntity {
    private int scatterAgl = GhostMineServer.AGL_DEFAULT;

    public MineDispenserRackBlockEntity(BlockPos pos, BlockState state) {
        super(MianbaosModernwarfareModBlockEntities.AIRMINE_RACK.get(), pos, state);
        scatterAgl = MineDispenserRackBlock.aglOf(state);
    }

    public int scatterAgl() {
        return GhostMineServer.clampAgl(scatterAgl);
    }

    public void setScatterAgl(int agl) {
        int v = GhostMineServer.clampAgl(agl);
        if (v == scatterAgl) return;
        scatterAgl = v;
        setChanged();
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("agl")) {
            scatterAgl = GhostMineServer.clampAgl(tag.getInt("agl"));
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("agl", scatterAgl());
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag() {
        return this.saveWithoutMetadata();
    }
}
