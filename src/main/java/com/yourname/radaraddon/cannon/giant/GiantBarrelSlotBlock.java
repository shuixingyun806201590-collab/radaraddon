package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * ROT-2b: stands where a CBCMS barrel block was while the gun is formed (the master draws that barrel on the rotor's circle,
 * turned to its slot). Keeps the original block state and block-entity data; unforming puts them back. Breaking it drops the
 * original barrel (no loot table) and unforms the gun.
 */
public class GiantBarrelSlotBlock extends Block implements EntityBlock {

    public GiantBarrelSlotBlock(Properties p) {
        super(p);
    }

    @Override
    public ItemStack getCloneItemStack(BlockGetter level, BlockPos pos, BlockState s) {
        return level.getBlockEntity(pos) instanceof GiantBarrelSlotBlockEntity be ? new ItemStack(be.original.getBlock()) : ItemStack.EMPTY;
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState s, Player player) {
        if (player.isCreative() && level.getBlockEntity(pos) instanceof GiantBarrelSlotBlockEntity be) be.noDrop = true;
        super.playerWillDestroy(level, pos, s, player);
    }

    @Override
    public void onRemove(BlockState s, Level level, BlockPos pos, BlockState ns, boolean moving) {
        if (!s.is(ns.getBlock())) {
            if (!level.isClientSide && !moving && !GiantForming.busy && level.getBlockEntity(pos) instanceof GiantBarrelSlotBlockEntity be && !be.noDrop)
                Block.popResource(level, pos, new ItemStack(be.original.getBlock()));
            GiantForming.removed(level, pos, s, moving);
        }
        super.onRemove(s, level, pos, ns, moving);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState s) {
        return new GiantBarrelSlotBlockEntity(pos, s);
    }
}
