package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/**
 * PL-016 S8 (D7): a campaign soldier (radaraddon:siege_soldier). Its own PathfinderMob with only its own goal (SoldierBrainGoal):
 * not a raider / illager / monster, so vanilla raids, villages, patrols and mob caps never pick it up (MobCategory.MISC, no Enemy
 * interface: iron golems and vanilla AI leave it alone). Spawned only by SiegeInfantry for a running siege; never saved to the
 * chunk (it vanishes on unload, no NBT of its own), and it discards itself as soon as its town's siege is no longer running.
 * Ignores damage from other soldiers and campaign-sourced rounds (friendly fire). Pose and kind ride vanilla entity data, so
 * no packet of this mod's is involved. SOLDIER-4D2a: the parts every soldier shares (entity data, pose clock, draw state, hurt
 * bookkeeping, pathing, attributes) moved verbatim to SoldierMob. Top-level class.
 */
public final class SiegeSoldier extends SoldierMob {
    /** Server: the town slot (CampaignCitySiege slot; zone = slot % 4), squad and the squad member's point (target sector's seed, spread). */
    int town = -1, squad;
    /** SOLDIER-2: index in the squad (fireteam = member % 2; 0 is the MG). Server only, not saved. */
    int member;
    double goalX, goalZ;
    boolean hasGoal;
    /** SOLDIER-4B1: its last own sighting of an enemy and when (the squad's fall-back direction). Not saved. */
    net.minecraft.world.phys.Vec3 seen;
    long seenAt = Long.MIN_VALUE / 2;

    public SiegeSoldier(EntityType<? extends SiegeSoldier> type, Level level) {
        super(type, level);
        xpReward = 5;
    }

    @Override
    protected void registerGoals() {
        // called from Mob's constructor: the goal reads the kind lazily (set before the soldier is added to the level)
        goalSelector.addGoal(1, new SoldierBrainGoal(this));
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

    /** SOLDIER-3: a fallen soldier tells its squad where its killer was (squad mates nearby trade it). */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel l) SiegeInfantry.down(this, source == null ? null : source.getEntity(), l.getGameTime());
    }

    /** SOLDIER-4D2a: the hurt rule SoldierMob applies - the campaign's friendly fire, as before. */
    @Override
    protected boolean immuneTo(DamageSource source) {
        return friendly(source);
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

    @Override
    public void ownSighting(net.minecraft.world.phys.Vec3 at, long tick) {
        seen = at;
        seenAt = tick;
    }

    @Override
    public net.minecraft.world.phys.Vec3 threat() {
        return seen;
    }

    @Override
    public long threatAt() {
        return seenAt;
    }
}
