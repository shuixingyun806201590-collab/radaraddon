package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * CREW-P1: what a crew member (or a player) rides on a crew seat. Saved, so the rider is saved with it (vanilla saves passengers
 * with their vehicle). No physics, cannot be hurt, not pickable. Every {@link CrewRules#SEAT_CHECK_INTERVAL} ticks it runs the
 * card 3.3 self check through {@link CrewSeats#checkSeat}: follows its seat when VS moved it (seat id), kills the rider only after
 * consecutive misses. An empty seat entity goes after {@link CrewRules#EMPTY_SEAT_DISCARD_TICKS}. New NBT keys only.
 * <p>
 * The check is driven by the server tick over {@link CrewSeatTicker}, NOT by this entity's own tick: once VS deletes a ship, the
 * shipyard chunk the seat entity sits in stops ticking entities, so a self-ticked check would never run again and the riders
 * would stay in the shipyard for good (container real-VS spike 11-17). Top-level.
 */
public class CrewSeatEntity extends Entity {
    static final String K_ID = "CrewSeatId", K_POS = "CrewSeatPos", K_LAST = "CrewLastWorld", K_SPEED = "CrewLastSpeed",
            K_LAST_T = "CrewLastTick", K_MISS = "CrewMisses", K_GONE = "CrewShipGoneAt";
    /** Rider's feet sit this far above the seat entity (0.5 above the block; the seat's cushion top is 6/16). */
    static final double RIDE_OFFSET = 0.15;

    @Nullable UUID seatId;
    @Nullable BlockPos seatPos;
    @Nullable double[] lastWorld;
    double lastSpeed;
    long lastTick;
    int misses;
    /** Game tick the ship under this seat was deleted (card 3.3b); -1 = none. Saved. */
    long goneAt = -1;
    int emptyTicks;
    /** Code review 1 (memory only): tick the seat block left its cell without a moving flag, and the end of the probe window. */
    long removedAt = -1, probeUntil = -1;

    public CrewSeatEntity(EntityType<? extends CrewSeatEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    void bind(UUID id, BlockPos pos) {
        seatId = id;
        seatPos = pos.immutable();
        misses = 0;
        goneAt = -1;
    }

    @Nullable
    public UUID seatId() {
        return seatId;
    }

    @Nullable
    public BlockPos seatPos() {
        return seatPos;
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!level().isClientSide) CrewSeatTicker.add(this);
    }

    /*
     * No onRemovedFromWorld de-registration: Forge calls it when the entity's chunk stops being tracked (onTrackingEnd), not only
     * when the entity goes away - a seat in a deleted ship's shipyard chunk would drop out exactly when it most needs checking
     * (container real-VS spike 11-17). CrewSeatTicker drops an entry once isRemoved() (discarded, killed, unloaded to chunk).
     */

    @Override
    protected void defineSynchedData() {
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        seatId = tag.hasUUID(K_ID) ? tag.getUUID(K_ID) : null;
        seatPos = tag.contains(K_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLong(K_POS)) : null;
        ListTag l = tag.getList(K_LAST, Tag.TAG_DOUBLE);
        lastWorld = l.size() == 3 ? new double[]{l.getDouble(0), l.getDouble(1), l.getDouble(2)} : null;
        lastSpeed = tag.getDouble(K_SPEED);
        lastTick = tag.getLong(K_LAST_T);
        misses = tag.getInt(K_MISS);
        goneAt = tag.contains(K_GONE, Tag.TAG_LONG) ? tag.getLong(K_GONE) : -1;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (seatId != null) tag.putUUID(K_ID, seatId);
        if (seatPos != null) tag.putLong(K_POS, seatPos.asLong());
        if (lastWorld != null) {
            ListTag l = new ListTag();
            for (double d : lastWorld) l.add(DoubleTag.valueOf(d));
            tag.put(K_LAST, l);
        }
        tag.putDouble(K_SPEED, lastSpeed);
        tag.putLong(K_LAST_T, lastTick);
        tag.putInt(K_MISS, misses);
        if (goneAt >= 0) tag.putLong(K_GONE, goneAt);
    }

    @Override
    public double getPassengersRidingOffset() {
        return RIDE_OFFSET;
    }

    /** A seated crew member faces the way the seat faces (body locked, head free within 70 degrees); players turn freely. */
    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction move) {
        super.positionRider(passenger, move);
        if (passenger instanceof Player || !(passenger instanceof LivingEntity rider)) return;
        float yaw = seatYaw(rider.getYRot());
        rider.setYRot(yaw);
        rider.yRotO = yaw;
        rider.setYBodyRot(yaw);
        rider.yBodyRotO = yaw;
        float head = Mth.clamp(Mth.wrapDegrees(rider.getYHeadRot() - yaw), -70f, 70f);
        rider.setYHeadRot(yaw + head);
    }

    /** Yaw of the seat block's facing (seatPos on the server; the client's seat entity stands in its own block). */
    float seatYaw(float otherwise) {
        BlockPos p = seatPos != null ? seatPos : blockPosition();
        if (!level().isLoaded(p)) return otherwise;
        BlockState s = level().getBlockState(p);
        return s.getBlock() instanceof CrewSeatBlock ? s.getValue(CrewSeatBlock.FACING).toYRot() : otherwise;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty();
    }

    /** Card 3.1 / r3 review B: every dismount that is not CrewSeats.stand lands at a world point, never in the shipyard. */
    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Vec3 v = level() instanceof ServerLevel sl ? CrewSeats.dismountPoint(sl, this, passenger) : null;
        return v != null ? v : super.getDismountLocationForPassenger(passenger);
    }

    @Override
    public boolean canBeRiddenUnderFluidType(FluidType type, Entity rider) {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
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
