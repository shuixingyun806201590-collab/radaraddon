package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Bread machine-gun round. An arrow with no gravity. Hit handling stays the vanilla arrow's. */
public class GunTurrettansheEntity extends AbstractArrow {
	public GunTurrettansheEntity(EntityType<? extends GunTurrettansheEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
	}

	public GunTurrettansheEntity(EntityType<? extends GunTurrettansheEntity> type, double x, double y, double z, Level level) {
		super(type, x, y, z, level);
		setNoGravity(true);
	}

	public GunTurrettansheEntity(EntityType<? extends GunTurrettansheEntity> type, LivingEntity owner, Level level) {
		super(type, owner, level);
		setNoGravity(true);
	}

	@Override protected ItemStack getPickupItem() { return new ItemStack(Blocks.AIR); }

	public static GunTurrettansheEntity create(Level level) {
		return new GunTurrettansheEntity(MianbaosModernwarfareModEntities.GUN_TURRETTANSHE.get(), level);
	}
}
