package com.yourname.radaraddon.contraption;

import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * Keeps a contraption's block entity in step with a block swapped by {@code AbstractContraptionEntity.setBlock}.
 * Create 0.5.1.j only replaces the block info there (server) and the state (client packet); the old block entity
 * stays, so a bread rack turned into a fleet launcher kept its RackBlockEntity: no launcher model, and firing fell
 * back to the bread cruise missile (user 10-21, RGM-84 on a structure rack). Mirrors Contraption.readBlocksCompound.
 * The NBT is fitted to the new block first ({@link #fit}): {@code BlockEntity.loadStatic} takes the type from the NBT's id, so a
 * fleet launcher's NBT carried onto a bread rack built a FleetLauncherBlockEntity under a MissilerackBlock, and the EO pod's rack
 * check cast it and crashed the server (player crash 10-25, KH38 fired from the pod, then a laser missile loaded).
 * Top-level class (contraption tick / render paths).
 */
public final class ContraptionBlockEntitySwap {
    private ContraptionBlockEntitySwap() {}

    public static void sync(@Nullable Contraption c, @Nullable Level level, BlockPos local, BlockState state,
                            @Nullable CompoundTag nbt) {
        if (c == null || level == null || local == null || state == null) return;
        BlockEntity current = c.presentBlockEntities.get(local);
        if (!(state.getBlock() instanceof EntityBlock block)) {
            if (current != null) drop(c, local, current);
            return;
        }
        if (current != null && current.getType().isValid(state)) {
            current.setBlockState(state);
            return;
        }
        CompoundTag fitted = nbt != null ? fit(local, state, nbt) : null;
        BlockEntity fresh = fitted != null ? BlockEntity.loadStatic(local, state, fitted.copy()) : block.newBlockEntity(local, state);
        if (fresh == null) return;
        fresh.setLevel(level);
        if (current != null) drop(c, local, current);
        c.presentBlockEntities.put(local, fresh);
        if (level.isClientSide()) c.specialRenderedBlockEntities.add(fresh);
    }

    /**
     * {@code nbt} when it loads as a block entity valid for {@code state}; otherwise a fresh block entity's NBT for that block (the old
     * ForgeData carried over); null for a block without one.
     */
    @Nullable
    public static CompoundTag fit(BlockPos local, BlockState state, @Nullable CompoundTag nbt) {
        if (local == null || state == null || !(state.getBlock() instanceof EntityBlock block)) return null;
        if (nbt != null) {
            BlockEntity probe = BlockEntity.loadStatic(local, state, nbt.copy());
            if (probe != null && probe.getType().isValid(state)) return nbt;
        }
        BlockEntity fresh = block.newBlockEntity(local, state);
        if (fresh == null) return null;
        CompoundTag out = fresh.saveWithFullMetadata();
        if (nbt != null && nbt.contains("ForgeData")) out.put("ForgeData", nbt.getCompound("ForgeData").copy());
        return out;
    }

    private static void drop(Contraption c, BlockPos local, BlockEntity old) {
        c.presentBlockEntities.remove(local);
        c.specialRenderedBlockEntities.remove(old);
        c.maybeInstancedBlockEntities.remove(old);
    }
}
