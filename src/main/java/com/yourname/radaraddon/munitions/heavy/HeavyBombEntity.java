package com.yourname.radaraddon.munitions.heavy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.network.NetworkHooks;

/**
 * Falling FAB-3000 / FAB-9000 / GBU-57. Same flight and terminal path as the earth penetrator
 * (EarthpenetratorbombtansheEntity): BombAero drag, EarthPenetratorOps iron-layer piercing; the detonation itself is
 * HeavyBombOps (EarthPenetratorOps.detonate hands over for this class).
 */
public class HeavyBombEntity extends AbstractArrow {
    private static final EntityDataAccessor<Byte> KIND = SynchedEntityData.defineId(HeavyBombEntity.class, EntityDataSerializers.BYTE);

    public HeavyBombEntity(EntityType<? extends HeavyBombEntity> type, Level level) {
        super(type, level);
        this.pickup = Pickup.DISALLOWED;
    }

    public HeavyBombType kind() { return HeavyBombType.byOrdinal(this.entityData.get(KIND)); }
    public void setKind(HeavyBombType kind) { this.entityData.set(KIND, (byte) kind.ordinal()); }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(KIND, (byte) 0);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("HeavyBomb", kind().id);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        for (HeavyBombType t : HeavyBombType.values()) if (t.id.equals(tag.getString("HeavyBomb"))) setKind(t);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(HeavyBombRegistry.BOMBS.get(kind()).get());
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        if (com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(entity)) return false;
        return super.canHitEntity(entity);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(hit.getEntity())) return;
        super.onHitEntity(hit);
        if (!com.yourname.radaraddon.BombDropSafe.blockDetonation(this)) {
            try {
                HeavyBombOps.detonate(this, this.position());
            } catch (Throwable t) {
                com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] heavy bomb detonate", t);
            }
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        try {
            com.yourname.radaraddon.munitions.EarthPenetratorOps.onBlockHit(this, hit);
        } catch (Throwable t) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] heavy bomb onBlockHit", t);
        }
    }

    @Override
    public void tick() {
        com.yourname.radaraddon.munition.BombAero.before(this);
        super.tick();
        com.yourname.radaraddon.munition.BombAero.after(this, this.inGround);
        com.yourname.radaraddon.bread.BombFallAudio.tick(this);
        // Laser / MITL / GPS steering as the earth penetrator, only until the first block is pierced.
        if (kind().guided && !this.getPersistentData().contains("radaraddon_ep_last")) {
            com.yourname.radaraddon.bread.procedures.EarthpenetratorbombtrailProcedure.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
        }
        try {
            com.yourname.radaraddon.munitions.EarthPenetratorOps.tick(this);
            if (this.inGround) com.yourname.radaraddon.munitions.EarthPenetratorOps.onStuck(this);
        } catch (Throwable t) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[radaraddon] heavy bomb tick", t);
        }
    }
}
