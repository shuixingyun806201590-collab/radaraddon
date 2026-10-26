package com.yourname.radaraddon.cannon.naval;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.MountedBigCannonContraption;
import rbasamoyai.createbigcannons.cannons.big_cannons.BigCannonBlock;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 巨炮方块/炮弹识别。顶层类，禁止内部类型。
 */
public final class NavalCannonIds {

	private NavalCannonIds() {}

	public static boolean isNavalBlock(@Nullable Block block) {
		return block instanceof NavalCannonTubeBlock || block instanceof NavalScrewBreechBlock;
	}

	public static boolean isNavalMunition(@Nullable Block block) {
		return block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalPowderChargeBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalApShellBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalHeShellBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalNukeShellBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodBlock
				|| block instanceof com.yourname.radaraddon.munitions.big_cannon.NavalApShotBlock;
	}

	public static boolean isNavalBlock(@Nullable BlockState state) {
		return state != null && isNavalBlock(state.getBlock());
	}

	/** 炮里有任意一块巨炮方块（装填/特效/火控识别用）。 */
	public static boolean isNavalContraption(@Nullable MountedBigCannonContraption cannon) {
		return (kind(cannon) & KIND_ANY) != 0;
	}

	/**
	 * 整门炮的 CBC 炮管成员（{@link BigCannonBlock}）全是巨炮方块，才算巨炮炮身。
	 * 只有这种炮才给巨炮的安全药量；CBC 钢管配巨炮闩之类的混装保持 CBC 原值。
	 */
	public static boolean isAllNavalCannon(@Nullable MountedBigCannonContraption cannon) {
		return (kind(cannon) & KIND_ALL) != 0;
	}

	private static final int KIND_ANY = 1;
	private static final int KIND_ALL = 2;
	/** 炮在组装时整体重建，方块组成不再变；按对象缓存，炮被回收时随弱键消失。 */
	private static final Map<MountedBigCannonContraption, Byte> KIND_CACHE =
			Collections.synchronizedMap(new WeakHashMap<>());

	private static int kind(@Nullable MountedBigCannonContraption cannon) {
		if (cannon == null) {
			return 0;
		}
		Byte cached = KIND_CACHE.get(cannon);
		if (cached != null) {
			return cached;
		}
		Map<BlockPos, StructureTemplate.StructureBlockInfo> blocks = cannon.getBlocks();
		if (blocks == null || blocks.isEmpty()) {
			return 0; // 还没装好，不缓存
		}
		int k = classify(blocks.values());
		KIND_CACHE.put(cannon, (byte) k);
		return k;
	}

	static int classify(Iterable<StructureTemplate.StructureBlockInfo> infos) {
		boolean any = false;
		boolean allNaval = true;
		int members = 0;
		for (StructureTemplate.StructureBlockInfo info : infos) {
			if (info == null || info.state() == null) {
				continue;
			}
			Block block = info.state().getBlock();
			boolean naval = isNavalBlock(block);
			any |= naval;
			if (block instanceof BigCannonBlock || naval) {
				members++;
				allNaval &= naval;
			}
		}
		return (any ? KIND_ANY : 0) | (members > 0 && allNaval ? KIND_ALL : 0);
	}

	/** 巨炮自有炮弹（HE/AP/核/实心/登陆舱）。按类型判，不看类名字符串。 */
	public static boolean isNavalProjectile(@Nullable Entity entity) {
		return entity instanceof com.yourname.radaraddon.munitions.big_cannon.NavalFuzedShellProjectile
				|| entity instanceof com.yourname.radaraddon.munitions.big_cannon.NavalApShotProjectile
				|| entity instanceof com.yourname.radaraddon.munitions.big_cannon.NavalLandingPodProjectile;
	}
}
