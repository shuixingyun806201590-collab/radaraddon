package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.CiwsBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class CiwsMenu extends AbstractContainerMenu {

    public static final int SLOT_IRON_X = 16;
    public static final int SLOT_IRON_Y = 114;
    public static final int SLOT_POWDER_X = 36;
    public static final int SLOT_POWDER_Y = 114;
    public static final int INV_X = 47;
    public static final int INV_Y = 144;

    private final BlockPos pos;
    private final CiwsBlockEntity ciws;
    private final ContainerData data;

    public CiwsMenu(int id, Inventory playerInv, BlockPos pos) {
        super(RadarAddonMod.CIWS_MENU.get(), id);
        this.pos = pos;
        CiwsBlockEntity be = null;
        if (playerInv.player.level().getBlockEntity(pos) instanceof CiwsBlockEntity c) {
            be = c;
        }
        this.ciws = be;
        this.data = be != null ? be.containerData() : new SimpleContainerData(CiwsBlockEntity.DATA_COUNT);
        addDataSlots(this.data);

        IItemHandler handler = be != null ? be.getItems() : null;
        if (handler != null) {
            addSlot(new FilterItemSlot(handler, CiwsBlockEntity.SLOT_IRON, SLOT_IRON_X, SLOT_IRON_Y,
                    CiwsBlockEntity::isIronLoad));
            addSlot(new FilterItemSlot(handler, CiwsBlockEntity.SLOT_POWDER, SLOT_POWDER_X, SLOT_POWDER_Y,
                    CiwsBlockEntity::isPowderLoad));
        } else {
            addSlot(new DeniedMenuSlot(playerInv, 0, SLOT_IRON_X, SLOT_IRON_Y));
            addSlot(new DeniedMenuSlot(playerInv, 1, SLOT_POWDER_X, SLOT_POWDER_Y));
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, INV_X + col * 18, INV_Y + 58));
        }
    }

    public BlockPos getBlockPos() {
        return pos;
    }

    @Nullable
    public CiwsBlockEntity getCiws() {
        return ciws;
    }

    public int energy() {
        return data.get(0);
    }

    public int energyCap() {
        return Math.max(1, data.get(1));
    }

    public int magazine() {
        return data.get(2);
    }

    public int magazineMax() {
        return Math.max(1, data.get(3));
    }

    public int demand() {
        return data.get(4);
    }

    public int status() {
        return data.get(5);
    }

    public float yawDeg() {
        return data.get(6) / 10f;
    }

    public float pitchDeg() {
        return data.get(7) / 10f;
    }

    public int fireAge() {
        return data.get(8);
    }

    public float targetDist() {
        return data.get(9) / 10f;
    }

    public int iffCode() {
        return data.get(11);
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        if (ciws == null) return false;
        if (player instanceof ServerPlayer sp) {
            return NetworkGuards.requireNearBlock(sp, pos, NetworkGuards.DEFAULT_BLOCK_RANGE);
        }
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) < 64.0;
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return result;
        ItemStack stack = slot.getItem();
        result = stack.copy();
        int machine = 2;
        if (index < machine) {
            if (!moveItemStackTo(stack, machine, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (CiwsBlockEntity.isIronLoad(stack)) {
            if (!moveItemStackTo(stack, CiwsBlockEntity.SLOT_IRON, CiwsBlockEntity.SLOT_IRON + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else if (CiwsBlockEntity.isPowderLoad(stack)) {
            if (!moveItemStackTo(stack, CiwsBlockEntity.SLOT_POWDER, CiwsBlockEntity.SLOT_POWDER + 1, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return result;
    }
}
