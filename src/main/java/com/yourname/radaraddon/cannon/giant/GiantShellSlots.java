package com.yourname.radaraddon.cannon.giant;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

/** ROT-2b magazine slots: one CBCMS standard shell each. Top-level class (hoppers / funnels call it from their ticks). */
public class GiantShellSlots extends ItemStackHandler {
    private final Runnable changed;

    public GiantShellSlots(int size, Runnable changed) {
        super(size);
        this.changed = changed;
    }

    @Override
    public boolean isItemValid(int slot, @NotNull ItemStack stack) {
        return GiantShells.isShell(stack);
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    protected void onContentsChanged(int slot) {
        changed.run();
    }
}
