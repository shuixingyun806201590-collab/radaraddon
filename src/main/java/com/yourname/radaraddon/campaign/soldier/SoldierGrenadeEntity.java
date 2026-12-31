package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;

/** Shared server-authoritative throwable. Collision queries are restricted to resident cells. */
public final class SoldierGrenadeEntity extends ThrowableItemProjectile implements IEntityAdditionalSpawnData {
    private static final String FUSE_KEY = "SoldierGrenadeFuse", SIDE_KEY = "SoldierGrenadeSide";
    private int fuse = SoldierGrenadeBallistics.FUSE;
    private int sourceSide = SoldierSide.NONE;
    private int spawnOwnerId;
    private int sourceSquad = Integer.MIN_VALUE;
    private boolean detonated;
    private static final EntityDataAccessor<CompoundTag> CONTACT = SynchedEntityData.defineId(
            SoldierGrenadeEntity.class, EntityDataSerializers.COMPOUND_TAG);
    private SoldierGrenadeAnchor anchor;
    private Vec3 rebound;

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(CONTACT, new CompoundTag());
    }

    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CONTACT.equals(key)) {
            anchor = SoldierGrenadeAnchor.read(entityData.get(CONTACT));
            noPhysics = anchor != null;
        }
    }

    private void attach(SoldierGrenadeAnchor contact) {
        anchor = contact;
        entityData.set(CONTACT, contact == null ? new CompoundTag() : contact.save());
        setDeltaMovement(Vec3.ZERO);
        hasImpulse = true;
    }

    public boolean attached() { return anchor != null; }

    public Vec3 surface(float partial) {
        return anchor == null ? null : anchor.resolve(level(), partial, true);
    }

    public SoldierGrenadeEntity(ServerLevel level, net.minecraft.world.entity.player.Player player, net.minecraft.world.item.ItemStack stack) {
        this(SoldierContent.GRENADE, level);
        setOwner(player);
        sourceSide = SoldierSide.FRIENDLY;
        setItem(stack.copyWithCount(1));
        if (stack.is(SoldierContent.SMOKE_PROP)) fuse = SoldierSmokeThrow.FUSE;
    }
    void asSmoke() {
        setItem(new net.minecraft.world.item.ItemStack(SoldierContent.SMOKE_PROP));
        if(getOwner() instanceof SoldierMob actor && actor.smokeOperator())
            getPersistentData().putBoolean("BionicScreen",true);
        fuse = SoldierSmokeThrow.FUSE;
    }

    public SoldierGrenadeEntity(EntityType<? extends SoldierGrenadeEntity> type, Level level) {
        super(type, level);
        setPortalCooldown();
    }

    public SoldierGrenadeEntity(ServerLevel level, SoldierMob thrower) {
        this(SoldierContent.GRENADE, level);
        setOwner(thrower);
        sourceSide = thrower.side();
        sourceSquad = thrower.squad();
        if (thrower.hasFlash() || thrower.hasBundle()) setItem(thrower.getOffhandItem().copyWithCount(1));
        if (thrower.stamp() != 0L) getPersistentData().putLong("CampaignSource", thrower.stamp());
    }

    @Override
    protected Item getDefaultItem() {
        return SoldierContent.KIT_PROP;
    }

    @Override
    protected float getGravity() {
        return (float) SoldierGrenadeBallistics.GRAVITY;
    }

    public boolean bundle(){
        return SoldierContent.AT_BUNDLE!=null && getItem().is(SoldierContent.AT_BUNDLE);
    }

    public int fuseTicks() {
        return fuse;
    }

    public int sourceSide() {
        return sourceSide;
    }

    @Override
    public void tick() {
        if (detonated || isRemoved()) return;
        // Forge's generic spawn message does not carry Projectile's native owner data. Resolve it before client collision
        // prediction, retrying when tracking delivered the thrower after the grenade rather than before it.
        if (level().isClientSide && spawnOwnerId != 0 && getOwner() == null) {
            Entity owner = level().getEntity(spawnOwnerId);
            if (owner != null) setOwner(owner);
        }
        setPortalCooldown();
        Vec3 from = position();
        if (anchor != null) {
            Vec3 world = anchor.resolve(level(), 1, false);
            if (world != null && SoldierGrenadeWorld.loaded(level(), world, world, 0)) {
                setPos(world);
                setDeltaMovement(Vec3.ZERO);
                if (!level().isClientSide && --fuse <= 0) detonate();
                return;
            }
            if (level().isClientSide) return; // Keep the last server position until detach is confirmed.
            attach(null);
        }
        Vec3 velocity = getDeltaMovement();
        if (!Double.isFinite(velocity.lengthSqr())) velocity = Vec3.ZERO;
        else if (velocity.lengthSqr() > 64) velocity = velocity.normalize().scale(8);
        if (!SoldierGrenadeWorld.loaded(level(), from, from.add(velocity), SoldierGrenadeWorld.FLIGHT_GUARD)) {
            if (!SoldierGrenadeWorld.loaded(level(), from, from, SoldierGrenadeWorld.FLIGHT_GUARD)) {
                if (!SoldierGrenadeWorld.loaded(level(), from, from, 0)) reject("unavailable world position");
                else {
                    setDeltaMovement(Vec3.ZERO);
                    if (!level().isClientSide && --fuse <= 0) detonate();
                }
                return;
            }
            velocity = Vec3.ZERO;
        }
        setDeltaMovement(velocity);
        // A second native projectile tick would repeat the ray with an unrestricted level clip.
        baseTick();
        if (!isRemoved()) fly(from, velocity);
        if (isRemoved()) return;
        if (level().isClientSide) {
            if ((tickCount & 1) == 0 && bundle() && !isInWater() && position().distanceToSqr(from) >= .0064) {
                Vec3 trail = from.lerp(position(), .5);
                level().addParticle(MianbaosModernwarfareModParticleTypes.GRENADE_2TRAILSMOKE.get(),
                        trail.x, trail.y, trail.z, 0, .012, 0);
            }
            return;
        }
        if (--fuse <= 0) detonate();
    }

    private void fly(Vec3 from, Vec3 velocity) {
        Vec3 to = from.add(velocity);
        var ground = WorldShipRayClip.clipWorldBlock(level(), from, to);
        Vec3 limit = ground == null ? to : ground.getLocation();
        var contact = level() instanceof ServerLevel server
                ? SoldierGrenadeAnchor.first(server, from, limit) : null;
        Vec3 surface = contact == null ? null : contact.resolve(level(), 1, false);
        if (surface != null && SoldierGrenadeWorld.loaded(level(), surface, surface, 0)) {
            // Test bodies on the original ray, before the attachment's normal offset.
            double t = surface.subtract(from).dot(velocity) / Math.max(1e-12, velocity.lengthSqr());
            limit = from.lerp(to, Math.max(0, Math.min(1,t)));
        }
        else contact = null;
        var body = ProjectileUtil.getEntityHitResult(level(), this, from, limit,
                getBoundingBox().expandTowards(velocity).inflate(1),
                e -> !(e instanceof AbstractContraptionEntity) && SoldierGrenadeWorld.finite(e.position())
                        && e.isPickable() && !e.isSpectator() && (getOwner() == null || !e.isPassengerOfSameVehicle(getOwner())));
        rebound = null;
        if (body != null) onHitEntity(body);
        else if (contact != null) {
            setPos(surface);
            attach(contact);
            return;
        } else if (ground != null) onHitBlock(ground);
        else setPos(to);
        if (rebound != null) setDeltaMovement(rebound);
        else setDeltaMovement(getDeltaMovement().scale(isInWater() ? SoldierGrenadeBallistics.WATER_DRAG
                : SoldierGrenadeBallistics.DRAG).add(0, -getGravity(), 0));
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        Vec3 v = getDeltaMovement();
        Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        double impact = v.dot(normal);
        if (impact < -.15) {
            // Rebound starts on the next tick.
            rebound = v.subtract(normal.scale(impact)).scale(.24).subtract(normal.scale(.14 * impact));
        }
        stopAt(hit.getLocation());
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (hit.getEntity() instanceof AbstractContraptionEntity) return;
        // Vanilla ThrowableProjectile's entity result stores the target's feet, not the intersected surface. Rebuild the
        // same 0.3F-expanded box ray so an impact never teleports the grenade into/through the body or a wall behind it.
        Vec3 from = position();
        Vec3 contact = hit.getEntity().getBoundingBox().inflate((double) 0.3F)
                .clip(from, from.add(getDeltaMovement())).orElse(from);
        stopAt(contact);
    }

    private void stopAt(Vec3 contact) {
        Vec3 position = outside(contact, getDeltaMovement());
        if (SoldierGrenadeWorld.loaded(level(), position, position, 0)) setPos(position);
        setDeltaMovement(Vec3.ZERO);
        hasImpulse = true;
    }

    private static Vec3 outside(Vec3 contact, Vec3 velocity) {
        return velocity.lengthSqr() > 1.0e-10 ? contact.subtract(velocity.normalize().scale(0.03)) : contact;
    }

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    private void detonate() {
        if (!(level() instanceof ServerLevel server) || detonated) return;
        Vec3 at = position();
        if (getItem().is(SoldierContent.SMOKE_PROP)) {
            detonated = true;
            SquadSmoke.cloud(server, at);
            if(getPersistentData().getBoolean("BionicScreen"))
                SquadSmoke.signals(server).smoke(server,at,sourceSide==SoldierSide.FRIENDLY);
            discard();
            return;
        }
        boolean flash = SoldierContent.FLASH_PROP != null && getItem().is(SoldierContent.FLASH_PROP);
        if (!SoldierGrenadeWorld.loaded(server, at, at, 0)) {
            reject("unavailable blast columns");
            return;
        }
        detonated = true;
        Entity owner = getOwner();
        if (owner instanceof SoldierMob mob && mob.isAlive() && mob.side()==sourceSide && mob.squad()==sourceSquad) {
            var team = mob.group().squad(mob);
            if (team != null && SoldierOutfit.mobile(mob.outfit())) team.rushUntil = server.getGameTime()+40;
        }
        if (flash) {
            SoldierFlash.pop(server, this);
            discard();
            return;
        }
        SoldierGrenadeBlast.detonate(server, this, owner, anchor);
        discard();
    }

    private void reject(String reason) {
        if (!level().isClientSide) {
            if (SoldierMob.DEBUG) RadarAddonMod.LOGGER.info("[Soldier] grenade {} discarded: {}", getId(), reason);
            discard();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag); // owner UUID and the item are native projectile data
        if (anchor != null) tag.put("Surface", anchor.save());
        tag.putInt(FUSE_KEY, Math.max(0, fuse));
        tag.putInt(SIDE_KEY, sourceSide);
        tag.putInt("InfantrySourceSquad", sourceSquad);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("Surface")) attach(SoldierGrenadeAnchor.read(tag.getCompound("Surface")));
        fuse = tag.contains(FUSE_KEY) ? Math.max(0, Math.min(SoldierGrenadeBallistics.FUSE, tag.getInt(FUSE_KEY)))
                : SoldierGrenadeBallistics.FUSE;
        sourceSquad = tag.contains("InfantrySourceSquad", net.minecraft.nbt.Tag.TAG_INT)
                ? tag.getInt("InfantrySourceSquad") : Integer.MIN_VALUE;
        int side = tag.contains(SIDE_KEY) ? tag.getInt(SIDE_KEY) : SoldierSide.NONE;
        sourceSide = side == SoldierSide.ENEMY || side == SoldierSide.FRIENDLY ? side : SoldierSide.NONE;
        setPortalCooldown();
        // Do not turn a friendly grenade into campaign fire just because an old/malformed zero stamp was present.
        if (sourceSide != SoldierSide.ENEMY) getPersistentData().remove("CampaignSource");
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public void writeSpawnData(FriendlyByteBuf buffer) {
        Entity owner = getOwner();
        buffer.writeInt(owner == null ? 0 : owner.getId());
        buffer.writeInt(sourceSide);
        buffer.writeInt(fuse);
    }

    @Override
    public void readSpawnData(FriendlyByteBuf buffer) {
        spawnOwnerId = buffer.readInt();
        int side = buffer.readInt();
        sourceSide = side == SoldierSide.ENEMY || side == SoldierSide.FRIENDLY ? side : SoldierSide.NONE;
        fuse = Math.max(0, Math.min(SoldierGrenadeBallistics.FUSE, buffer.readInt()));
        Entity owner = spawnOwnerId == 0 ? null : level().getEntity(spawnOwnerId);
        if (owner != null) setOwner(owner);
    }
}
