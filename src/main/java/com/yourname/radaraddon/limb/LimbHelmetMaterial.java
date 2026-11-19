package com.yourname.radaraddon.limb;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.crafting.Ingredient;

/** LIMB-11: the control helmet's material - no wear, an iron helmet's protection, nothing repairs it. Top-level class. */
public final class LimbHelmetMaterial implements ArmorMaterial {
	public static final LimbHelmetMaterial INSTANCE = new LimbHelmetMaterial();

	private LimbHelmetMaterial() {}

	@Override
	public int getDurabilityForType(ArmorItem.Type type) {
		return 0;
	}

	@Override
	public int getDefenseForType(ArmorItem.Type type) {
		return type == ArmorItem.Type.HELMET ? 2 : 0;
	}

	@Override
	public int getEnchantmentValue() {
		return 0;
	}

	@Override
	public SoundEvent getEquipSound() {
		return SoundEvents.ARMOR_EQUIP_IRON;
	}

	@Override
	public Ingredient getRepairIngredient() {
		return Ingredient.EMPTY;
	}

	@Override
	public String getName() {
		return "radaraddon:limb_helmet";
	}

	@Override
	public float getToughness() {
		return 0.0F;
	}

	@Override
	public float getKnockbackResistance() {
		return 0.0F;
	}
}
