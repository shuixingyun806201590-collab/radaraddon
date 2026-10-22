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
        BlockEntity fresh = nbt != null ? BlockEntity.loadStatic(local, state, nbt.copy()) : block.newBlockEntity(local, state);
        if (fresh == null) return;
        fresh.setLevel(level);
        if (current != null) drop(c, local, current);
        c.presentBlockEntities.put(local, fresh);
        if (level.isClientSide()) c.specialRenderedBlockEntities.add(fresh);
    }

    private static void drop(Contraption c, BlockPos local, BlockEntity old) {
        c.presentBlockEntities.remove(local);
        c.specialRenderedBlockEntities.remove(old);
        c.maybeInstancedBlockEntities.remove(old);
    }
}
