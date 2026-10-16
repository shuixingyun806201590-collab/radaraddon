package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.wingman.WingmanPilotIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public class AirborneFcrMenu extends AbstractContainerMenu {
    private final BlockPos blockPos;

    public AirborneFcrMenu(int id, BlockPos pos) {
        super(RadarAddonMod.AIRBORNE_FCR_MENU.get(), id);
        this.blockPos = pos;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    @Override
    public ItemStack quickMoveStack(Player p, int i) {
        return ItemStack.EMPTY;
    }

    @Override
    public void removed(Player p) {
        super.removed(p);
        if (p instanceof ServerPlayer sp) {
            WingmanPilotIndex.closeStation(sp.getUUID(), blockPos);
        }
    }

    @Override
    public boolean stillValid(Player p) {
        return ShipBlockAccess.isPlayerNear(p, p.level(), blockPos, NetworkGuards.DEFAULT_BLOCK_RANGE);
    }
}
