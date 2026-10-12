package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.procedures.WhitePhosphorusSubExplode;
import com.yourname.radaraddon.bread.procedures.WhitePhosphorusSubTrail;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

/**
 * 白磷火箭着发后甩出的子弹药。顶层类，禁止做成 explode 内部类。
 */
@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class FarrocketwpsubtansheEntity extends AbstractArrow implements ItemSupplier {
	public static final ItemStack PROJECTILE_ITEM = new ItemStack(MianbaosModernwarfareModItems.FARROCKETSWP.get());

	public FarrocketwpsubtansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.FARROCKETWPSUBTANSHE.get(), world);
	}

	public FarrocketwpsubtansheEntity(EntityType<? extends FarrocketwpsubtansheEntity> type, Level world) {
		super(type, world);
	}

	public FarrocketwpsubtansheEntity(EntityType<? extends FarrocketwpsubtansheEntity> type, double x, double y, double z, Level world) {
		super(type, x, y, z, world);
	}

	public FarrocketwpsubtansheEntity(EntityType<? extends FarrocketwpsubtansheEntity> type, LivingEntity entity, Level world) {
		super(type, entity, world);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		return PROJECTILE_ITEM;
	}

	@Override
	protected ItemStack getPickupItem() {
		return PROJECTILE_ITEM;
	}

	@Override
	protected void doPostHurtEffects(LivingEntity entity) {
		super.doPostHurtEffects(entity);
		entity.setArrowCount(entity.getArrowCount() - 1);
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(entity)) {
			return false;
		}
		return super.canHitEntity(entity);
	}

	@Override
	public void onHitEntity(EntityHitResult entityHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(entityHitResult.getEntity())) {
			return;
		}
		super.onHitEntity(entityHitResult);
		WhitePhosphorusSubExplode.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
	}

	@Override
	public void onHitBlock(BlockHitResult blockHitResult) {
		if (com.yourname.radaraddon.BreadMissileVsSafety.skipLaunchHit(this, blockHitResult)) {
			return;
		}
		super.onHitBlock(blockHitResult);
		WhitePhosphorusSubExplode.execute(this.level(), blockHitResult.getBlockPos().getX(),
				blockHitResult.getBlockPos().getY(), blockHitResult.getBlockPos().getZ(), this);
	}

	@Override
	public void tick() {
		super.tick();
		WhitePhosphorusSubTrail.execute(this.level(), this.getX(), this.getY(), this.getZ(), this);
		if (this.inGround) {
			this.discard();
		}
	}
}
