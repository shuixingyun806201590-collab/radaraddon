package com.yourname.radaraddon.munitions.heavy;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Right-click an empty radaraddon:rack with a heavy bomb: the rack becomes that bomb's loaded rack (RackBlock.use). */
public final class HeavyBombLoading {
    private HeavyBombLoading() {}

    /** @return true when the held item is a heavy bomb (handled, even if the client only plays along). */
    public static boolean tryLoad(Level level, BlockPos pos, BlockState rack, Player player) {
        ItemStack held = player == null ? ItemStack.EMPTY : player.getMainHandItem();
        if (!(held.getItem() instanceof HeavyBombItem item)) return false;
        if (level.isClientSide()) return true;
        BlockState loaded = HeavyBombRegistry.RACKS.get(item.type).get().defaultBlockState();
        for (var e : rack.getValues().entrySet()) loaded = HeavyBombDrop.copy(loaded, e.getKey().getName(), e.getValue());
        BlockEntity old = level.getBlockEntity(pos);
        CompoundTag keep = old == null ? null : old.getPersistentData().copy();
        level.setBlock(pos, loaded, 3);
        BlockEntity be = level.getBlockEntity(pos);
        if (be != null && keep != null) {
            be.getPersistentData().merge(keep);
            be.setChanged();
        }
        level.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.6F, 0.7F);
        if (!player.getAbilities().instabuild) held.shrink(1);
        return true;
    }
}
