package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.munition.ClusterFlight;
import com.yourname.radaraddon.pbk.PbkTrace;
import com.yourname.radaraddon.vs2.VsPhysics;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 子母弹的子炸弹 —— 受重力下落，3 秒引信，落地或超时爆炸。
 * 不是 CBC 炮弹，是普通实体弹丸。
 */
public class ClusterSubProjectile extends Entity {

    private static final EntityDataAccessor<Integer> FUSE = SynchedEntityData.defineId(ClusterSubProjectile.class, EntityDataSerializers.INT);
    static final float POWER = 1.5f;
    private static final double GRAVITY = 0.05;
    private static final int MAX_FUSE = 60; // 3 秒
    private final ClusterFlight flight = new ClusterFlight();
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
            if (tickCount % 2 == 0) {
                level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0, 0, 0);
            }
            return;
        }

        if (!(level() instanceof ServerLevel sl) || !VsPhysics.isLiveLevel(sl) || isRemoved()) return;
        if (exploded) { discard(); return; }
        Vec3 from = position(), vel = getDeltaMovement().add(0, -GRAVITY, 0), to = from.add(vel);
        if (!flight.ready(sl, this, from, to, 0, age + 1 >= MAX_FUSE)) return;
        var ray = PbkTrace.contact(sl, from, to, -1);
        if (ray == null || !ray.complete()) return;
        flight.advanced();
        int fuse = Math.max(0, MAX_FUSE - ++age);
        this.entityData.set(FUSE, fuse);
        setDeltaMovement(vel);
        setPos(ray.hit().miss() ? to : ray.hit().location());
        if (!ray.hit().miss() || fuse == 0) explode();
    }

    /** 被拦截/打炸时走同一套子炸弹爆炸。 */
    public void interceptExplode() {
        explode();
    }

    private void explode() {
        if (exploded || !isAlive()) return;
        exploded = true;
        if (level() instanceof ServerLevel sl) {
            com.yourname.radaraddon.destruction.WeaponDestruction.atStorage(sl, this, getX(), getY(), getZ(), POWER);
        }
        discard();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        age = Math.max(0, Math.min(MAX_FUSE, tag.getInt("age")));
        this.entityData.set(FUSE, MAX_FUSE - age);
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
