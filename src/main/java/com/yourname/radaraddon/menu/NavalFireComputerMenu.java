package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class NavalFireComputerMenu extends AbstractContainerMenu {

    private final BlockPos blockPos;

    public NavalFireComputerMenu(int containerId, Inventory playerInventory, BlockPos blockPos) {
        super(RadarAddonMod.NAVAL_FIRE_COMPUTER_MENU.get(), containerId);
        this.blockPos = blockPos;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return ShipBlockAccess.isPlayerNear(player, player.level(), blockPos, NetworkGuards.DEFAULT_BLOCK_RANGE);
    }
}
