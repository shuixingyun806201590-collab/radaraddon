package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeAim;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 已放置的现代炮镜：记住绑定炮座 + 镜头偏移。扳手平移走 {@code RackVisualShift} 的 ForgeData。
 * 独立顶层类，禁止内部类型。
 */
public class ModernCannonScopeBlockEntity extends BlockEntity {

    public static final int BIND_RADIUS = 12;

    @Nullable
    private BlockPos mountPos;
    private int camFwd;
    private int camSide = 1;
    private boolean rcws;

    public boolean rcws() {
        return rcws;
    }

    public void setRcws(boolean value) {
        this.rcws = value;
        setChanged();
        sync();
    }

    public ModernCannonScopeBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.MODERN_CANNON_SCOPE_ENTITY.get(), pos, state);
    }

    @Nullable
    public BlockPos mountPos() {
        return mountPos;
    }

    public int camFwd() {
        return camFwd;
    }

    public int camSide() {
        return camSide;
    }

    public void setMount(@Nullable BlockPos pos) {
        this.mountPos = pos == null ? null : pos.immutable();
        setChanged();
        sync();
    }

    public void setCam(int fwd, int side) {
        this.camFwd = fwd < 0 ? -1 : (fwd > 0 ? 1 : 0);
        this.camSide = side < 0 ? -1 : (side > 0 ? 1 : 0);
        if (this.camFwd == 0 && this.camSide == 0) this.camSide = 1;
        setChanged();
        sync();
    }

    public boolean tryAutoBind() {
        BlockPos found = findNearestMount();
        if (found == null) return false;
        setMount(found);
        return true;
    }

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
            if (!CannonScopeAim.isScopeMount(be)) return;                     // user 11-18: a turret trunnion too
            if (ownShip != null) {
                Object other = VS2ReflectionHelper.getShipManagingPos(level, p);
                if (other != ownShip) return;
            }
            bestD[0] = d;
            best[0] = p.immutable();
        });
        return best[0];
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
        tag.putByte("CamFwd", (byte) camFwd);
        tag.putByte("CamSide", (byte) camSide);
        tag.putBoolean("Rcws", rcws);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("MountX")) {
            mountPos = new BlockPos(tag.getInt("MountX"), tag.getInt("MountY"), tag.getInt("MountZ"));
        } else {
            mountPos = null;
        }
        camFwd = tag.contains("CamFwd") ? tag.getByte("CamFwd") : 0;
        camSide = tag.contains("CamSide") ? tag.getByte("CamSide") : 1;
        if (camFwd == 0 && camSide == 0) camSide = 1;
        rcws = tag.getBoolean("Rcws");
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
