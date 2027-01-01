package com.yourname.radaraddon.campaign.soldier;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.BlockPathTypes;

/**
 * SOLDIER-4D2a: what every soldier entity shares, moved verbatim out of SiegeSoldier - kind / pose / call-out / shots on vanilla
 * entity data (same four, same order: no packet of this mod's), the client pose clock and SOLDIER-4A-S draw state, hurt
 * bookkeeping (who it is immune to is the subclass's: {@link #immuneTo}), street pathing and the attributes. The campaign's
 * soldier (SiegeSoldier, ENEMY) and the player's (FriendlySoldier, FRIENDLY) extend it; everything the 4D1 contracts pin about
 * the campaign's soldier stays in SiegeSoldier. Top-level class (project rule).
 */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="radaraddon")
public abstract class SoldierMob extends PathfinderMob implements SoldierBody {
    /** The default bounding-box scale culls a soldier at about 67 blocks before the far LOD can draw. */
    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSq) {
        return SoldierLod.drawn(distanceSq);
    }

    FrontPlatoon front;
    public final boolean onFront(){return front!=null && front.valid(level().getGameTime());}
    FrontMarch frontMarch;
    long roundReady;
    SoldierRain rainCache;
    long nextArmorMove;
    int obstructed;
    public final SoldierMotion motion=new SoldierMotion();
    private static final EntityDataAccessor<Byte> KIT=SynchedEntityData.defineId(SoldierMob.class,EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Long> MOUNT=SynchedEntityData.defineId(SoldierMob.class,EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> SWAP=SynchedEntityData.defineId(SoldierMob.class,EntityDataSerializers.LONG);
    // New field equipment rides the existing byte. Keep it out of gun model and reload tables.
    public int kit(){int id=entityData.get(KIT);return id<SquadTemplate.BEACON?id:0;}
    public boolean beaconOperator(){return entityData.get(KIT)==SquadTemplate.BEACON;}
    public boolean smokeOperator(){return entityData.get(KIT)==SquadTemplate.SMOKE;}
    public boolean spiderHerder(){int id=entityData.get(KIT);return id==SquadTemplate.BEACON || id==SquadTemplate.HERDER;}
    public boolean ashFogWalker(){int id=entityData.get(KIT);return id==SquadTemplate.SMOKE || id==SquadTemplate.ASH;}
    boolean bionicKit(){return entityData.get(KIT)>=SquadTemplate.BEACON;}
    private BionicField bionic;
    BionicField bionic(){
        if(bionic==null)bionic=new BionicField();
        return bionic;
    }
    public long mountTime(){return entityData.get(MOUNT);}
    public long swapTime(){return entityData.get(SWAP);}
    void equip(SquadTemplate template,int index){
        if(template==null)return;
        int k=template.equipment(index);
        entityData.set(KIT,(byte)k);
        if(template==SquadTemplate.BREACH){
            var max=getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if(max!=null){max.setBaseValue(Math.max(30,max.getBaseValue()));setHealth(getMaxHealth());}
        }
    }
    void setup(long now,boolean ready){
        long since=mountTime();
        if(ready && since<=0)entityData.set(MOUNT,since==0?Math.max(1,now):Math.max(1L,now-Math.max(0,40-since-now)));
        if(!ready && since>0)entityData.set(MOUNT,-Math.max(1L,now-Math.max(0,40+since-now)));
    }
    void swap(long now){entityData.set(SWAP,now);}
    static final EntityDataAccessor<Byte> DATA_KIND = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.BYTE);
    static final EntityDataAccessor<Byte> DATA_POSE = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.BYTE);
    /** SOLDIER-4A: the last call-out (SoldierShout.encode: line << 24 | tick); appended after the others, 0 = none. */
    static final EntityDataAccessor<Integer> DATA_SHOUT = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.INT);
    /** SOLDIER-4A-S: shots fired (wraps; vanilla entity data, defined after the others): the client kicks the model back on a change. */
    static final EntityDataAccessor<Byte> DATA_FIRE = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.BYTE);
    /** INF-GRENADE: appended vanilla data slots. Campaign protocol 19 requires matching clients. */
    static final EntityDataAccessor<Long> DATA_GRENADE_START = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.LONG);
    static final EntityDataAccessor<Boolean> DATA_GRENADE_RELEASED = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Byte> DATA_GRENADE_AMMO = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DATA_OUTFIT = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Long> SMOKE_START = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> SMOKE_RELEASED = SynchedEntityData.defineId(SoldierMob.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> DATA_BLEEDING=SynchedEntityData.defineId(SoldierMob.class,EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> DATA_DAZED_UNTIL=SynchedEntityData.defineId(SoldierMob.class,EntityDataSerializers.LONG);
    long bleedUntil;
    private long downGraceUntil;
    private DamageSource woundSource;
    boolean smokeSpent, smokeReserved;
    net.minecraft.world.phys.Vec3 smokeAim;
    void smokeStart(long now, net.minecraft.world.phys.Vec3 point) {
        smokeAim = point;
        entityData.set(SMOKE_RELEASED, false);
        entityData.set(SMOKE_START, now);
    }
    void smokeEnd(boolean thrown) {
        entityData.set(SMOKE_RELEASED, thrown);
        if (!thrown) entityData.set(SMOKE_START, -1L);
    }
    public boolean smoking() {
        long start = entityData.get(SMOKE_START);
        return start >= 0 && level().getGameTime() - start < SoldierGrenadePose.LENGTH;
    }
    private SoldierGrenadeState grenadeState;
    long dazedUntil;

    /** Absolute game tick. The initial entity snapshot includes an ongoing stun for new trackers. */
    public long dazeEnd() { return entityData.get(DATA_DAZED_UNTIL); }

    void daze(long now, int ticks) {
        if (ticks <= 0) return;
        dazedUntil = Math.max(dazedUntil, now + ticks);
        entityData.set(DATA_DAZED_UNTIL,dazedUntil);
        traverse.stop();
        if (smoking()) smokeEnd(false);
        for (var goal : goalSelector.getAvailableGoals()) {
            if (goal.getGoal() instanceof SoldierBrainGoal brain) brain.interruptFlash(now);
        }
    }

    /** Ticks after a hit that the brain counts as "under fire". */
    static final int HURT_MEMORY = 40;

    int lastHurt = -1000;
    /** SOLDIER-4B3: hits on another soldier added up (made on first use: registerGoals runs before field initialisers). Not saved. */
    private SoldierBurst burst;
    /** SOLDIER-4B1 (moved here by 4B3 for the player's soldiers too): the last own sighting of an enemy and when. Not saved. */
    net.minecraft.world.phys.Vec3 seen;
    long seenAt = Long.MIN_VALUE / 2;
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
    /** SOLDIER-ANIM: the layered rig's client state (null until the sample draws this soldier). */
    public SoldierRigState rig;

    protected SoldierMob(EntityType<? extends SoldierMob> type, Level level) {
        super(type, level);
        moveControl = new SoldierMoveControl(this);   // SOLDIER-ANIM-P: vanilla plus a peek's straight slide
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
                .add(ForgeMod.STEP_HEIGHT_ADDITION.get(), 0.25)
                .add(Attributes.ARMOR, 2.0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(KIT,(byte)0);
        entityData.define(MOUNT,0L);
        entityData.define(SWAP,-1000L);
        entityData.define(DATA_KIND, (byte) SoldierKind.RIFLE);
        entityData.define(DATA_POSE, (byte) SoldierPose.HOLD);
        entityData.define(DATA_SHOUT, 0);
        entityData.define(DATA_FIRE, (byte) 0);
        entityData.define(SMOKE_START, -1L);
        entityData.define(SMOKE_RELEASED, false);
        entityData.define(DATA_GRENADE_START, -1L);
        entityData.define(DATA_GRENADE_RELEASED, false);
        entityData.define(DATA_GRENADE_AMMO, (byte) -1);
        entityData.define(DATA_OUTFIT, (byte) -1);
        entityData.define(DATA_BLEEDING,false);
        entityData.define(DATA_DAZED_UNTIL,0L);
    }

    public int outfit() { return SoldierOutfit.valid(entityData.get(DATA_OUTFIT)); }

    void dress(int member, boolean airborne, boolean mechanized) {
        int id = SoldierOutfit.select(kind(), grenadier(), member, airborne, mechanized, getUUID().hashCode());
        entityData.set(DATA_OUTFIT, (byte) id);
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!(level() instanceof net.minecraft.server.level.ServerLevel l)
                || !com.yourname.radaraddon.vs2.VS2ReflectionHelper.isLiveMinecraftLevel(l)) return;
        if (entityData.get(DATA_OUTFIT) < 0) {
            boolean airborne = this instanceof FriendlySoldier f && f.paratrooper();
            dress(member(), airborne, hasGrenadeKit());
        }
        boolean bundle=kind()==SoldierKind.RPG;
        if (!isAlive() || !bundle && (kind()!=SoldierKind.RIFLE || grenadier() || !SoldierOutfit.mobile(outfit()))
                || !getOffhandItem().isEmpty() && !(bundle && getOffhandItem().is(SoldierContent.KIT_PROP))
                || entityData.get(DATA_GRENADE_AMMO) == 0) return;
        var item = bundle ? SoldierContent.AT_BUNDLE
                : outfit()/2==SoldierOutfit.SPECIAL ? SoldierContent.FLASH_PROP : SoldierContent.KIT_PROP;
        if (item == null) return;
        var slot = net.minecraft.world.entity.EquipmentSlot.OFFHAND;
        setItemSlot(slot, new net.minecraft.world.item.ItemStack(item));
        setDropChance(slot, 0f);
        grenadeState();
    }

    public boolean hasFlash() {
        return SoldierContent.FLASH_PROP != null && getOffhandItem().is(SoldierContent.FLASH_PROP);
    }

    public boolean hasBundle(){
        return kind()==SoldierKind.RPG && SoldierContent.AT_BUNDLE!=null && getOffhandItem().is(SoldierContent.AT_BUNDLE);
    }

    public boolean hasGrenadeKit() {
        return hasBundle() || hasFlash() || (SoldierContent.KIT_PROP != null && getOffhandItem().is(SoldierContent.KIT_PROP));
    }

    public int grenadesLeft() { return Math.max(0, entityData.get(DATA_GRENADE_AMMO)); }

    public boolean grenadeThrowActive() {
        long start = smoking() ? entityData.get(SMOKE_START) : entityData.get(DATA_GRENADE_START);
        return isAlive() && start >= 0 && level().getGameTime() - start < SoldierGrenadePose.LENGTH;
    }

    public float grenadeThrowAge(float partial) {
        long start = smoking() ? entityData.get(SMOKE_START) : entityData.get(DATA_GRENADE_START);
        return start < 0 ? 0 : (float) Math.max(0, Math.min(SoldierGrenadePose.LENGTH,
                level().getGameTime() - start + partial));
    }

    public boolean grenadeReleased() { return entityData.get(smoking() ? SMOKE_RELEASED : DATA_GRENADE_RELEASED); }

    SoldierGrenadeState grenadeState() {
        if (grenadeState == null) grenadeState = new SoldierGrenadeState();
        if (grenadeState.provision(hasGrenadeKit())) syncGrenadeState();
        return grenadeState;
    }

    void syncGrenadeState() {
        if (grenadeState == null || level().isClientSide) return;
        entityData.set(DATA_GRENADE_START, grenadeState.started());
        entityData.set(DATA_GRENADE_RELEASED, grenadeState.released());
        entityData.set(DATA_GRENADE_AMMO, (byte) grenadeState.ammo());
        if (grenadeState.ammo() == 0 && hasGrenadeKit())
            setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.item.ItemStack.EMPTY);
    }

    @Override
    public void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        SoldierGrenadeState state = grenadeState();
        super.addAdditionalSaveData(tag);
        if (bleedingOut()) {
            tag.putLong("BleedUntil",bleedUntil);
            tag.putLong("DownGraceUntil",downGraceUntil);
        }
        tag.putByte("FieldKit",entityData.get(KIT));
        if(roundReady>level().getGameTime())tag.putLong("AtReady92",roundReady);
        tag.putLong("KitSwap",swapTime());
        if (entityData.get(DATA_OUTFIT) >= 0) tag.putString("InfantryOutfit", SoldierOutfit.name(outfit()));
        if (state.ammo() >= 0) tag.putInt("InfantryGrenades", state.ammo());
        tag.putBoolean(SquadSmoke.SPENT, smokeSpent);
        tag.putInt("InfantryGrenadeCooldown", state.remainingCooldown(level().getGameTime()));
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        bleedUntil=tag.getLong("BleedUntil");
        downGraceUntil=tag.getLong("DownGraceUntil");
        entityData.set(DATA_BLEEDING,bleedUntil>0);
        if (bleedingOut()) setSoldierPose(SoldierPose.DOWNED);
        roundReady=tag.getLong("AtReady92");
        byte kit=tag.getByte("FieldKit");
        if(kit>=1 && kit<=SquadTemplate.ASH)entityData.set(KIT,kit);
        if(tag.contains("KitSwap"))entityData.set(SWAP,tag.getLong("KitSwap"));
        if (grenadeState == null) grenadeState = new SoldierGrenadeState();
        entityData.set(DATA_OUTFIT, (byte) SoldierOutfit.find(tag.getString("InfantryOutfit")));
        smokeSpent = tag.getBoolean(SquadSmoke.SPENT);
        grenadeState.restore(tag.contains("InfantryGrenades", net.minecraft.nbt.Tag.TAG_INT)
                ? tag.getInt("InfantryGrenades") : -1, tag.getInt("InfantryGrenadeCooldown"), level().getGameTime());
        grenadeState.provision(hasGrenadeKit());
        syncGrenadeState();
    }

    @Override
    public int kind() {
        return MotorSquad.baseKind(roleId());
    }

    public int roleId() {
        return entityData.get(DATA_KIND);
    }

    public boolean grenadier() {
        return roleId()==MotorSquad.GRENADIER;
    }

    void setKind(int kind) {
        entityData.set(DATA_KIND, (byte) (kind==MotorSquad.GRENADIER ? kind : SoldierKind.clamp(kind)));
    }

    public int pose() {
        return SoldierPose.clamp(entityData.get(DATA_POSE));
    }

    @Override
    public void setSoldierPose(int pose) {
        if (bleedingOut()) pose=SoldierPose.DOWNED;
        byte b = (byte) SoldierPose.clamp(pose);
        if (entityData.get(DATA_POSE) == b) return;
        EntityDimensions wanted = SoldierTraverse.size(b==SoldierPose.DOWNED?SoldierPose.PRONE:b, getType().getDimensions());
        if (wanted.height > getBbHeight() && !fits(wanted)) {
            // A prone soldier can still get up onto their knees under a lintel.
            if (getBbHeight() < 1.5f && !fits(SoldierTraverse.CROUCHED)) return;
            b = (byte)(pose == SoldierPose.WALK || pose == SoldierPose.RUSH ? SoldierPose.CROUCH_WALK : SoldierPose.CROUCH);
        }
        entityData.set(DATA_POSE, b);
    }

    private int stance;
    final SoldierTraverse traverse = new SoldierTraverse();

    boolean fits(EntityDimensions size) {
        return isPassenger() || level().noCollision(this, SoldierTraverse.clearance(size,position()));
    }

    boolean canStand() {
        return stance == SoldierPose.HOLD || fits(getType().getDimensions());
    }

    @Override public void travel(Vec3 input) {
        if (!level().isClientSide && traverse.moving(this)) {
            super.travel(Vec3.ZERO); // same collision resolution as walking, including partial blocks
            setDeltaMovement(Vec3.ZERO);
        } else super.travel(input);
    }

    @Override
    public net.minecraft.world.entity.EntityDimensions getDimensions(net.minecraft.world.entity.Pose pose) {
        return SoldierTraverse.size(stance, super.getDimensions(pose));
    }

    @Override
    protected float getStandingEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions size) {
        return stance == SoldierPose.PRONE ? .56f : stance == SoldierPose.CROUCH ? 1.32f : super.getStandingEyeHeight(pose, size);
    }

    public final SoldierAction action=new SoldierAction();
    public final SoldierField fieldPose=new SoldierField();

    void noticeLoss(SoldierMob fallen){
        if(distanceToSqr(fallen)>144)return;
        double a=Math.toRadians(yBodyRot);
        double side=(fallen.getX()-getX())*Math.cos(a)+(fallen.getZ()-getZ())*Math.sin(a);
        cue(side>=0?SoldierField.LOSS:SoldierField.LOSS_RIGHT);
    }

    void cue(byte cue){
        if(!level().isClientSide && isAlive() && !isPassenger())level().broadcastEntityEvent(this,cue);
    }
    private long lastOrder=-1000;

    /** One event for the actual commander (fixed rosters assign slot zero).
     * Only called for an accepted command or a squad-rate-limited call-out. */
    void command(byte event,boolean manual) {
        if(event==0 || member()!=0 || squad()<0 || level().isClientSide || !isAlive()
                || isPassenger() || grenadeThrowActive() || SoldierPose.flat(pose()))return;
        long now=level().getGameTime();
        if(!manual && now-lastOrder<26 && event!=SoldierAction.RETURN)return;
        lastOrder=now;
        level().broadcastEntityEvent(this,event);
        // Replies belong only to nearby members of the same formation.
        for(var mate:group().mates(this)){
            if(mate!=this && mate.squad()==squad() && mate instanceof SoldierMob other
                    && other.level()==level() && other.distanceToSqr(this)<=24*24)
                other.cue(SoldierField.ACK);
        }
    }

    private void relayOrder(int line) {
        byte event=line==SoldierShout.CONTACT?SoldierAction.POINT:SoldierAction.orderFor(line);
        if(event==0 || level().isClientSide || squad()<0)return;
        if(member()==0){ command(event,false);return; }
        for(SoldierBody other:group().mates(this)){
            if(other.squad()==squad() && other.member()==0 && other instanceof SoldierMob lead && lead.isAlive()){
                lead.command(event,false);
                break;
            }
        }
    }

    @Override public void handleEntityEvent(byte event) {
        if(!level().isClientSide || (!action.receive(event,tickCount) && !fieldPose.receive(event,tickCount)))
            super.handleEntityEvent(event);
    }

    /** Vanilla already sends the accepted damage and its source to trackers.
     * Soldier hitscan and converted musket bursts use mobAttack against NPCs. */
    @Override public void handleDamageEvent(DamageSource source) {
        super.handleDamageEvent(source);
        if(!level().isClientSide || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)
                || source.is(net.minecraft.tags.DamageTypeTags.IS_FALL))return;
        var attacker=source.getEntity();
        boolean shot=attacker instanceof SoldierBody || SoldierDamage.isShot(source)
                || source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
                || source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile;
        var from=attacker!=null?attacker.position():source.getSourcePosition();
        // A distant attacker may be outside client tracking. Keep a centred
        // reaction for mob hits, but do not turn fire or hunger into gunshots.
        if(!shot && from==null && !source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK))return;
        action.impact(tickCount,from==null?0:from.x-getX(),from==null?0:from.z-getZ(),yBodyRot,shot);
    }

    /** SOLDIER-4A: says a line (server; the squad's rate is checked by the caller). Debug log behind -Dradaraddon.soldier.debug=true. */
    @Override
    public void shout(int line, long now) {
        entityData.set(DATA_SHOUT, SoldierShout.encode(line, now));
        relayOrder(line);
        if (DEBUG) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[Soldier] shout {} by {} side {} squad {}", SoldierShout.KEYS[SoldierShout.clamp(line)], getId(), side(), squad());
        if (level() instanceof net.minecraft.server.level.ServerLevel server)
            SiegeAtmosphere.call(server, getEyePosition(), SoldierShout.voice(line));
    }

    static final boolean DEBUG = Boolean.getBoolean("radaraddon.soldier.debug");

    /** SOLDIER-4A-S: a round, rocket or missile left this soldier's weapon (server): the clients see the model kick. */
    @Override
    public void fired() {
        lastShotTime=level().getGameTime();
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

    private long lastShotTime=-1000;
    public boolean firedSince(long since){return lastShotTime>=since;}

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

    public SoldierBurst burst() {
        if (burst == null) burst = new SoldierBurst();
        return burst;
    }

    /** SOLDIER-4B3: a sum is pending (no burst made just to ask). */
    public boolean burstPending() {
        return burst != null && burst.pending();
    }

    @Override
    public void ownSighting(net.minecraft.world.phys.Vec3 at, long tick) {
        var team=group().squad(this);
        if(team!=null && at!=null)team.mind.observe(getUUID(),at.x,at.z,tick);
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

    @Override
    public boolean recentlyHurt() {
        return tickCount - lastHurt < HURT_MEMORY;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == DATA_POSE) {
            int next = pose() == SoldierPose.PRONE || pose() == SoldierPose.DOWNED ? SoldierPose.PRONE :
                    SoldierPose.crouching(pose()) ? SoldierPose.CROUCH : SoldierPose.HOLD;
            if (stance != next) { stance = next; refreshDimensions(); }
        }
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

    /** SOLDIER-4D2a: hits from these sources do nothing (the side's friendly-fire rule, SoldierSide.immune). */
    protected abstract boolean immuneTo(DamageSource source);

    private static boolean fatalSource(DamageSource source) {
        return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD)
                || source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL);
    }

    public final boolean bleedingOut() { return entityData.get(DATA_BLEEDING); }

    // Run after armour, absorption and damage modifiers. The raw hurt amount can overstate a lethal hit.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void finalDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof SoldierMob s) || !(s.level() instanceof ServerLevel)
                || !s.isAlive() || !(event.getAmount()>0) || fatalSource(event.getSource())) return;
        DamageSource source=event.getSource();
        long now=s.level().getGameTime();
        if (s.bleedingOut()) {
            boolean attack=source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_PROJECTILE)
                    || source.getEntity() instanceof net.minecraft.world.entity.LivingEntity || SoldierDamage.isShot(source);
            if (now<s.downGraceUntil || !attack) event.setAmount(0);
            else event.setAmount(Math.max(event.getAmount(),s.getHealth()));
            return;
        }
        float overkill=event.getAmount()-s.getHealth();
        if (overkill<0 || overkill>=25) return;
        event.setAmount(0);
        s.setHealth(1);
        s.bleedUntil=now+360;
        s.downGraceUntil=now+15;
        s.woundSource=source;
        s.entityData.set(DATA_BLEEDING,true);
        if (s.isPassenger()) s.stopRiding();
        s.motion.collapse(s,now,source.getSourcePosition());
        s.shout(SoldierShout.MAN_DOWN,now);
    }

    // Intercept before the individual squad's order / inventory interaction.
    @SubscribeEvent
    public static void lift(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof FriendlySoldier ally) || !ally.bleedingOut()) return;
        var p=event.getEntity();
        if (p.isSpectator() || !p.isAlive() || p.distanceToSqr(ally)>2.56 || !p.hasLineOfSight(ally)) return;
        if (p instanceof ServerPlayer player) ally.motion.startAid(ally,player,ally.level().getGameTime());
        event.setCancellationResult(InteractionResult.sidedSuccess(ally.level().isClientSide));
        event.setCanceled(true);
    }

    void revive(long now) {
        if (!isAlive() || !bleedingOut() || now>=bleedUntil) return;
        entityData.set(DATA_BLEEDING,false);
        bleedUntil=downGraceUntil=0;
        woundSource=null;
        setHealth(getMaxHealth()*.5f);
        motion.rise(this,now);
        cue(SoldierField.ACK);
    }

    @Override public void tick() {
        if (!level().isClientSide && isAlive()) {
            long now=level().getGameTime();
            if (bleedingOut() && now>=bleedUntil) {
                DamageSource cause=woundSource!=null?woundSource:damageSources().generic();
                setHealth(0);
                die(cause);
            } else motion.physicalTick(this,now);
        }
        super.tick();
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && !isAlive()) {
            motion.release(this);
            entityData.set(DATA_BLEEDING,false);
            woundSource=null;
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean blast=source.is(DamageTypeTags.IS_EXPLOSION);
        boolean fatal=fatalSource(source);
        if (!fatal && !blast && immuneTo(source)) return false;
        if (!fatal && bleedingOut() && level().getGameTime()<downGraceUntil) return false;
        float before=getHealth();
        boolean hit=super.hurt(source,amount);
        if (hit) lastHurt=tickCount;
        if (hit && front!=null && !level().isClientSide && (blast || source.getEntity()!=null || source.getDirectEntity()!=null))
            front.hit(this,source.getSourcePosition(),level().getGameTime());
        if (hit && isAlive() && !level().isClientSide && before>getHealth()) {
            long now=level().getGameTime();
            if(!fatal && (blast || source.getEntity()!=null || source.getDirectEntity()!=null))
                SquadTactics.hurt(this,(ServerLevel)level(),source.getEntity(),source.getSourcePosition());
            if (bleedingOut()) motion.incident(this,now,35);
            else {
                boolean down=blast && amount>=6 && motion.stagger(this,now);
                if (!down) motion.recoil(this,now,source.getSourcePosition(),amount,blast || source.is(DamageTypeTags.IS_FALL));
                motion.incident(this,now,down?35:amount>=4?25:12);
            }
        }
        if (hit && !blast && (source.getEntity()!=null || source.getDirectEntity()!=null)) lastDirectHit=tickCount;
        return hit;
    }
}
