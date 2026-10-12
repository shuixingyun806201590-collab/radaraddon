package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public class SubmersibleControllerMenu extends AbstractContainerMenu {
    public static final int DATA_TARGET = 0;
    public static final int DATA_CURRENT = 1;
    public static final int DATA_CONNECTED = 2;
    public static final int DATA_AUTO = 3;
    public static final int DATA_FORCE = 4;
    public static final int DATA_BO = 5;
    public static final int DATA_READY = 6;
    public static final int DATA_PHASE = 7;
    public static final int DATA_COUNT = 8;


    private final BlockPos pos;
    private final ContainerData data;

    public SubmersibleControllerMenu(int containerId, BlockPos pos, ContainerData data) {
        super(RadarAddonMod.SUBMERSIBLE_CONTROLLER_MENU.get(), containerId);
        this.pos = pos;
        this.data = data;
        addDataSlots(this.data);
    }

    public SubmersibleControllerMenu(int containerId, Inventory inv, FriendlyByteBuf buf) {
        this(containerId, buf.readBlockPos(), new SimpleContainerData(DATA_COUNT));
    }

    public ContainerData getData() { return data; }
    public BlockPos getBlockPos() { return pos; }
    public double getTargetAltitude() { return data.get(DATA_TARGET) / 10.0; }
    public double getCurrentAltitude() { return data.get(DATA_CURRENT) / 10.0; }
    public boolean isConnected() { return data.get(DATA_CONNECTED) != 0; }
    public boolean isAutoControlEnabled() { return data.get(DATA_AUTO) != 0; }
    public int getForceKN() { return data.get(DATA_FORCE); }
    public boolean isBoHint() { return data.get(DATA_BO) != 0; }
    public boolean isForceReady() { return data.get(DATA_READY) != 0; }
    public int getPhase() { return data.get(DATA_PHASE); }
    public double getError() { return getTargetAltitude() - getCurrentAltitude(); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (player == null || player.level() == null) return false;
        return ShipBlockAccess.isPlayerNear(player, player.level(), pos, 12.0);
    }
}
