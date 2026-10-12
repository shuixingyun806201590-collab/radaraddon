package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.CarrierBlockEntity;
import com.yourname.radaraddon.carrier.CarrierCommandMode;
import com.yourname.radaraddon.carrier.CarrierConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public class CarrierMenu extends AbstractContainerMenu {

    /**
     * 0..17 同前；18 bombStock 19 readyLaunch 20 cooling
     * 4 = slotMask
     */
    public static final int DATA_SIZE = 21;
    private final BlockPos blockPos;
    private final ContainerData data;

    public CarrierMenu(int containerId, Inventory inv, BlockPos blockPos) {
        this(containerId, inv, blockPos, new SimpleContainerData(DATA_SIZE));
    }

    public CarrierMenu(int containerId, Inventory inv, BlockPos blockPos, ContainerData data) {
        super(RadarAddonMod.CARRIER_MENU.get(), containerId);
        this.blockPos = blockPos;
        this.data = data;
        addDataSlots(data);
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public boolean isActive() {
        return data.get(0) != 0;
    }

    public int livePlanes() {
        return data.get(1);
    }

    public int configPlanes() {
        return data.get(2);
    }

    public boolean isBound() {
        return data.get(3) != 0;
    }

    public int slotMask() {
        return data.get(4);
    }

    public int modelIndex() {
        return data.get(5);
    }

    public String modelShortName() {
        return CarrierConfig.shortModelName(CarrierConfig.modelAt(modelIndex()));
    }

    public boolean isShipBound() {
        return data.get(6) != 0;
    }

    public boolean isApheBomb() {
        return data.get(7) != 0;
    }

    public String bombLabel() {
        return isApheBomb() ? "穿甲航弹" : "高爆航弹";
    }

    public boolean isTimedFuze() {
        return data.get(8) != 0;
    }

    public String fuzeLabel() {
        return isTimedFuze() ? "延时引信" : "碰炸引信";
    }

    public CarrierCommandMode commandMode() {
        return CarrierCommandMode.byId(data.get(9));
    }

    public int waveSize() {
        return Math.max(1, Math.min(8, data.get(10)));
    }

    public boolean strikeRadar() {
        return data.get(11) != 0;
    }

    public String strikeSourceLabel() {
        return strikeRadar() ? "火控锁定" : "准星";
    }

    public int deckCount() {
        return data.get(12);
    }

    public int airCount() {
        return data.get(13);
    }

    public int attackCount() {
        return data.get(14);
    }

    public int landingCount() {
        return data.get(15);
    }

    public int pendingRecallCount() {
        return data.get(16);
    }

    public boolean hasRadarLock() {
        return data.get(17) != 0;
    }

    public int bombStock() {
        return data.get(18);
    }

    public int readyLaunch() {
        return data.get(19);
    }

    public int coolingCount() {
        return data.get(20);
    }

    @Override
    public boolean stillValid(Player player) {
        if (!player.level().isClientSide
                && player.level().getBlockEntity(blockPos) instanceof CarrierBlockEntity be) {
            be.writeMenuData(data);
        }
        return player.distanceToSqr(
                blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5) <= 64 * 64;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
