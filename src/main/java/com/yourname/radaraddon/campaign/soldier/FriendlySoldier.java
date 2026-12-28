package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * SOLDIER-4D2a (PL-022 4D2, ground part): a player's soldier (radaraddon:friendly_soldier) - the same brain as the campaign's,
 * on the FRIENDLY side: it works siege objectives or obeys a manual order (SoldierCommands), sees and fights the campaign's
 * soldiers only, and is spared only by its own side (players - its owner too - and the campaign hurt it). Rifleman or MG gunner
 * only (PL-022 #1). Saved with its chunk under three keys of its own (FsOwner, FsKind, FsHold); squad and member are given again
 * when it joins a level (FriendGroup). One without an owner (a /summon, a broken save) leaves at once. Never despawns, never
 * goes through a portal, drops nothing. Top-level class.
 */
public final class FriendlySoldier extends SoldierMob {
    static final String OWNER = "FsOwner", KIND = "FsKind", HOLD = "FsHold";
    /** SOLDIER-4B3 (card r1 approved): the way a held spot faces (degrees, Minecraft yaw); written only with FsHold. */
    static final String HOLD_YAW = "FsHoldYaw";

    /** Server: whose it is, its squad (FriendGroup's id, -1 = none) and place in it, its point. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> AIRBORNE =
        net.minecraft.network.syncher.SynchedEntityData.defineId(FriendlySoldier.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(AIRBORNE, false);
    }
    public boolean paratrooper() { return entityData.get(AIRBORNE); }
    void markParatrooper() { entityData.set(AIRBORNE, true); }

    CompoundTag savedMind;
    UUID owner;
    UUID logistics;
    Vec3 logisticsGoal;
    boolean logisticsRecall;
    // Siege garrisons share the player's side, but their squad register and lifetime belong to their point.
    UUID postGroup;
    int homeTown = -1, homeSector = -1;
    UUID groupId() { return postGroup == null ? owner : postGroup; }
    @Override public boolean shouldBeSaved() { return postGroup == null && logistics == null && super.shouldBeSaved(); }
    int squad = -1, member;
    double goalX, goalZ;
    private Vec3 marchPoint;
    private float facing=Float.NaN;
    private java.util.UUID measured;
    private int measuredStage;
    private long movedAt,lastRead;
    private double lastX,lastZ;
    public boolean radioStalled(java.util.UUID route,int stage,boolean travelling){
        long now=level().getGameTime();
        if(!route.equals(measured) || measuredStage!=stage || now-lastRead>40 || !travelling
            || Math.hypot(getX()-lastX,getZ()-lastZ)>1.5){
            measured=route;measuredStage=stage;lastX=getX();lastZ=getZ();movedAt=now;
        }
        lastRead=now;
        return now-movedAt>=120;
    }
    boolean inLine(){return Float.isFinite(facing) && marching();}
    public void lineUp(Vec3 point,long until,float yaw){
        if(meetingTransport())return;
        march(point,until,false);facing=yaw;
    }
    void turnToLine(){
        if(!inLine())return;
        float yaw=net.minecraft.util.Mth.approachDegrees(getYRot(),facing,16);
        setYRot(yaw);setYHeadRot(yaw);setYBodyRot(yaw);
    }
    private long marchUntil, pickupUntil;
    public void meetTransport(Vec3 point,long until) {
        facing=Float.NaN;marchPoint=point;marchUntil=pickupUntil=until;boarding=true;
    }
    public boolean busyTransport(){return meetingTransport() || boarding();}
    boolean meetingTransport(){
        return pickupUntil>0 && level().getGameTime()<=pickupUntil && !isPassenger();
    }
    private Vec3 interior;
    private RoomStep indoorStep;
    private boolean posted,lowPass,windowTrip;
    private java.util.UUID windowContact;
    public int windowAnimation(){return Byte.toUnsignedInt(entityData.get(DATA_FIRE));}
    public void visitingWindow(java.util.UUID contact){
        windowTrip=true;
        windowContact=contact;
    }
    boolean windowMoving(){return windowTrip && indoors() && !atWindow();}
    java.util.UUID windowContact(){return atWindow()?windowContact:null;}
    boolean underLintel(){return roomStep()!=null && lowPass;}
    public void walkRoom(RoomStep step,boolean watch,boolean crawl,long until){
        if(meetingTransport())return;
        throughDoor(new Vec3(step.x()+.5,step.y(),step.z()+.5),until);
        indoorStep=step;posted=watch;lowPass=crawl;
        if(watch){
            int[] spot=step.spot();
            facing=(float)Math.toDegrees(Math.atan2(-spot[3],spot[4]));
        }
    }
    RoomStep roomStep(){return indoors()?indoorStep:null;}
    public boolean atWindow(){return indoors() && posted && position().distanceToSqr(interior)<.25;}
    private long crossingUntil;
    public void crossThreshold(long until){crossingUntil=until;}
    boolean passingDoor(){return indoors() && crossingUntil>0 && level().getGameTime()<=crossingUntil;}
    public void throughDoor(Vec3 target,long until){
        if(meetingTransport())return;
        march(target,until,false);
        interior=target;indoorStep=null;posted=false;windowTrip=false;windowContact=null;
    }
    boolean indoors(){return interior!=null && interior==marchPoint && marching();}
    double indoorY(){return interior.y;}
    private boolean boarding;
    public void march(Vec3 point,long until,boolean approach) {
        if(meetingTransport())return;
        facing=Float.NaN;marchPoint=point; marchUntil=until; boarding=approach;
    }
    boolean marching() {
        return marchPoint!=null && (autonomous() || following && meetingTransport()) && !isPassenger() && level().getGameTime()<=marchUntil
            && squadData!=null && !squadData.skipPick(level().getGameTime());
    }
    boolean boarding(){return boarding && marching();}
    boolean hasGoal;
    // Only an explicit follow order tracks the player. Transient orders return to auto on reload.
    boolean following;
    Vec3 objective, localPost;
    boolean autonomous() { return !following && hold == null && attack == null; }
    public void clearMarch(){
        indoorStep=null;posted=windowTrip=false;windowContact=null;marchPoint=interior=null;crossingUntil=pickupUntil=marchUntil=0;boarding=false;facing=Float.NaN;
    }
    void resetOrder(boolean follow) {
        motion.cancel(this);
        clearMarch();
        following = follow;
        attack = objective = localPost = null;
        hold = null;
        catchingUp = false;
    }
    BlockPos hold;
    /** SOLDIER-4B3: the way it watches while holding (the owner's look at the hold order, owner -> point at the attack order). */
    float holdYaw;
    Vec3 attack;
    /** Over the owner's / the server's limit when it joined: does not think (FriendGroup). */
    boolean idle;
    /** Following and over 12 blocks from the owner (its path searches go first). */
    boolean catchingUp;
    /** Its squad's shared state (FriendGroup's), null while idle. */
    SoldierSquad squadData;

    int remoteId=-1;
    public FriendlySoldier(EntityType<? extends FriendlySoldier> type, Level level) {
        super(type, level);
        xpReward = 0;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(1, new SoldierBrainGoal(this));
    }

    // ---- SoldierBody (the player's side; its group is the owner's soldiers) ----

    @Override
    public PathfinderMob mob() {
        return this;
    }

    @Override
    public int side() {
        return SoldierSide.FRIENDLY;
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
        return marching()?marchPoint.x:goalX;
    }

    @Override
    public double goalZ() {
        return marching()?marchPoint.z:goalZ;
    }

    @Override
    public long stamp() {
        return SoldierSide.stamp(SoldierSide.FRIENDLY, 0);
    }

    @Override
    public SoldierGroup group() {
        return front!=null?front:FriendGroup.INSTANCE;
    }

    @Override
    public boolean followPriority() {
        return catchingUp;
    }

    @Override
    public Vec3 watchPoint(ServerLevel l) {
        float yaw;
        if (!following) yaw = holdYaw;
        else {
            net.minecraft.world.entity.player.Player p = owner == null ? null : l.getPlayerByUUID(owner);
            if (p == null || com.yourname.radaraddon.campaign.FilmMode.hidden(p)) return null;
            yaw = p.getYRot();
        }
        double a = Math.toRadians(yaw);
        return new Vec3(getX() - Math.sin(a) * 20, getEyeY(), getZ() + Math.cos(a) * 20);
    }

    public UUID owner() {
        return owner;
    }

    /** Spared only by its own side (PL-022 #3: players, its owner included, and the campaign's fire hurt it). */
    @Override
    protected boolean immuneTo(DamageSource source) {
        if (source == null) return false;
        Entity direct = source.getDirectEntity();
        int from = source.getEntity() instanceof SoldierBody b ? b.side() : direct instanceof SoldierBody d ? d.side() : SoldierSide.NONE;
        boolean stamped = direct != null && direct.getPersistentData().contains("CampaignSource");
        return SoldierSide.immune(SoldierSide.FRIENDLY, from, stamped);
    }

    // ---- saving (PL-022 #8: three keys of its own, nothing else) ----

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        SquadSave.store(this,tag);
        if (owner != null) tag.putUUID(OWNER, owner);
        if (paratrooper()) tag.putBoolean("FsPara", true);
        tag.putByte(KIND, (byte) SoldierKind.clamp(kind()));
        if (hold != null) tag.putLong(HOLD, hold.asLong());
        if (hold != null) tag.putFloat(HOLD_YAW, holdYaw);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (!isAddedToWorld()) entityData.set(AIRBORNE, tag.getBoolean("FsPara"));
        if(!isAddedToWorld())savedMind=tag.getCompound("SquadLife");
        UUID was = owner;
        owner = tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
        // an owner changed while in a level (/data merge): leave the old owner's register and squad, join the new one's
        if (front == null && was != null && !java.util.Objects.equals(was, owner) && level() instanceof ServerLevel l && isAddedToWorld()) {
            UUID now = owner;
            owner = was;
            FriendGroup.leave(this);
            owner = now;
            if (VS2ReflectionHelper.isLiveMinecraftLevel(l)) FriendGroup.join(this);
        }
        setKind(SoldierKind.clamp(tag.getByte(KIND)));
        resetOrder(false);
        hold = tag.contains(HOLD) ? BlockPos.of(tag.getLong(HOLD)) : null;
        // an older save: the body's way (Entity.load set yBodyRot from the saved yRot before this)
        holdYaw = tag.contains(HOLD_YAW) ? tag.getFloat(HOLD_YAW) : yBodyRot;
    }

    @Override
    public void tick() {
        if(front!=null && !front.valid(level().getGameTime())){discard();return;}
        super.tick();
        if(front!=null)return;
        // nobody's soldier (a /summon, a save without FsOwner): gone before it does anything
        if (!level().isClientSide && owner == null) discard();
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if(front!=null)return;
        if (level() instanceof ServerLevel l && VS2ReflectionHelper.isLiveMinecraftLevel(l)) FriendGroup.join(this);
    }

    @Override
    public void onRemovedFromWorld() {
        if (logistics != null && level() instanceof ServerLevel l && getRemovalReason() == RemovalReason.UNLOADED_TO_CHUNK)
            com.yourname.radaraddon.campaign.RegionOrders.remoteGroups(l).logistics.unloaded(l, this);
        if(front==null && postGroup!=null && level() instanceof ServerLevel l && getRemovalReason()==RemovalReason.UNLOADED_TO_CHUNK)
            com.yourname.radaraddon.campaign.RegionOrders.remoteGroups(l).parkPost(l,this);
        super.onRemovedFromWorld();
        if(front!=null)return;
        if (!level().isClientSide) FriendGroup.leave(this);
    }

    @Override
    public void die(DamageSource source) {
        SoldierFire.flush(this);   // SOLDIER-4B3: its pending burst lands first
        super.die(source);
        if(front!=null){front.down(this,source);return;}
        if (level() instanceof ServerLevel l) FriendGroup.down(this, source == null ? null : source.getEntity(), l.getGameTime());
    }

    /** Never despawns (it stays where it is when its chunk unloads: TK-018 #4). */
    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public void checkDespawn() {
    }

    @Override
    public boolean canBeLeashed(net.minecraft.world.entity.player.Player player) {
        return false;
    }

    /** Not through a portal (its owner's squad is per level). */
    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    /** No weapons or items (PL-022 #7: nothing to farm). */
    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
    }
}
