package com.yourname.radaraddon.para;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * PA-1 (card 3.1): the paratrooper ({@code radaraddon:paratrooper}). A real entity so it can die and be seen; it follows the
 * player who spawned / ordered it, walks to a plane on {@code board} ({@link ParaBoardGoal}: the world leg) and is carried
 * through the cabin by a {@link ParaCarrierEntity} ({@link ParaBoarding}: the cabin leg). Wears the T-5 pack (PC-6 item
 * {@code radaraddon:parachute}) in the chest slot - never dropped (R16); hooking up and jumping are PA-2. Saved; new optional
 * NBT keys {@code ParaOwner} (UUID), {@code ParaState} (IDLE / FOLLOW; BOARDING is transient and saves as FOLLOW, SEATED comes
 * back through the riding link). Never despawns. Top-level.
 */
public class ParatrooperEntity extends PathfinderMob {
    public static final String K_OWNER = "ParaOwner", K_STATE = "ParaState";
    public static final int IDLE = 0, FOLLOW = 1, BOARDING = 2, SEATED = 3;

    /** PA-3 (card 3.1): the synced jump act (ParaJumpAct.*), not saved; {@code jumpActSince} = server tick it was set. */
    static final net.minecraft.network.syncher.EntityDataAccessor<Byte> JUMP_ACT =
            net.minecraft.network.syncher.SynchedEntityData.defineId(ParatrooperEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BYTE);

    @Nullable private UUID owner;
    private int state = FOLLOW;
    private long jumpActSince = Long.MIN_VALUE;
    /** Client, walk animation (ParaWalkAnim): the carrier he rode last tick (entity id, -1 none) and its shipyard x / z then. */
    private int strideCarrier = -1;
    private double strideX, strideZ;

    public ParatrooperEntity(EntityType<? extends ParatrooperEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        // T-5 pack (PC-6) looked up by id: no compile-time link into parachute/* (card 3.5: parachute/* untouched)
        net.minecraft.world.item.Item pack = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation("radaraddon", "parachute"));
        if (pack != null && pack != net.minecraft.world.item.Items.AIR) setItemSlot(EquipmentSlot.CHEST, new ItemStack(pack));
        setDropChance(EquipmentSlot.CHEST, 0F);                     // R16: the pack never drops
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new ParaBoardGoal(this));
        goalSelector.addGoal(2, new ParaFollowGoal(this));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(JUMP_ACT, ParaJumpAct.NONE);
    }

    /** PA-3: the jump act now (ParaJumpAct.*), synced to clients. */
    public byte jumpAct() {
        return entityData.get(JUMP_ACT);
    }

    /** Server tick the current jump act was set (Long.MIN_VALUE: never this session). */
    public long jumpActSince() {
        return jumpActSince;
    }

    /** PA-3 (server): sets the jump act, only when it changes (its start tick is kept). */
    public void setJumpAct(byte act) {
        if (!ParaJumpAct.valid(act) || entityData.get(JUMP_ACT) == act) return;
        entityData.set(JUMP_ACT, act);
        jumpActSince = level().getGameTime();
        // container 11-18: set at the server tick's END the byte waited for the next tick's entity sync and reached the client
        // 2-3 ticks late (acceptance 6 asks <= 2); sent now to those tracking him (the next sync sends it once more: harmless)
        if (level() instanceof net.minecraft.server.level.ServerLevel sl)
            sl.getChunkSource().broadcast(this, new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(getId(),
                    java.util.List.of(net.minecraft.network.syncher.SynchedEntityData.DataValue.create(JUMP_ACT, act))));
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
    }

    public int paraState() {
        if (getVehicle() instanceof com.yourname.radaraddon.crew.CrewSeatEntity) return SEATED;
        if (getVehicle() instanceof ParaCarrierEntity || ParaBoarding.has(getUUID())) return BOARDING;
        return state;
    }

    public void setParaState(int s) {
        state = s == IDLE ? IDLE : FOLLOW;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return !isPassenger() && !ParaJumpAct.holdsGround(jumpAct()) && super.isPushable();
    }

    /**
     * PA-3 (user 11-18: no footsteps in the plane): vanilla feeds this his own position change during his tick, always 0 for a
     * rider (he is put on his vehicle after it). On the client, riding a cabin carrier, the carrier's walk along the cabin floor
     * this tick (shipyard coordinates: the plane's flight left out) drives the legs instead (ParaWalkAnim).
     */
    @Override
    protected void updateWalkAnimation(float moved) {
        if (level().isClientSide && getVehicle() instanceof ParaCarrierEntity c) {
            float s = c.getId() == strideCarrier ? ParaWalkAnim.stride(strideX, strideZ, c.getX(), c.getZ()) : 0F;
            strideCarrier = c.getId();
            strideX = c.getX();
            strideZ = c.getZ();
            moved = s;
        } else {
            strideCarrier = -1;
        }
        super.updateWalkAnimation(moved);
    }

    @Override
    public void tick() {
        super.tick();
        if (!awaitingSquad || level().isClientSide || !isAlive() || tickCount < retryAt
                || isPassenger() || !onGround() || state == BOARDING || state == SEATED
                || ParaRally.busy(getUUID()) || ParaBoarding.get(getUUID()) != null) return;
        retryAt = tickCount + 100;
        if (com.yourname.radaraddon.campaign.soldier.FriendGroup.enlist(this)) {
            ParaJumps.log("player jumper %s joined owner %s on ground", getUUID(), owner);
        } else if (!reportedWait) {
            reportedWait = true;
            ParaJumps.log("player jumper %s waiting for ground squad room for owner %s", getUUID(), owner);
        }
    }

    private boolean awaitingSquad, reportedWait;
    private int retryAt;

    // City drops have the same lifetime as an unsaved siege soldier.
    private boolean cityDrop,cityLanded;
    public void cityDrop(){cityDrop=true;}
    public boolean cityLanded(){return cityLanded;}
    @Override public boolean shouldBeSaved(){return !cityDrop && super.shouldBeSaved();}

    void landedForOwner() {
        if(cityDrop){cityLanded=true;return;}
        if (owner != null && getTags().stream().noneMatch(k -> k.startsWith("radaraddon_pa4_site_")))
            awaitingSquad = true;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        if (awaitingSquad) tag.putBoolean("ParaAwaitSquad", true);
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID(K_OWNER, owner);
        tag.putByte(K_STATE, (byte) (state == IDLE ? IDLE : FOLLOW));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        owner = tag.hasUUID(K_OWNER) ? tag.getUUID(K_OWNER) : null;
        awaitingSquad = false;
        if (tag.getBoolean("ParaAwaitSquad")) landedForOwner();
        state = tag.getByte(K_STATE) == IDLE ? IDLE : FOLLOW;
    }

    /**
     * Getting on / off a carrier he jumps between a world point and a shipyard point (millions of blocks): the client's 3-step
     * position lerp would slide him through nonsense points in between (container probe 11-17: a frame drawn 4.6e6 blocks off).
     * A jump that far is taken at once.
     */
    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        if (distanceToSqr(x, y, z) > 64 * 64) {
            setPos(x, y, z);
            xo = xOld = x;
            yo = yOld = y;
            zo = zOld = z;
            steps = 1;
        }
        super.lerpTo(x, y, z, yRot, xRot, steps, teleport);
    }
}
