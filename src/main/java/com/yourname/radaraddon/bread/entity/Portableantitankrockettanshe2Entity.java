package com.yourname.radaraddon.bread.entity;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.rpg.BreadRpgLoad;
import com.yourname.radaraddon.bread.rpg.BreadRpgRocketOps;

/**
 * BREAD-B2A handheld RPG rocket (HE). The class name keeps "rocket"/"tanshe" so warning / IFF / anti-missile pick it up
 * by name. A direct entity hit does not call AbstractArrow's arrow damage: the terminal's living-only area damage is
 * the only damage, so nothing but LivingEntity is ever hurt by this round.
 */
@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class Portableantitankrockettanshe2Entity extends AbstractArrow implements ItemSupplier {
	private static final BreadRpgLoad LOAD = BreadRpgLoad.HE;

	public Portableantitankrockettanshe2Entity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.PORTABLEANTITANKROCKETTANSHE_2.get(), world);
	}

	public Portableantitankrockettanshe2Entity(EntityType<? extends Portableantitankrockettanshe2Entity> type, Level world) {
		super(type, world);
	}

	public Portableantitankrockettanshe2Entity(EntityType<? extends Portableantitankrockettanshe2Entity> type, LivingEntity shooter, Level world) {
		super(type, shooter, world);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		return new ItemStack(MianbaosModernwarfareModItems.PORTABLEANTITANKROCKET_2.get());
	}

	@Override
	protected ItemStack getPickupItem() {
		return ItemStack.EMPTY;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		if (BreadMissileVsSafety.skipLaunchHit(this, hit)) {
			return;
		}
		BreadRpgRocketOps.terminal(this, LOAD, null);
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		if (BreadMissileVsSafety.skipLaunchHit(this, hit)) {
			return;
		}
		super.onHitBlock(hit);
		BreadRpgRocketOps.terminal(this, LOAD, hit);
	}

	@Override
	public void tick() {
		super.tick();
		BreadRpgRocketOps.tick(this, LOAD, this.inGround);
		if (this.inGround && this.isAlive()) {
			if (BreadMissileVsSafety.skipLaunchInGround(this)) {
				return;
			}
			this.discard();
		}
	}
}
