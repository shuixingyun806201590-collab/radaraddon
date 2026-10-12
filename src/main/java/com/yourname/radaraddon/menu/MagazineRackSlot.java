package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.magazine.MagazineReadyRack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

/** 待发架一格只收一发弹头。锁着时不能拿也不能放。 */
public final class MagazineRackSlot extends SlotItemHandler {

    private final MagazineReadyRack rack;

    public MagazineRackSlot(MagazineReadyRack rack, int index, int x, int y) {
        super(rack.shells, index, x, y);
        this.rack = rack;
    }

    @Override
    public boolean mayPlace(@NotNull ItemStack stack) {
        return !rack.locked && MagazineReadyRack.isShell(stack);
    }

    @Override
    public boolean mayPickup(@NotNull Player player) {
        return !rack.locked;
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public int getMaxStackSize(@NotNull ItemStack stack) {
        return 1;
    }
}
