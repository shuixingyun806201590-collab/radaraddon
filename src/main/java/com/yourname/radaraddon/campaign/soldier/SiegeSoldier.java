package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;

/**
 * PL-016 S8 (D7): a campaign soldier (radaraddon:siege_soldier). Its own PathfinderMob with only its own goal (SoldierBrainGoal):
 * not a raider / illager / monster, so vanilla raids, villages, patrols and mob caps never pick it up (MobCategory.MISC, no Enemy
 * interface: iron golems and vanilla AI leave it alone). Spawned only by SiegeInfantry for a running siege; never saved to the
 * chunk (it vanishes on unload, no NBT of its own), and it discards itself as soon as its town's siege is no longer running.
 * Ignores damage from other soldiers and campaign-sourced rounds (friendly fire). Pose and kind ride vanilla entity data, so
 * no packet of this mod's is involved. Top-level class.
 */
public final class SiegeSoldier extends PathfinderMob implements SoldierBody {
    static final EntityDataAccessor<Byte> DATA_KIND = SynchedEntityData.defineId(SiegeSoldier.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Byte> DATA_POSE = SynchedEntityData.defineId(SiegeSoldier.class, EntityDataSerializers.BYTE);
    /** SOLDIER-4A: the last call-out (SoldierShout.encode: line << 24 | tick); appended after the others, 0 = none. */
    static final EntityDataAccessor<Integer> DATA_SHOUT = SynchedEntityData.defineId(SiegeSoldier.class, EntityDataSerializers.INT);
    /** SOLDIER-4A-S: shots fired (wraps; vanilla entity data, defined after the others): the client kicks the model back on a change. */
    static final EntityDataAccessor<Byte> DATA_FIRE = SynchedEntityData.defineId(SiegeSoldier.class, EntityDataSerializers.BYTE);
    /** Ticks after a hit that the brain counts as "under fire". */
    static final int HURT_MEMORY = 40;

    /** Server: the town slot (CampaignCitySiege slot; zone = slot % 4), squad and the squad member's point (target sector's seed, spread). */
    int town = -1, squad;
    /** SOLDIER-2: index in the squad (fireteam = member % 2; 0 is the MG). Server only, not saved. */
    int member;
    double goalX, goalZ;
    boolean hasGoal;
    int lastHurt = -1000;
    /** SOLDIER-4A: last hit that was not a blast (a soldier hit directly leaves a duck and fights). */
    int lastDirectHit = -1000;
    /** Client: pose clock for the renderer (SoldierPose.frame). */
    int clientPose, clientBefore;
    int clientChanged;
    /**
     * SOLDIER-4A-S client draw state (the renderer's, render thread; plain fields so a soldier tracked again starts clean): node
     * transforms last drawn and the blend's start snapshot (9 floats a node), the model last drawn, the pose change it saw, when
     * the blend started; drawn yaw, prone and crouch amounts, the last frame's age and gap; the last shot (entity tick) and the
     * kick it started from.
     */
    public float[] blendLast, blendFrom;
    public String blendModel;
    public int blendChanged = Integer.MIN_VALUE;
    public float blendAt, drawYaw, drawFlat, drawCrouch, drawKick, lastAge = Float.NaN, lastDt = -1;
    public int clientShotAt = -1000;
    public float clientKickFrom;

    public SiegeSoldier(EntityType<? extends SiegeSoldier> type, Level level) {
        super(type, level);
        xpReward = 5;
        if (getNavigation() instanceof GroundPathNavigation g) {
            g.setCanOpenDoors(true);
            g.setCanPassDoors(true);
            g.setCanFloat(true);
        }
        // streets, doors, stairs and steps; keep out of water and fire, never off a drop (vanilla max fall 3 at full health)
        setPathfindingMalus(BlockPathTypes.WATER, 8.0f);
        setPathfindingMalus(BlockPathTypes.WATER_BORDER, 4.0f);
        setPathfindingMalus(BlockPathTypes.DANGER_FIRE, 16.0f);
        setPathfindingMalus(BlockPathTypes.DAMAGE_FIRE, -1.0f);
        setPathfindingMalus(BlockPathTypes.LAVA, -1.0f);
        setPathfindingMalus(BlockPathTypes.POWDER_SNOW, -1.0f);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.30)
                .add(Attributes.FOLLOW_RANGE, 64.0)
                .add(Attributes.ARMOR, 2.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DATA_KIND, (byte) SoldierKind.RIFLE);
        entityData.define(DATA_POSE, (byte) SoldierPose.HOLD);
        entityData.define(DATA_SHOUT, 0);
        entityData.define(DATA_FIRE, (byte) 0);
    }

    @Override
    protected void registerGoals() {
        // called from Mob's constructor: the goal reads the kind lazily (set before the soldier is added to the level)
        goalSelector.addGoal(1, new SoldierBrainGoal(this));
    }

    @Override
    public int kind() {
        return SoldierKind.clamp(entityData.get(DATA_KIND));
    }

    void setKind(int kind) {
        entityData.set(DATA_KIND, (byte) SoldierKind.clamp(kind));
    }

    public int pose() {
        return SoldierPose.clamp(entityData.get(DATA_POSE));
    }

    @Override
    public void setSoldierPose(int pose) {
        byte b = (byte) SoldierPose.clamp(pose);
        if (entityData.get(DATA_POSE) != b) entityData.set(DATA_POSE, b);
    }

    /** SOLDIER-4A: says a line (server; the squad's rate is checked by the caller). Debug log behind -Dradaraddon.soldier.debug=true. */
    @Override
    public void shout(int line, long now) {
        entityData.set(DATA_SHOUT, SoldierShout.encode(line, now));
        if (DEBUG) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] shout {} by {} town {} squad {}", SoldierShout.KEYS[SoldierShout.clamp(line)], getId(), town, squad);
        net.minecraft.sounds.SoundEvent sound = line == SoldierShout.CONTACT || line == SoldierShout.SUPPRESS || line == SoldierShout.FLANK
                ? net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_GENERIC
                : line == SoldierShout.DRONE || line == SoldierShout.ARTY ? net.minecraft.sounds.SoundEvents.NOTE_BLOCK_HAT.value() : null;
        if (sound != null) level().playSound(null, getX(), getEyeY(), getZ(), sound, net.minecraft.sounds.SoundSource.HOSTILE, 0.6f, 1.0f);
    }

    static final boolean DEBUG = Boolean.getBoolean("radaraddon.soldier.debug");

    /** SOLDIER-4A-S: a round, rocket or missile left this soldier's weapon (server): the clients see the model kick. */
    @Override
    public void fired() {
        entityData.set(DATA_FIRE, (byte) (entityData.get(DATA_FIRE) + 1));
    }

    /** Client: the current call-out code (renderer). */
    public int shoutCode() {
        return entityData.get(DATA_SHOUT);
    }

    @Override
    public boolean hitDirectlySince(int ticks) {
        return tickCount - lastDirectHit < ticks;
    }

    // ---- SOLDIER-4D1: SoldierBody (the campaign's side; its group is the town) ----

    @Override
    public PathfinderMob mob() {
        return this;
    }

    @Override
    public int side() {
        return SoldierSide.ENEMY;
    }

    @Override
    public int squad() {
        return squad;
    }

    @Override
    public int member() {
        return member;
    }

    @Override
    public boolean hasGoal() {
        return hasGoal;
    }

    @Override
    public double goalX() {
        return goalX;
    }

    @Override
    public double goalZ() {
        return goalZ;
    }

    @Override
    public long stamp() {
        return SoldierSide.stamp(SoldierSide.ENEMY, town);
    }

    @Override
    public SoldierGroup group() {
        return SiegeGroup.INSTANCE;
    }

    public int town() {
        return town;
    }

    /** SOLDIER-4A-S (harness, read only): what the renderer drew this frame. */
    public float[] drawnNodes() {
        return blendLast;
    }

    public float drawnYaw() {
        return drawYaw;
    }

    public float drawnFlat() {
        return drawFlat;
    }

    public float drawnCrouch() {
        return drawCrouch;
    }

    public float drawnKick() {
        return drawKick;
    }

    public float drawnDt() {
        return lastDt;
    }

    public int shotAt() {
        return clientShotAt;
    }

    /** Client pose clock (renderer): pose now, pose before the last change, entity tick of that change. */
    public int clientPose() {
        return clientPose;
    }

    public int clientBefore() {
        return clientBefore;
    }

    public int clientChanged() {
        return clientChanged;
    }

    @Override
    public boolean recentlyHurt() {
        return tickCount - lastHurt < HURT_MEMORY;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        // SOLDIER-4A-S: a shot (not the value that came with the spawn): kick from wherever the last kick is now
        if (key == DATA_FIRE && level().isClientSide && SoldierBlend.shot(tickCount)) {
            clientKickFrom = SoldierBlend.kick(tickCount - clientShotAt, clientKickFrom);
            clientShotAt = tickCount;
        }
        if (key == DATA_POSE && level().isClientSide) {
            int now = pose();
            if (now != clientPose) {
                clientBefore = clientPose;
                clientPose = now;
                clientChanged = tickCount;
            }
        }
    }

    /** SOLDIER-3: a fallen soldier tells its squad where its killer was (squad mates nearby trade it). */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel l) SiegeInfantry.down(this, source == null ? null : source.getEntity(), l.getGameTime());
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (friendly(source)) return false;
        boolean hit = super.hurt(source, amount);
        if (hit) lastHurt = tickCount;
        // SOLDIER-4A: "hit directly" = by someone (a shot, a blade), not a blast, a fall, fire or a cactus
        if (hit && !source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) && (source.getEntity() != null || source.getDirectEntity() != null)) lastDirectHit = tickCount;
        return hit;
    }

    /** Fire from the campaign's own side: another soldier (its rounds or its missile), or a round stamped CampaignSource. */
    static boolean friendly(DamageSource source) {
        if (source == null) return false;
        // SOLDIER-4D1: the rule is SoldierSide.immune (for this ENEMY target: a soldier of ours, or a stamped round - as before)
        Entity direct = source.getDirectEntity();
        int from = source.getEntity() instanceof SoldierBody b ? b.side() : direct instanceof SoldierBody d ? d.side() : SoldierSide.NONE;
        boolean stamped = direct != null && direct.getPersistentData().contains("CampaignSource");
        return SoldierSide.immune(SoldierSide.ENEMY, from, stamped);
    }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel l && tickCount % 20 == 7 && !SiegeInfantry.wanted(l, this)) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.debug("[Siege] soldier {} of town {} leaves: its town is no longer besieged", getId(), town);
            discard();
        }
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (level() instanceof ServerLevel l && VS2ReflectionHelper.isLiveMinecraftLevel(l)) SiegeInfantry.joined(this);
    }

    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        if (!level().isClientSide) SiegeInfantry.left(this);
    }

    /** Never written to the chunk: a soldier only lives while its siege runs (no NBT, no SavedData). */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    /** Vanilla despawning is off; SiegeInfantry decides (tick above). */
    @Override
    public void checkDespawn() {
    }

    @Override
    public boolean canBeLeashed(net.minecraft.world.entity.player.Player player) {
        return false;
    }
}
