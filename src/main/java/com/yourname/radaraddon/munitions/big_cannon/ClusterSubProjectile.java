package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 子母弹的子炸弹 —— 受重力下落，3 秒引信，落地或超时爆炸。
 * 不是 CBC 炮弹，是普通实体弹丸。
 */
public class ClusterSubProjectile extends Entity {

    private static final EntityDataAccessor<Integer> FUSE = SynchedEntityData.defineId(ClusterSubProjectile.class, EntityDataSerializers.INT);
    private static final double GRAVITY = 0.05;
    private static final int MAX_FUSE = 60; // 3 秒
    private int age = 0;
    private boolean exploded = false;

    public ClusterSubProjectile(EntityType<? extends ClusterSubProjectile> type, Level level) {
        super(type, level);
        this.setDeltaMovement(Vec3.ZERO);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(FUSE, MAX_FUSE);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            // 客户端粒子：尾迹
            if (age % 2 == 0) {
                level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0, 0);
            }
            return;
        }

        age++;
        int fuse = this.entityData.get(FUSE) - 1;
        this.entityData.set(FUSE, fuse);

        // 受重力
        Vec3 vel = getDeltaMovement();
        vel = new Vec3(vel.x, vel.y - GRAVITY, vel.z);
        setDeltaMovement(vel);

        // 移动并碰撞检测
        move(MoverType.SELF, vel);

        // 落地或超时爆炸
        if (onGround() || fuse <= 0) {
            explode();
        }
    }

    /** 被拦截/打炸时走同一套子炸弹爆炸。 */
    public void interceptExplode() {
        explode();
    }

    private void explode() {
        if (exploded) return;
        exploded = true;
        if (level() instanceof ServerLevel sl) {
            // 小范围爆炸，威力约为普通炮弹的 1/3
            com.yourname.radaraddon.destruction.WeaponDestruction.atStorage(sl, this, getX(), getY(), getZ(), 2.0f);
        }
        discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        age = tag.getInt("age");
        exploded = tag.getBoolean("exploded");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("age", age);
        tag.putBoolean("exploded", exploded);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return this.isAlive();
    }
}
