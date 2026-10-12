package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import com.yourname.radaraddon.cannon.CannonScopeAttachments;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.network.BatteryTelescopeLoadoutPacket;
import com.yourname.radaraddon.network.ExitBatteryTelescopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** 炮队镜 BE：占用、射程零位。 */
public class BatteryTelescopeBlockEntity extends BlockEntity {

    private static final double MAX_USE_DIST = 10.0;

    @Nullable
    private UUID currentUser;
    private int rangeZero;

    public BatteryTelescopeBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.BATTERY_TELESCOPE_ENTITY.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, BatteryTelescopeBlockEntity be) {
        if (level.isClientSide || be.currentUser == null) return;
        ServerPlayer sp = level.getServer() != null
                ? level.getServer().getPlayerList().getPlayer(be.currentUser) : null;
        if (sp == null || sp.level() != level) {
            be.forceKick();
            return;
        }
        Vec3 world = CannonScopeAttachments.blockCenterWorld(level, pos);
        if (sp.distanceToSqr(world) > MAX_USE_DIST * MAX_USE_DIST) {
            be.forceKick();
            return;
        }
        // 每 20 tick 同步多数装药
        if (level.getGameTime() % 20 == 0) {
            BatteryTelescopeBridge.Claim claim = BatteryTelescopeBridge.claimForPlayer(sp.getUUID());
            if (claim != null && claim.telescope().equals(pos) && level instanceof ServerLevel sl) {
                BatteryTelescopeLoadoutPacket.syncTo(sp, sl, pos, claim.controller());
            }
        }
    }

    public boolean tryOccupy(UUID user) {
        if (currentUser != null && !currentUser.equals(user)) {
            if (level != null && level.getServer() != null
                    && level.getServer().getPlayerList().getPlayer(currentUser) != null) {
                return false;
            }
        }
        currentUser = user;
        setChanged();
        return true;
    }

    public void release(@Nullable UUID user) {
        if (user == null || user.equals(currentUser)) {
            currentUser = null;
            setChanged();
        }
    }

    public void forceKick() {
        if (currentUser != null && level != null && !level.isClientSide && level.getServer() != null) {
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(currentUser);
            if (sp != null) {
                RadarAddonNetwork.sendToClient(sp, new ExitBatteryTelescopePacket(worldPosition));
            }
        }
        UUID u = currentUser;
        currentUser = null;
        if (u != null) {
            BatteryTelescopeBridge.releasePlayer(u);
        }
        setChanged();
    }

    @Nullable
    public UUID getUser() {
        return currentUser;
    }

    public int getRangeZero() {
        return rangeZero;
    }

    public void setRangeZero(int rangeZero) {
        this.rangeZero = CannonScopeBallistics.clampRange(rangeZero);
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (currentUser != null) tag.putUUID("User", currentUser);
        tag.putInt("RangeZero", rangeZero);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        currentUser = tag.hasUUID("User") ? tag.getUUID("User") : null;
        rangeZero = CannonScopeBallistics.clampRange(tag.getInt("RangeZero"));
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
