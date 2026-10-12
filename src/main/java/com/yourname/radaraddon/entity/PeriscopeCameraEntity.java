package com.yourname.radaraddon.entity;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/**
 * 潜望/跟飞独立镜头实体：仅客户端用于 {@code setCameraEntity}，不参与物理。
 * <p>
 * 眼高必须与玩家站立一致（1.62）。若为 0，{@code Camera.tick} 会把主镜头 eyeHeight
 * 半速拉向 0，切回玩家后就像蹲起。{@link #snapTo} 传入的是镜头尖端世界坐标，
 * 实体原点下移 {@link #LENS_EYE}，使 {@code setup} 算出的相机位置仍在 tip。
 */
public class PeriscopeCameraEntity extends Entity {

    /** 与玩家 STANDING 眼高一致，避免 Camera.tick 拉低主镜头 */
    public static final float LENS_EYE = 1.62f;

    public PeriscopeCameraEntity(EntityType<? extends PeriscopeCameraEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setInvisible(true);
        this.setSilent(true);
    }

    public PeriscopeCameraEntity(Level level) {
        this(RadarAddonMod.PERISCOPE_CAMERA.get(), level);
    }

    @Override
    protected float getEyeHeight(Pose pose, EntityDimensions dimensions) {
        return LENS_EYE;
    }

    @Override
    public float getEyeHeight(Pose pose) {
        return LENS_EYE;
    }

    /** @param tip 期望的镜头世界坐标（尖端），不是实体脚底 */
    public void snapTo(Vec3 tip, float yaw, float pitch) {
        double y = tip.y - LENS_EYE;
        this.setPos(tip.x, y, tip.z);
        this.xo = tip.x;
        this.yo = y;
        this.zo = tip.z;
        this.setYRot(yaw);
        this.setXRot(pitch);
        this.yRotO = yaw;
        this.xRotO = pitch;
    }

    @Override
    public void tick() {
        this.setDeltaMovement(Vec3.ZERO);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {}

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {}

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
