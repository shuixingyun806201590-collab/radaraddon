package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class CoordinateDesignatorMenu extends AbstractContainerMenu {
    private final BlockPos pos;

    public CoordinateDesignatorMenu(int containerId, BlockPos pos) {
        super(RadarAddonMod.COORDINATE_DESIGNATOR_MENU.get(), containerId);
        this.pos = pos;
    }

    public BlockPos getBlockPos() { return pos; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player player) {
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64;
    }
}