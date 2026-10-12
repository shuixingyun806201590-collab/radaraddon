package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.guidance.aam.AamKind;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;

/**
 * Launcher ammo FIFO: which portable AA round is next to fire.
 * 1 = portableantiairmissile (IR only), 2 = portableantiairmissile_2 (IR+radar).
 */
public final class AaLauncherAmmo {
	public static final String AMMO_KEY = AntiairLauncherMountFire.AMMO_KEY;
	public static final String KINDS_KEY = "aa_ammo_kinds";

	private AaLauncherAmmo() {}

	public static boolean isAaAmmo(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return false;
		Item item = stack.getItem();
		return item == MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILE.get()
				|| item == MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILE_2.get();
	}

	/** 1=IR-only, 2=IR+radar */
	public static int variantOf(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return 0;
		if (stack.getItem() == MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILE_2.get()) return 2;
		if (stack.getItem() == MianbaosModernwarfareModItems.PORTABLEANTIAIRMISSILE.get()) return 1;
		return 0;
	}

	public static AamKind kindOfVariant(int variant) {
		return variant == 2 ? AamKind.AA_IR_RADAR : AamKind.IR_FOX2;
	}

	public static void pushLoad(BlockEntity be, int variant) {
		if (be == null || variant < 1 || variant > 2) return;
		CompoundTag data = be.getPersistentData();
		ListTag list = data.getList(KINDS_KEY, Tag.TAG_BYTE);
		list.add(net.minecraft.nbt.ByteTag.valueOf((byte) variant));
		data.put(KINDS_KEY, list);
		data.putDouble(AMMO_KEY, data.getDouble(AMMO_KEY) + 1.0);
	}

	/** Pop next round kind (defaults to 2 for legacy ammo without FIFO). */
	public static int popVariant(BlockEntity be) {
		if (be == null) return 2;
		CompoundTag data = be.getPersistentData();
		double ammo = data.getDouble(AMMO_KEY);
		if (ammo < 1.0) return 0;
		data.putDouble(AMMO_KEY, ammo - 1.0);
		ListTag list = data.getList(KINDS_KEY, Tag.TAG_BYTE);
		if (!list.isEmpty()) {
			byte v = list.get(0) instanceof net.minecraft.nbt.ByteTag bt ? bt.getAsByte() : (byte) 2;
			list.remove(0);
			data.put(KINDS_KEY, list);
			return v == 1 ? 1 : 2;
		}
		// 旧档只有 missileammo：按高速弹（红外+雷达）处理
		return 2;
	}

	/** 生成实体被取消时把刚取出的弹恢复到 FIFO 头，保证弹数与顺序都不变。 */
	public static void restoreFront(BlockEntity be, int variant) {
		if (be == null || variant <= 0) return;
		CompoundTag data = be.getPersistentData();
		ListTag list = data.getList(KINDS_KEY, Tag.TAG_BYTE);
		list.add(0, net.minecraft.nbt.ByteTag.valueOf((byte) (variant == 1 ? 1 : 2)));
		data.put(KINDS_KEY, list);
		data.putDouble(AMMO_KEY, data.getDouble(AMMO_KEY) + 1.0);
	}

	public static void tagMissile(Entity missile, int variant) {
		if (missile == null) return;
		kindOfVariant(variant <= 0 ? 2 : variant).tag(missile);
	}

	public static int ammoCount(BlockEntity be) {
		if (be == null) return 0;
		return (int) Math.max(0, Math.floor(be.getPersistentData().getDouble(AMMO_KEY)));
	}
}
