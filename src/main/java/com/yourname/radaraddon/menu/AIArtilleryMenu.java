package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class AIArtilleryMenu extends AbstractContainerMenu {
    private final BlockPos blockPos;

    public AIArtilleryMenu(int containerId, BlockPos blockPos) {
        super(RadarAddonMod.AI_ARTILLERY_MENU.get(), containerId);
        this.blockPos = blockPos;
    }

    public BlockPos getBlockPos() { return blockPos; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5) <= 64.0;
    }
}
