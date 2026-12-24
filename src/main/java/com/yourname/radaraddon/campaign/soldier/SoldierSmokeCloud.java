package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.network.NetworkHooks;

/** A non-interacting tracking anchor. The level ledger owns duration even in unloaded terrain. */
public final class SoldierSmokeCloud extends Entity {
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(SoldierSmokeCloud.class, EntityDataSerializers.LONG);
    public SoldierSmokeCloud(EntityType<? extends SoldierSmokeCloud> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }
    @Override protected void defineSynchedData() { entityData.define(START, -1L); }
    void born(long tick) { entityData.set(START, tick); }
    public int age() {
        long t = entityData.get(START);
        return t < 0 ? -1 : (int)(level().getGameTime() - t);
    }
    @Override public void tick() {
        if (!level().isClientSide && (age() >= SquadSmoke.DURATION || age() < 0)) discard();
    }
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(8); }
    @Override public boolean shouldRenderAtSqrDistance(double d) { return d < 192 * 192; }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
}
