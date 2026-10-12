package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.network.ExitCannonScopePacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * T0 炮镜：绑定附近 CBC 炮架，占用后客户端锁炮轴视角。
 */
public class CannonScopeBlockEntity extends BlockEntity {

    public static final int BIND_RADIUS = 12;
    private static final double MAX_USE_DIST = 10.0;
    private static final long EXIT_COOLDOWN_MS = 250;

    @Nullable private BlockPos mountPos;
    @Nullable private UUID currentUser;
    private float zoomLevel = 0.35f;
    private long lastExitTime;

    public CannonScopeBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.CANNON_SCOPE_ENTITY.get(), pos, state);
    }

    @Nullable
    public BlockPos getMountPos() {
        return mountPos;
    }

    public void setMountPos(@Nullable BlockPos pos) {
        this.mountPos = pos == null ? null : pos.immutable();
        setChanged();
        sync();
    }

    @Nullable
    public UUID getUser() {
        return currentUser;
    }

    public boolean setUser(@Nullable UUID user) {
        if (user != null && System.currentTimeMillis() - lastExitTime < EXIT_COOLDOWN_MS) {
            return false;
        }
        this.currentUser = user;
        if (user == null) lastExitTime = System.currentTimeMillis();
        setChanged();
        sync();
        return true;
    }

    public float getZoomLevel() {
        return zoomLevel;
    }

    public void setZoomLevel(float zoom) {
        this.zoomLevel = Math.max(0.12f, Math.min(1.0f, zoom));
        setChanged();
    }

    /** 在同船 / 附近搜索最近已组装炮架。 */
    @Nullable
    public BlockPos findNearestMount() {
        if (level == null) return null;
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
        BlockPos[] best = {null};
        double[] bestD = {(double) BIND_RADIUS * BIND_RADIUS + 1};
        ExistingBlockEntities.forEach(level, worldPosition, BIND_RADIUS, BIND_RADIUS, BIND_RADIUS, be -> {
            BlockPos p = be.getBlockPos();
            double d = worldPosition.distSqr(p);
            if (d >= bestD[0]) return;
            if (!CannonScopeAim.isMount(be)) return;
            if (ownShip != null) {
                Object other = VS2ReflectionHelper.getShipManagingPos(level, p);
                if (other != ownShip) return;
            }
            bestD[0] = d;
            best[0] = p.immutable();
        });
        return best[0];
    }

    public boolean tryAutoBind() {
        BlockPos found = findNearestMount();
        if (found == null) return false;
        setMountPos(found);
        return true;
    }

    public Component mountStatus() {
        if (mountPos == null) return Component.literal("§e未绑定炮架（潜行右键绑定）");
        if (level == null) return Component.literal("§7炮架 " + formatPos(mountPos));
        BlockEntity be = ExistingBlockEntities.get(level, mountPos);
        if (!CannonScopeAim.isMount(be)) return Component.literal("§c绑定失效");
        boolean ok = CannonScopeAim.isAssembled(be);
        return Component.literal((ok ? "§a" : "§e") + "炮架 " + formatPos(mountPos)
                + (ok ? " · 已组装" : " · 未组装"));
    }

    private static String formatPos(BlockPos p) {
        return p.getX() + "," + p.getY() + "," + p.getZ();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CannonScopeBlockEntity be) {
        if (level.isClientSide || be.currentUser == null) return;
        ServerPlayer player = (ServerPlayer) level.getPlayerByUUID(be.currentUser);
        if (player == null || !player.isAlive()) {
            be.currentUser = null;
            be.setChanged();
            be.sync();
            return;
        }
        Vec3 console = worldPos(level, pos);
        if (player.distanceToSqr(console) > MAX_USE_DIST * MAX_USE_DIST) {
            be.currentUser = null;
            be.setChanged();
            be.sync();
            RadarAddonNetwork.sendToClient(player, new ExitCannonScopePacket());
        }
    }

    public static Vec3 worldPos(Level level, BlockPos pos) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship,
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (w != null) return w;
        }
        return new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    public void onBlockRemoved() {
        if (level == null || level.isClientSide || currentUser == null) return;
        ServerPlayer player = (ServerPlayer) level.getPlayerByUUID(currentUser);
        currentUser = null;
        if (player != null) {
            RadarAddonNetwork.sendToClient(player, new ExitCannonScopePacket());
        }
    }

    private void sync() {
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (mountPos != null) {
            tag.putInt("MountX", mountPos.getX());
            tag.putInt("MountY", mountPos.getY());
            tag.putInt("MountZ", mountPos.getZ());
        }
        if (currentUser != null) tag.putUUID("User", currentUser);
        tag.putFloat("Zoom", zoomLevel);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("MountX")) {
            mountPos = new BlockPos(tag.getInt("MountX"), tag.getInt("MountY"), tag.getInt("MountZ"));
        } else {
            mountPos = null;
        }
        currentUser = tag.hasUUID("User") ? tag.getUUID("User") : null;
        if (tag.contains("Zoom")) zoomLevel = tag.getFloat("Zoom");
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        saveAdditional(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
