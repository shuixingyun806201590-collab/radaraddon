package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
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

/**
 * A shared Minecraft throwable. The native stack distinguishes the flash effect from the existing item. Vanilla throwable flight and
 * entity collisions stay authoritative; the additional ship-voxel check prevents crossing a loaded VS hull. Impact never
 * causes contact damage: a solid hit loses energy, a body or ship hit arrests forward movement.
 */
public final class SoldierGrenadeEntity extends ThrowableItemProjectile implements IEntityAdditionalSpawnData {
    private static final String FUSE_KEY = "SoldierGrenadeFuse", SIDE_KEY = "SoldierGrenadeSide";
    private int fuse = SoldierGrenadeBallistics.FUSE;
    private int sourceSide = SoldierSide.NONE;
    private int spawnOwnerId;
    private int sourceSquad = Integer.MIN_VALUE;
    private boolean detonated;
    private Vec3 rebound;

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
        Vec3 from = position(), velocity = getDeltaMovement();
        if (!SoldierGrenadeWorld.finite(velocity) || velocity.lengthSqr() > 64.0
                || !SoldierGrenadeWorld.loaded(level(), from, from.add(velocity), SoldierGrenadeWorld.FLIGHT_GUARD)) {
            reject("unavailable flight column or invalid motion");
            return;
        }
        // Do not integrate again here: ThrowableProjectile.tick performs exactly one native move/drag/gravity step.
        // It tests ordinary block/entity collisions itself. The same loaded-only ship ray is also used by the AI planner.
        WorldShipRayHit shipHit = WorldShipRayClip.clipShips(level(), from, from.add(velocity), 0L);
        Vec3 shipStop = shipHit != null && !shipHit.miss() ? outside(shipHit.location(), velocity) : null;
        // Shorten the segment, do not teleport to the hull: a person or world wall may be in front of that ship voxel.
        if (shipStop != null) setDeltaMovement(shipStop.subtract(from));
        // End gateways test the portal cooldown directly rather than canChangeDimensions(). Neither portal may request terrain.
        setPortalCooldown();
        rebound = null;
        super.tick();
        if (rebound != null) setDeltaMovement(rebound);
        if (shipStop != null && position().distanceToSqr(shipStop) < 1.0e-6) {
            if(bundle() && !isRemoved() && level() instanceof ServerLevel server){
                detonated=true;
                SoldierGrenadeBlast.bundle(server,this,shipHit,velocity);
                discard();
                return;
            }
            setDeltaMovement(0, -SoldierGrenadeBallistics.GRAVITY, 0);
            hasImpulse = true;
        }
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

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        Vec3 v = getDeltaMovement();
        Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
        double impact = v.dot(normal);
        if (impact < -.15) {
            // Short, damped rebound. Install after the vanilla step to avoid an extra move on impact.
            rebound = v.subtract(normal.scale(impact)).scale(.24).subtract(normal.scale(.14 * impact));
        }
        stopAt(hit.getLocation());
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        // Vanilla ThrowableProjectile's entity result stores the target's feet, not the intersected surface. Rebuild the
        // same 0.3F-expanded box ray so an impact never teleports the grenade into/through the body or a wall behind it.
        Vec3 from = position();
        Vec3 contact = hit.getEntity().getBoundingBox().inflate((double) 0.3F)
                .clip(from, from.add(getDeltaMovement())).orElse(from);
        stopAt(contact);
    }

    private void stopAt(Vec3 contact) {
        Vec3 position = outside(contact, getDeltaMovement());
        setPos(position.x, position.y, position.z);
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
        if(bundle()){
            // A miss cannot transfer damage to the selected hull or destroy an ordinary building.
            detonated=true;
            if (SoldierGrenadeWorld.loaded(server, at, at, 1)) SoldierGrenadeBlast.bundleEffects(server, at, false);
            discard();
            return;
        }
        if (getItem().is(SoldierContent.SMOKE_PROP)) {
            detonated = true;
            SquadSmoke.cloud(server, at);
            if(getPersistentData().getBoolean("BionicScreen"))
                SquadSmoke.signals(server).smoke(server,at,sourceSide==SoldierSide.FRIENDLY);
            discard();
            return;
        }
        boolean flash = SoldierContent.FLASH_PROP != null && getItem().is(SoldierContent.FLASH_PROP);
        // A flash checks loaded columns per sight line. Only the explosive variant needs the entire blast area.
        if (!SoldierGrenadeWorld.loaded(server, at, at, flash ? 0 : SoldierGrenadeWorld.BLAST_GUARD)) {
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
            SoldierFlash.pop(server, this, sourceSide);
            discard();
            return;
        }
        SoldierGrenadeBlast.detonate(server, this, owner);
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
        tag.putInt(FUSE_KEY, Math.max(0, fuse));
        tag.putInt(SIDE_KEY, sourceSide);
        tag.putInt("InfantrySourceSquad", sourceSquad);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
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
