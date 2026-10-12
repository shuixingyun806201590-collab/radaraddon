package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.HangarBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 机库菜单——通过ContainerData同步空间状态和资源数量
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/menu/HangarMenu.java
 */
public class HangarMenu extends AbstractContainerMenu {

    private final BlockPos blockPos;
    private final ContainerData data;
    private final Inventory inv;

    public HangarMenu(int containerId, Inventory playerInventory, BlockPos blockPos) {
        this(containerId, playerInventory, blockPos, new SimpleContainerData(6));
    }

    public HangarMenu(int containerId, Inventory playerInventory, BlockPos blockPos, ContainerData data) {
        super(RadarAddonMod.HANGAR_MENU.get(), containerId);
        this.blockPos = blockPos;
        this.data = data;
        this.inv = playerInventory;
        this.addDataSlots(data);
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public HangarBlockEntity getHangarEntity() {
        if (inv == null || inv.player == null) return null;
        BlockEntity be = inv.player.level().getBlockEntity(blockPos);
        if (be instanceof HangarBlockEntity hangar) return hangar;
        return null;
    }

    // === 数据访问（从ContainerData读取，客户端/服务端通用）===

    public boolean isSpaceValid() {
        return data.get(0) == 1;
    }

    public int getPlaneCount() {
        return data.get(1);
    }

    public int getFuelCount() {
        return data.get(2);
    }

    public int getAmmoCount() {
        return data.get(3);
    }

    public boolean isReadyForLaunch() {
        return data.get(4) == 1;
    }

    public boolean hasBoundSquadron() {
        return data.get(5) == 1;
    }

    /** 供服务端资源包立刻刷新 GUI（与 stillValid 热刷同一路径）。 */
    public void refreshFromEntity(HangarBlockEntity hangar) {
        if (hangar != null) hangar.writeMenuData(data);
    }

    @Override
    public boolean stillValid(Player player) {
        if (!player.level().isClientSide
                && player.level().getBlockEntity(blockPos) instanceof HangarBlockEntity hangar) {
            hangar.writeMenuData(data);
        }
        // 船上必须用世界坐标；纯船坞距离会立刻关 GUI
        return ShipBlockAccess.isPlayerNear(player, player.level(), blockPos, NetworkGuards.HANGAR_RANGE);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
