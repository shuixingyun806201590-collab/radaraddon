package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirStrikeControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * RTS空袭控制器菜单——通过ContainerData同步中队数量
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/menu/AirStrikeControllerMenu.java
 */
public class AirStrikeControllerMenu extends AbstractContainerMenu {

    private final BlockPos blockPos;
    private final ContainerData data;
    private final Inventory inv;

    public AirStrikeControllerMenu(int containerId, Inventory inventory, BlockPos blockPos) {
        this(containerId, inventory, blockPos, new SimpleContainerData(2));
    }

    public AirStrikeControllerMenu(int containerId, Inventory inventory, BlockPos blockPos, ContainerData data) {
        super(RadarAddonMod.AIR_STRIKE_CONTROLLER_MENU.get(), containerId);
        this.blockPos = blockPos;
        this.data = data;
        this.inv = inventory;
        this.addDataSlots(data);
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    /**
     * 获取关联的 BlockEntity
     */
    public BlockEntity getBlockEntity() {
        if (inv == null || inv.player == null) return null;
        return inv.player.level().getBlockEntity(blockPos);
    }

    // === 数据访问（从ContainerData读取，客户端/服务端通用）===

    public int getSquadronCount() {
        return data.get(0);
    }

    public int getAvailableSlots() {
        return data.get(1);
    }

    @Override
    public boolean stillValid(Player player) {
        if (!player.level().isClientSide
                && player.level().getBlockEntity(blockPos) instanceof AirStrikeControllerBlockEntity be) {
            be.writeMenuData(data);
        }
        return player.distanceToSqr(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5) <= 64.0;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
