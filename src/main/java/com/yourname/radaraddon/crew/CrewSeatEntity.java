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
    /**
     * User 11-18 (a seat on a turret): the seat's own cell, synced so the client's seat entity follows an active turret's turn
     * as well ({@link #followTurret}); the server's {@link #seatPos} is the same cell. Entity data only (nothing saved twice).
     */
    private static final net.minecraft.network.syncher.EntityDataAccessor<java.util.Optional<BlockPos>> ANCHOR =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CrewSeatEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.OPTIONAL_BLOCK_POS);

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
        entityData.set(ANCHOR, java.util.Optional.of(seatPos));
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
        entityData.define(ANCHOR, java.util.Optional.empty());
    }

    /**
     * User 11-24 ("只有炮手才有这个瞄准圈"): this seat's role from its block ({@link CrewSeatAssign#ROLE_DRIVER} etc.), either side;
     * {@link CrewSeatAssign#ROLE_OTHER} before binding or when the cell is not a crew seat (an unloaded cell reads as air).
     */
    public int seatRole() {
        BlockPos p = anchor();
        if (p == null) return CrewSeatAssign.ROLE_OTHER;
        net.minecraft.world.level.block.Block blk = level().getBlockState(p).getBlock();
        if (blk instanceof CrewSeatBlock b) return b.role();
        if (blk instanceof com.yourname.radaraddon.tank.TankCommandSeatBlock) return CrewSeatAssign.ROLE_COMMANDER;
        return CrewSeatAssign.ROLE_OTHER;
    }

    /** User 11-24 (the hull camera at the seat's hatch): the seat's cell either side (ship frame on a ship); null before binding. */
    @Nullable
    public BlockPos seatCell() {
        return anchor();
    }

    /** User 11-24: the way the seat faces (its block's FACING; the vehicle's forward for a driver), north before binding. */
    public net.minecraft.core.Direction seatFacing() {
        BlockPos p = anchor();
        if (p == null) return net.minecraft.core.Direction.NORTH;
        BlockState s = level().getBlockState(p);
        if (s.getBlock() instanceof CrewSeatBlock) return s.getValue(CrewSeatBlock.FACING);
        if (s.getBlock() instanceof com.yourname.radaraddon.tank.TankCommandSeatBlock) return s.getValue(com.yourname.radaraddon.tank.TankStationBlock.FACING);
        return net.minecraft.core.Direction.NORTH;
    }

    /** The seat's cell: {@link #seatPos} on the server, the synced anchor on the client; null before binding. */
    @Nullable
    BlockPos anchor() {
        return seatPos != null ? seatPos : entityData.get(ANCHOR).orElse(null);
    }

    @Override
    public void tick() {
        super.tick();
        followTurret();
    }

    /**
     * User 11-18 ("炮塔一激活就掉下来了"): a crew seat on an active turret stays a real block in its built cell (turret_live tag,
     * TK-022) and the seat entity - with its rider - rides where the turret carries that cell now ({@link
     * com.yourname.radaraddon.turret.TurretFrames#point}), both sides every tick; stowed (or never on a turret) it is back at its
     * own cell. Coordinates are the seat's own (world or the ship's shipyard), as everywhere else for this entity.
     */
    void followTurret() {
        BlockPos a = anchor();
        if (a == null || !level().isLoaded(a)) return;
        Vec3 built = new Vec3(a.getX() + 0.5, a.getY() + CrewSeats.SEAT_ENTITY_Y, a.getZ() + 0.5);
        Vec3 to = com.yourname.radaraddon.turret.TurretFrames.point(level(), a, built, 1f);
        if (to.distanceToSqr(position()) > 1.0e-6) setPos(to.x, to.y, to.z);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        seatId = tag.hasUUID(K_ID) ? tag.getUUID(K_ID) : null;
        seatPos = tag.contains(K_POS, Tag.TAG_LONG) ? BlockPos.of(tag.getLong(K_POS)) : null;
        entityData.set(ANCHOR, java.util.Optional.ofNullable(seatPos));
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
        BlockPos p = anchor() != null ? anchor() : blockPosition();
        if (!level().isLoaded(p)) return otherwise;
        BlockState s = level().getBlockState(p);
        net.minecraft.core.Direction f;
        if (s.getBlock() instanceof CrewSeatBlock) f = s.getValue(CrewSeatBlock.FACING);
        else if (s.getBlock() instanceof com.yourname.radaraddon.tank.TankCommandSeatBlock) f = s.getValue(com.yourname.radaraddon.tank.TankStationBlock.FACING);
        else return otherwise;
        // user 11-18: on an active turret the seat faces where the turret has turned it (unchanged when not live)
        Vec3 d = com.yourname.radaraddon.turret.TurretFrames.direction(level(), p, Vec3.atLowerCornerOf(f.getNormal()), 1f);
        return d == null ? f.toYRot() : (float) Math.toDegrees(Math.atan2(-d.x, d.z));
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
