package com.yourname.radaraddon.beampd;

import com.yourname.radaraddon.antimissile.SeaRamMode;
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
 * LZ-1 panel (no slots). Read-outs: vanilla container data (BeamPdMenuData). Buttons: vanilla container button clicks,
 * ids 0..3 = SeaRamMode codes, 4 = toggle "also burn mobs" (BeamPdStatus.BTN_MOBS); no packet added. Server checks reach.
 */
public class BeamPdMenu extends AbstractContainerMenu {
    private final BlockPos pos;
    private final ContainerData data;

    public BeamPdMenu(int id, Inventory inv, BlockPos pos) {
        this(id, inv, pos, new SimpleContainerData(BeamPdStatus.DATA_COUNT));
    }

    public BeamPdMenu(int id, Inventory inv, BlockPos pos, ContainerData data) {
        super(BeamPdRegistry.MENU.get(), id);
        this.pos = pos;
        this.data = data;
        addDataSlots(data);
    }

    public BlockPos getBlockPos() { return pos; }

    public int get(int slot) { return data.get(slot); }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (id < 0 || id > BeamPdStatus.BTN_MOBS) return false;
        if (!(player instanceof ServerPlayer sp) || !NetworkGuards.requireNearBlock(sp, pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return false;
        if (!(sp.level().getBlockEntity(pos) instanceof BeamPdBlockEntity be)) return false;
        if (id == BeamPdStatus.BTN_MOBS) be.toggleMobs();
        else be.setMode(SeaRamMode.fromCode(id));
        return true;
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(@NotNull Player player) {
        if (player instanceof ServerPlayer sp) {
            return sp.level().getBlockEntity(pos) instanceof BeamPdBlockEntity
                    && NetworkGuards.requireNearBlock(sp, pos, NetworkGuards.DEFAULT_BLOCK_RANGE);
        }
        return true;
    }
}
