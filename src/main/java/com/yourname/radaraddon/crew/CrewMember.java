package com.yourname.radaraddon.crew;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * CREW-P1: our crew member ({@code radaraddon:crew_member}, card 3.1). A real entity only so it can die and be seen (user
 * 11-17 D1): it drives, aims and fires nothing (P2+ is virtual). 20 health, ordinary mob outside a vehicle (user D5), saved.
 * New NBT keys: {@code CrewOwner} (UUID), {@code CrewState} (FOLLOW / IDLE only), CREW-UI1 {@code CrewHold} (long block pos:
 * hold / go-to point; missing = follow). Seated state comes back through the riding link; a boarding order is never saved.
 * Synced (CREW-UI1, only added): the owner (the client opens the command wheel only on its own crew) and the order byte (the
 * wheel's centre). Never despawns. Top-level.
 */
public class CrewMember extends PathfinderMob {
    public static final String K_OWNER = "CrewOwner", K_STATE = "CrewState", K_HOLD = "CrewHold";
    /** CREW-P1b: what the body is doing on a hull route (synced for the model, never saved). */
    public static final byte ACT_NONE = CrewMoves.P_NONE, ACT_CLIMB = CrewMoves.P_REACH;
    static final net.minecraft.network.syncher.EntityDataAccessor<Byte> ROUTE_ACT =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CrewMember.class, net.minecraft.network.syncher.EntityDataSerializers.BYTE);
    static final net.minecraft.network.syncher.EntityDataAccessor<java.util.Optional<UUID>> OWNER_ID =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CrewMember.class, net.minecraft.network.syncher.EntityDataSerializers.OPTIONAL_UUID);
    static final net.minecraft.network.syncher.EntityDataAccessor<Byte> ORDER =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CrewMember.class, net.minecraft.network.syncher.EntityDataSerializers.BYTE);

    @Nullable private UUID owner;
    private int state = CrewBoardState.FOLLOW;
    /** CREW-UI1: hold / go-to point (world block); null = follow the owner. */
    @Nullable private net.minecraft.core.BlockPos holdAt;

    public CrewMember(EntityType<? extends CrewMember> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(ROUTE_ACT, ACT_NONE);
        entityData.define(OWNER_ID, java.util.Optional.empty());
        entityData.define(ORDER, CrewCommandRules.ORDER_FOLLOW);
    }

    /** The owner as the client sees it (synced). */
    @Nullable
    public UUID syncedOwner() {
        return entityData.get(OWNER_ID).orElse(null);
    }

    /** CREW-UI1: follow / hold / go-to (synced, for the command wheel's centre). */
    public byte order() {
        return entityData.get(ORDER);
    }

    @Nullable
    public net.minecraft.core.BlockPos holdAt() {
        return holdAt;
    }

    /** Hold at / go to {@code at} ({@code order} = hold or go-to); null = follow the owner again. */
    public void setHold(@Nullable net.minecraft.core.BlockPos at, byte order) {
        holdAt = at == null ? null : at.immutable();
        entityData.set(ORDER, at == null ? CrewCommandRules.ORDER_FOLLOW : order);
    }

    public byte routeAct() {
        return entityData.get(ROUTE_ACT);
    }

    public void setRouteAct(byte a) {
        if (entityData.get(ROUTE_ACT) != a) entityData.set(ROUTE_ACT, a);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new CrewBoardGoal(this));
        goalSelector.addGoal(2, new CrewFollowGoal(this));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        entityData.set(OWNER_ID, java.util.Optional.ofNullable(owner));
    }

    public int crewState() {
        return isPassenger() && getVehicle() instanceof CrewSeatEntity ? CrewBoardState.SEATED : state;
    }

    void setCrewState(int s) {
        state = s;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return !isPassenger() && super.isPushable();
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID(K_OWNER, owner);
        tag.putByte(K_STATE, (byte) CrewBoardState.saveState(state));
        if (holdAt != null) tag.putLong(K_HOLD, holdAt.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setOwner(tag.hasUUID(K_OWNER) ? tag.getUUID(K_OWNER) : null);
        state = CrewBoardState.loadState(tag.getByte(K_STATE));
        setHold(tag.contains(K_HOLD, net.minecraft.nbt.Tag.TAG_LONG) ? net.minecraft.core.BlockPos.of(tag.getLong(K_HOLD)) : null, CrewCommandRules.ORDER_HOLD);
    }
}
