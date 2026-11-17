package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.contraptions.ITransformableBlockEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** ROT-2b: the barrel block this placeholder stands for (state + its block-entity data) and the master offset. Top-level class. */
public class GiantBarrelSlotBlockEntity extends BlockEntity implements ITransformableBlockEntity {
    BlockState original = Blocks.AIR.defaultBlockState();
    @Nullable
    CompoundTag originalData;
    @Nullable
    BlockPos master;
    boolean noDrop;

    public GiantBarrelSlotBlockEntity(BlockPos pos, BlockState state) {
        super(GiantRegistry.SLOT_BE.get(), pos, state);
    }

    @Nullable
    BlockPos masterPos() {
        return master == null ? null : worldPosition.offset(master);
    }

    /** Turned about Y by a contraption: the master offset and the barrel it gives back turn with it. */
    @Override
    public void transform(StructureTransform t) {
        if (!GiantMoved.turnsAboutY(t)) return;
        if (master != null) master = GiantMoved.turn(t, master);
        original = t.apply(original);
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Original", NbtUtils.writeBlockState(original));
        if (originalData != null) tag.put("OriginalData", originalData);
        if (master != null) tag.putLong("GiantMaster", master.asLong());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        original = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound("Original"));
        originalData = tag.contains("OriginalData") ? tag.getCompound("OriginalData") : null;
        master = tag.contains("GiantMaster") ? BlockPos.of(tag.getLong("GiantMaster")) : null;
    }
}
