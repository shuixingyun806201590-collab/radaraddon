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
import net.minecraft.world.phys.HitResult;

import com.yourname.radaraddon.bread.rpg.BreadRpgCollision;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.bread.rpg.BreadRpgLoad;
import com.yourname.radaraddon.bread.rpg.BreadRpgRocketOps;

/**
 * BREAD-B2A handheld RPG rocket (HEAT). The class name keeps "rocket"/"tanshe" so warning / IFF / anti-missile pick it up
 * by name. A direct entity hit does not call AbstractArrow's arrow damage: the terminal's living-only area damage is
 * the only damage, so nothing but LivingEntity is ever hurt by this round.
 */
@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class PortableantitankrockettansheEntity extends AbstractArrow implements ItemSupplier {
	private static final BreadRpgLoad LOAD = BreadRpgLoad.HEAT;

	public PortableantitankrockettansheEntity(PlayMessages.SpawnEntity packet, Level world) {
		super(MianbaosModernwarfareModEntities.PORTABLEANTITANKROCKETTANSHE.get(), world);
	}

	public PortableantitankrockettansheEntity(EntityType<? extends PortableantitankrockettansheEntity> type, Level world) {
		super(type, world);
	}

	public PortableantitankrockettansheEntity(EntityType<? extends PortableantitankrockettansheEntity> type, LivingEntity shooter, Level world) {
		super(type, shooter, world);
	}

	@Override
	public Packet<ClientGamePacketListener> getAddEntityPacket() {
		return NetworkHooks.getEntitySpawningPacket(this);
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public ItemStack getItem() {
		return new ItemStack(MianbaosModernwarfareModItems.PORTABLEANTITANKROCKET.get());
	}

	@Override
	protected ItemStack getPickupItem() {
		return ItemStack.EMPTY;
	}

	@Override
	protected void onHitEntity(EntityHitResult hit) {
		BreadRpgRocketOps.impact(this, LOAD, hit);
	}

	@Override
	protected void onHitBlock(BlockHitResult hit) {
		BreadRpgRocketOps.impact(this, LOAD, hit);
	}

	@Override
	public void tick() {
		if (!this.isAlive()) return;
		// RPG owns collision from the first tick; the arrow parent only advances/animates the flight.
		// This also handles a loaded round whose old rack-launch state still has noclip set.
		this.inGround = false;
		this.setNoPhysics(true);
		HitResult hit = BreadRpgCollision.sweepWithEvents(this, this::canHitEntity);
		if (hit != null) {
			this.onHit(hit);
		}
		if (!this.isAlive()) return;
		super.tick();
		BreadRpgRocketOps.tick(this, LOAD, false);
	}
}

