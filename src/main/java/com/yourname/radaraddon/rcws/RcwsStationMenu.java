package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.ModernCannonScopeBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;

public class RcwsStationMenu extends AbstractContainerMenu {

    private static final double REACH = 8.0;

    private final BlockPos pos;
    private final BlockPos scope;
    private final Player owner;

    public RcwsStationMenu(int id, Inventory inventory, BlockPos station, BlockPos scope) {
        super(RadarAddonMod.RCWS_MENU.get(), id);
        this.owner = inventory.player;
        this.pos = station == null ? BlockPos.ZERO : station.immutable();
        this.scope = scope == null ? BlockPos.ZERO : scope.immutable();
    }

    public BlockPos pos() {
        return pos;
    }
    /** Identity, dimension and real menu validity matter: a same-coordinate station elsewhere is not occupied. */
    public boolean controls(RcwsStationBlockEntity station) {
        return owner.isAlive() && pos.equals(station.getBlockPos()) && stationOf(owner)==station && stillValid(owner);
    }

    public BlockPos scopePos() {
        return scope;
    }

    public BlockPos getBlockPos() {
        return pos;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        RcwsStationBlockEntity station = stationOf(player);
        if (station == null) {
            return player.level().isClientSide()
                    && NetworkGuards.isPlayerNear(player, player.level(), scope, NetworkGuards.DEFAULT_BLOCK_RANGE);
        }
        Level yard = station.getLevel() != null ? station.getLevel() : player.level();
        BlockEntity scopeBe = ExistingBlockEntities.sensorAt(yard, scope);
        if (scopeBe instanceof ModernCannonScopeBlockEntity be && be.rcws() && pos.equals(be.mountPos())) {
            return player.distanceToSqr(scope.getX() + 0.5, scope.getY() + 0.5, scope.getZ() + 0.5) <= REACH * REACH;
        }
        return station.getBlockState().getBlock() instanceof CannonTurretBlock && podSeat(player, yard);
    }

    private RcwsStationBlockEntity stationOf(Player player) {
        BlockEntity raw = ExistingBlockEntities.sensorAt(player.level(), pos);
        if (raw == null && player instanceof net.minecraft.server.level.ServerPlayer sp) {
            raw = ExistingBlockEntities.sensorFor(sp, pos);
        }
        return raw instanceof RcwsStationBlockEntity station ? station : null;
    }

    /** 吊舱从机载雷达或火控座进去。人还在座椅旁边就保持界面。 */
    private boolean podSeat(Player player, Level yard) {
        BlockEntity seat = ExistingBlockEntities.sensorAt(yard, scope);
        if (seat == null) seat = ExistingBlockEntities.sensorAt(player.level(), scope);
        if (seat == null && player instanceof net.minecraft.server.level.ServerPlayer sp) {
            seat = ExistingBlockEntities.sensorFor(sp, scope);
        }
        if (!(seat instanceof AirborneRadarBlockEntity) && !(seat instanceof AirborneFcrBlockEntity)) return false;
        return NetworkGuards.isPlayerNear(player, player.level(), scope, NetworkGuards.DEFAULT_BLOCK_RANGE);
    }

    /**
     * Server side, once per tick while open: the server-owned stabiliser / lock tracking (R2), then deliver
     * the station's state (and a held lock's velocity).
     */
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (owner instanceof net.minecraft.server.level.ServerPlayer sp) {
            RcwsStationBlockEntity station = stationOf(sp);
            if (station != null) {
                station.serviceAim();
                station.serviceSync();
            }
        }
    }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        return ItemStack.EMPTY;
    }
}
