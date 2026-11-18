package com.yourname.radaraddon.para;

import com.yourname.radaraddon.crew.CrewSeats;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

/**
 * PA-1 (card 3.1, review K1 / K4 / N1): the invisible carrier that walks a paratrooper through a hull. It lives in shipyard
 * coordinates (VS places its rider at the transformed world point, smooth on the client at any speed - TK-019 fact 8) and is
 * moved by {@link ParaCarrierTicker} at server tick END with {@code setPos} (never {@code teleportTo}: that pulls the rider into
 * the shipyard). Saved (K1: vanilla writes passengers inside their root vehicle; an unsaved carrier would lose its rider), with
 * the optional key {@code ParaLastWorld}. Every dismount lands at a world point (K4). No physics, no collision, cannot be hurt.
 * The current move (walk / climb / stand) is synced for the rider's animation. Top-level.
 */
public class ParaCarrierEntity extends Entity {
    static final String K_LAST = "ParaLastWorld";
    public static final byte ACT_STAND = 0, ACT_WALK = 1, ACT_CLIMB = 2;
    static final EntityDataAccessor<Byte> ACTION = SynchedEntityData.defineId(ParaCarrierEntity.class, EntityDataSerializers.BYTE);

    /** Last world point of the carrier's feet (memory and NBT); the fallback landing point when the ship is gone. */
    @Nullable double[] lastWorld;
    /** Game tick a boarding order last drove this carrier (memory only): undriven past the grace = orphan (N1). */
    long lastDriven = -1;
    long firstSeen = -1;
    /** Last "kept: no world point" log (rate limit, code review 8.7 R3). */
    long keptLogAt = Long.MIN_VALUE / 2;

    public ParaCarrierEntity(EntityType<? extends ParaCarrierEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
        setInvisible(true);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(ACTION, ACT_STAND);
    }

    public byte action() {
        return entityData.get(ACTION);
    }

    public void setAction(byte a) {
        if (entityData.get(ACTION) != a) entityData.set(ACTION, a);
    }

    public void drivenAt(long tick) {
        lastDriven = tick;
    }

    @Nullable
    public double[] lastWorld() {
        return lastWorld == null ? null : lastWorld.clone();
    }

    public void rememberWorld(Vec3 w) {
        if (w != null && ParaRules.inWorld(w.x, w.z)) lastWorld = new double[]{w.x, w.y, w.z};
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!level().isClientSide) ParaCarrierTicker.add(this);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        ListTag l = tag.getList(K_LAST, Tag.TAG_DOUBLE);
        lastWorld = l.size() == 3 ? new double[]{l.getDouble(0), l.getDouble(1), l.getDouble(2)} : null;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (lastWorld != null) {
            ListTag l = new ListTag();
            for (double d : lastWorld) l.add(DoubleTag.valueOf(d));
            tag.put(K_LAST, l);
        }
    }

    /** Rider's feet on the carrier's position: the carrier stands on the cabin floor. */
    @Override
    public double getPassengersRidingOffset() {
        return 0;
    }

    /**
     * Getting on, the rider jumps from a world point to the carrier's shipyard point (millions of blocks): his old position
     * must jump with him or the client draws one frame lerped half way between the two (container probe 11-17: one frame
     * 2.9e6 blocks off).
     */
    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        super.positionRider(passenger, move);
        if (passenger.position().distanceToSqr(passenger.xOld, passenger.yOld, passenger.zOld) > 256) {
            passenger.xo = passenger.xOld = passenger.getX();
            passenger.yo = passenger.yOld = passenger.getY();
            passenger.zo = passenger.zOld = passenger.getZ();
        }
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty();
    }

    /** K4: every dismount lands at a world point - the carrier's current world point, else its last known one. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Vec3 w = landing();
        return w != null ? w : super.getDismountLocationForPassenger(passenger);
    }

    /** Where a rider lands now: the carrier's world point if it maps to one, else ParaLastWorld; null if neither is a world point. */
    @Nullable
    Vec3 landing() {
        Vec3 w = CrewSeats.worldPos(this);
        if (w != null && ParaRules.inWorld(w.x, w.z)) return w;
        return lastWorld != null && ParaRules.inWorld(lastWorld[0], lastWorld[2]) ? new Vec3(lastWorld[0], lastWorld[1], lastWorld[2]) : null;
    }

    @Override
    public boolean canBeRiddenUnderFluidType(FluidType type, Entity rider) {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    /** The rider walks / climbs on it through the cabin: never the vanilla sitting pose. */
    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }
}
