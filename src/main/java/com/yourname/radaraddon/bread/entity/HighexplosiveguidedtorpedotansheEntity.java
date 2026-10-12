/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities
 *  com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems
 *  net.minecraft.network.protocol.Packet
 *  net.minecraft.network.protocol.game.ClientGamePacketListener
 *  net.minecraft.util.RandomSource
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.EntityType
 *  net.minecraft.world.entity.LivingEntity
 *  net.minecraft.world.entity.projectile.AbstractArrow
 *  net.minecraft.world.entity.projectile.ItemSupplier
 *  net.minecraft.world.item.ItemStack
 *  net.minecraft.world.level.ItemLike
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.LevelAccessor
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.EntityHitResult
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.network.NetworkHooks
 *  net.minecraftforge.network.PlayMessages$SpawnEntity
 */
package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.procedures.HighexplosiveguidedtorpedotanshetrailProcedure;
import com.yourname.radaraddon.bread.procedures.TorpedoexplodeProcedure;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

@OnlyIn(value=Dist.CLIENT, _interface=ItemSupplier.class)
public class HighexplosiveguidedtorpedotansheEntity
extends AbstractArrow
implements ItemSupplier {
    public static final ItemStack PROJECTILE_ITEM = new ItemStack((ItemLike)MianbaosModernwarfareModItems.HIGHEXPLOSIVEGUIDEDTORPEDOITEM.get());

    public HighexplosiveguidedtorpedotansheEntity(PlayMessages.SpawnEntity packet, Level world) {
        super((EntityType)MianbaosModernwarfareModEntities.HIGHEXPLOSIVEGUIDEDTORPEDOTANSHE.get(), world);
    }

    public HighexplosiveguidedtorpedotansheEntity(EntityType<? extends HighexplosiveguidedtorpedotansheEntity> type, Level world) {
        super(type, world);
    }

    public HighexplosiveguidedtorpedotansheEntity(EntityType<? extends HighexplosiveguidedtorpedotansheEntity> type, double x, double y, double z, Level world) {
        super(type, x, y, z, world);
    }

    public HighexplosiveguidedtorpedotansheEntity(EntityType<? extends HighexplosiveguidedtorpedotansheEntity> type, LivingEntity entity, Level world) {
        super(type, entity, world);
    }

    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket((Entity)this);
    }

    @OnlyIn(value=Dist.CLIENT)
    public ItemStack getItem() {
        return PROJECTILE_ITEM;
    }

    protected ItemStack getPickupItem() {
        return PROJECTILE_ITEM;
    }

    protected void doPostHurtEffects(LivingEntity entity) {
        super.doPostHurtEffects(entity);
        entity.setArrowCount(entity.getArrowCount() - 1);
    }

    public void onHitEntity(EntityHitResult entityHitResult) {
        if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, entityHitResult)) return;
        super.onHitEntity(entityHitResult);
        TorpedoexplodeProcedure.execute((LevelAccessor)this.level(), this.getX(), this.getY(), this.getZ(), (Entity)this);
    }

    public void onHitBlock(BlockHitResult blockHitResult) {
        if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, blockHitResult)) return;
        super.onHitBlock(blockHitResult);
        TorpedoexplodeProcedure.execute((LevelAccessor)this.level(), blockHitResult.getBlockPos().getX(), blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), (Entity)this);
    }

    public void tick() {
        super.tick();
        HighexplosiveguidedtorpedotanshetrailProcedure.execute((LevelAccessor)this.level(), this.getX(), this.getY(), this.getZ(), (Entity)this);
        if (this.inGround) {
            if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchInGround(this)) return;
            if (com.yourname.radaraddon.BreadMissileVsSafety.isArmed(this)) {
                TorpedoexplodeProcedure.execute((LevelAccessor)this.level(), this.getX(), this.getY(), this.getZ(), (Entity)this);
            } else {
                this.discard();
            }
        }
    }

    public static HighexplosiveguidedtorpedotansheEntity shoot(Level world, LivingEntity entity, RandomSource source) {
        return HighexplosiveguidedtorpedotansheEntity.shoot(world, entity, source, 1.0f, 20.0, 1);
    }

    public static HighexplosiveguidedtorpedotansheEntity shoot(Level world, LivingEntity entity, RandomSource source, float pullingPower) {
        return HighexplosiveguidedtorpedotansheEntity.shoot(world, entity, source, pullingPower * 1.0f, 20.0, 1);
    }

    public static HighexplosiveguidedtorpedotansheEntity shoot(Level world, LivingEntity entity, RandomSource random, float power, double damage, int knockback) {
        HighexplosiveguidedtorpedotansheEntity entityarrow = new HighexplosiveguidedtorpedotansheEntity((EntityType<? extends HighexplosiveguidedtorpedotansheEntity>)((EntityType)MianbaosModernwarfareModEntities.HIGHEXPLOSIVEGUIDEDTORPEDOTANSHE.get()), entity, world);
        entityarrow.shoot(entity.getViewVector((float)1.0f).x, entity.getViewVector((float)1.0f).y, entity.getViewVector((float)1.0f).z, power * 2.0f, 0.0f);
        entityarrow.setSilent(true);
        entityarrow.setCritArrow(false);
        entityarrow.setBaseDamage(damage);
        entityarrow.setKnockback(knockback);
        world.addFreshEntity((Entity)entityarrow);
        return entityarrow;
    }

    public static HighexplosiveguidedtorpedotansheEntity shoot(LivingEntity entity, LivingEntity target) {
        HighexplosiveguidedtorpedotansheEntity entityarrow = new HighexplosiveguidedtorpedotansheEntity((EntityType<? extends HighexplosiveguidedtorpedotansheEntity>)((EntityType)MianbaosModernwarfareModEntities.HIGHEXPLOSIVEGUIDEDTORPEDOTANSHE.get()), entity, entity.level());
        double dx = target.getX() - entity.getX();
        double dy = target.getY() + (double)target.getEyeHeight() - 1.1;
        double dz = target.getZ() - entity.getZ();
        entityarrow.shoot(dx, dy - entityarrow.getY() + Math.hypot(dx, dz) * (double)0.2f, dz, 2.0f, 12.0f);
        entityarrow.setSilent(true);
        entityarrow.setBaseDamage(20.0);
        entityarrow.setKnockback(1);
        entityarrow.setCritArrow(false);
        entity.level().addFreshEntity((Entity)entityarrow);
        return entityarrow;
    }
}

