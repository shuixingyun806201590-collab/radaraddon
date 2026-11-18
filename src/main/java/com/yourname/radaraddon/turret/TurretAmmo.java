package com.yourname.radaraddon.turret;

import com.yourname.radaraddon.crane.rig.CranePartEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;
import rbasamoyai.createbigcannons.munitions.big_cannon.ProjectileBlock;
import rbasamoyai.createbigcannons.munitions.big_cannon.propellant.BigCannonPropellantBlock;

/**
 * PL-023 §10: the ammunition stowed in an active turret - what its Create mounted storages (chests, barrels, vaults)
 * hold. Counted: CBC big-cannon projectiles and propellant (their block items), CBC autocannon rounds / cartridges,
 * and anything in the item tag {@code radaraddon:turret_ammo} (our own ammunition; one unit each). The round in the
 * breech is not counted yet. Server thread. Top-level class.
 */
public final class TurretAmmo {
	public static final TagKey<Item> EXTRA = ItemTags.create(new ResourceLocation("radaraddon", "turret_ammo"));

	private TurretAmmo() {}

	/** Units ({@link TurretCookoff}) one stack is worth; 0 for anything that is not ammunition. */
	public static double units(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return 0.0;
		}
		Item item = stack.getItem();
		if (item instanceof BlockItem bi && (bi.getBlock() instanceof ProjectileBlock || bi.getBlock() instanceof BigCannonPropellantBlock)) {
			return stack.getCount();
		}
		if (item instanceof AutocannonAmmoItem) {
			return stack.getCount() * TurretCookoff.AUTO_UNIT;
		}
		return stack.is(EXTRA) ? stack.getCount() : 0.0;
	}

	public static double units(IItemHandler items) {
		double sum = 0.0;
		for (int i = 0; items != null && i < items.getSlots(); i++) {
			sum += units(items.getStackInSlot(i));
		}
		return sum;
	}

	/** Everything stowed in the part's mounted storages. */
	public static double units(CranePartEntity part) {
		double sum = 0.0;
		for (IItemHandler h : TurretStorageDrops.storages(part).values()) {
			sum += units(h);
		}
		return sum;
	}

	/** What the mounted storage at one cell holds (0: no storage there). */
	public static double units(CranePartEntity part, BlockPos local) {
		return units(TurretStorageDrops.storages(part).get(local));
	}

	/** The ammunition in one store used up (a live block's store: taken out through its own extractItem, slot rules and all). */
	public static void consume(IItemHandler h) {
		for (int i = 0; h != null && i < h.getSlots(); i++) {
			for (int guard = 0; guard < 64 && units(h.getStackInSlot(i)) > 0.0; guard++) {
				if (h.extractItem(i, Integer.MAX_VALUE, false).isEmpty()) {
					break;
				}
			}
		}
	}

	/** The ammunition is consumed by the blast: removed from every storage of the part. */
	public static void consume(CranePartEntity part) {
		for (net.minecraftforge.items.IItemHandlerModifiable h : TurretStorageDrops.storages(part).values()) {
			for (int i = 0; i < h.getSlots(); i++) {
				if (units(h.getStackInSlot(i)) > 0.0) {
					h.setStackInSlot(i, ItemStack.EMPTY);
				}
			}
		}
	}
}
