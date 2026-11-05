package com.yourname.radaraddon.antimissile;

import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * RAM-1 SeaRAM panel (no slots). Read-outs come over the vanilla container data packet (SeaRamMenuData); the four mode
 * buttons are vanilla container button clicks (ids = SeaRamMode codes), so this menu adds no packet to any channel.
 * Server checks reach (NetworkGuards, ship-aware) before a mode change. Top-level.
 */
public class SeaRamMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    private final ContainerData data;

    /** Client side (IForgeMenuType factory): data filled by the sync packets. */
    public SeaRamMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, pos, new SimpleContainerData(SeaRamControl.DATA_COUNT));
    }

    public SeaRamMenu(int id, Inventory inv, BlockPos pos, ContainerData data) {
        super(AmRegistry.SEARAM_MENU.get(), id);
        this.pos = pos;
        this.data = data;
        addDataSlots(data);
    }

    public BlockPos getBlockPos() { return pos; }

    public int get(int slot) { return data.get(slot); }

    public SeaRamMode mode() { return SeaRamMode.fromCode(data.get(SeaRamControl.D_MODE)); }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (id < 0 || id >= SeaRamMode.values().length) return false;
        if (!(player instanceof ServerPlayer sp) || !NetworkGuards.requireNearBlock(sp, pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
        if (!(sp.level().getBlockEntity(pos) instanceof SeaRamBlockEntity be)) return false;
        be.setMode(SeaRamMode.fromCode(id));
        return true;
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(@NotNull Player player) {
        if (player instanceof ServerPlayer sp) {
            return sp.level().getBlockEntity(pos) instanceof SeaRamBlockEntity
                    && NetworkGuards.requireNearBlock(sp, pos, NetworkGuards.DEFAULT_BLOCK_RANGE);
        }
        return true;
    }
}
