package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MissileFuelerBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class MissileFuelerMenu extends AbstractContainerMenu {

    private final BlockPos fuelerPos;
    private final BlockPos openedFrom;
    private final MissileFuelerBlockEntity fueler;
    private final Player player;

    public MissileFuelerMenu(int id, Inventory playerInv, BlockPos fuelerPos, BlockPos openedFrom) {
        super(RadarAddonMod.MISSILE_FUELER_MENU.get(), id);
        this.fuelerPos = fuelerPos;
        this.openedFrom = openedFrom != null ? openedFrom : BlockPos.ZERO;
        this.player = playerInv.player;
        MissileFuelerBlockEntity be = null;
        if (playerInv.player.level().getBlockEntity(fuelerPos) instanceof MissileFuelerBlockEntity f) {
            be = f;
        }
        this.fueler = be;
        if (be != null && playerInv.player instanceof ServerPlayer sp) {
            be.syncTo(sp);
        }
    }

    public BlockPos fuelerPos() {
        return fuelerPos;
    }

    public BlockPos openedFrom() {
        return openedFrom;
    }

    @Nullable
    public MissileFuelerBlockEntity fueler() {
        return fueler;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (fueler != null && player instanceof ServerPlayer sp) {
            fueler.syncTo(sp);
        }
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        if (fueler == null) return false;
        if (player instanceof ServerPlayer sp) {
            if (NetworkGuards.requireNearBlock(sp, fuelerPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return true;
            if (openedFrom != null && !openedFrom.equals(BlockPos.ZERO)
                    && NetworkGuards.requireNearBlock(sp, openedFrom, NetworkGuards.DEFAULT_BLOCK_RANGE)) {
                return true;
            }
            return false;
        }
        return true;
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        return ItemStack.EMPTY;
    }
}
