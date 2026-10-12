package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AircraftBayBlockEntity;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class AircraftBayMenu extends AbstractContainerMenu {

    private final BlockPos blockPos;
    public boolean spaceClear = false;
    public boolean shipNearby = false;
    public int selectedSlot = 0;
    public final AircraftBlueprint[] clientSlots = new AircraftBlueprint[AircraftBayBlockEntity.SLOTS];
    public final List<BlueprintIO.NearbyShip> nearbyShips = new ArrayList<>();

    public AircraftBayMenu(int id, Inventory inv, BlockPos pos) {
        super(RadarAddonMod.AIRCRAFT_BAY_MENU.get(), id);
        this.blockPos = pos;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public void applySync(boolean spaceClear, boolean shipNearby, int sel, CompoundTag[] metas,
                          List<BlueprintIO.NearbyShip> nearby) {
        this.spaceClear = spaceClear;
        this.shipNearby = shipNearby;
        this.selectedSlot = sel;
        for (int i = 0; i < AircraftBayBlockEntity.SLOTS; i++) {
            CompoundTag m = metas != null && i < metas.length ? metas[i] : null;
            clientSlots[i] = (m != null && !m.isEmpty()) ? AircraftBlueprint.loadMeta(m) : null;
        }
        nearbyShips.clear();
        if (nearby != null) nearbyShips.addAll(nearby);
    }

    public AircraftBlueprint selected() {
        if (selectedSlot < 0 || selectedSlot >= clientSlots.length) return null;
        return clientSlots[selectedSlot];
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        if (!player.level().getBlockState(blockPos).is(RadarAddonMod.AIRCRAFT_BAY.get())) return false;
        if (player.level().getBlockEntity(blockPos) instanceof AircraftBayBlockEntity bay) {
            return bay.isPlayerInRange(player);
        }
        // 客户端兜底：船上坐标可能跨空间，放宽
        return player.distanceToSqr(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5) < 256 * 256;
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        return ItemStack.EMPTY;
    }
}
