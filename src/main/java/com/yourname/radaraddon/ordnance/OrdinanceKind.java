package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * 模块化弹道导弹段类型。CORE 与 GUIDE_ARH 都是主动制导中段（药心）。ordinal 保持兼容。
 */
public enum OrdinanceKind {
	MOTOR,
	CHARGE,
	CORE,
	NOSE,
	NOSE_AP,
	NOSE_GAS,
	NOSE_NUKE,
	NOSE_CLUSTER,
	NOSE_NAPALM,
	GUIDE_SARH,
	GUIDE_ARH,
	GUIDE_LASER,
	ECM,
	/** 装药部：无制导，每段 +6 爆炸威力。必须追加在末尾，勿插入以免旧 ordinal 错位。 */
	FILLER;

	@Nullable
	public static OrdinanceKind of(@Nullable Block block) {
		if (block instanceof OrdinanceCoreBlock) {
			return CORE;
		}
		if (block instanceof OrdinancePartBlock part) {
			return part.kind();
		}
		return null;
	}

	@Nullable
	public static OrdinanceKind of(@Nullable BlockState state) {
		return state == null ? null : of(state.getBlock());
	}

	public static boolean isSeekerBlock(@Nullable Block block) {
		OrdinanceKind k = of(block);
		return k != null && k.isSeeker();
	}

	public static OrdinanceKind fromCode(int code) {
		OrdinanceKind[] all = values();
		if (code < 0 || code >= all.length) {
			return CHARGE;
		}
		return all[code];
	}

	public boolean isTank() {
		return this == CHARGE;
	}

	public boolean isFiller() {
		return this == FILLER;
	}

	public static int countFillers(@Nullable byte[] kinds) {
		if (kinds == null) {
			return 0;
		}
		int n = 0;
		for (byte b : kinds) {
			if (fromCode(b & 0xFF).isFiller()) {
				n++;
			}
		}
		return n;
	}

	public boolean isNose() {
		return this == NOSE || this == NOSE_AP || this == NOSE_GAS
				|| this == NOSE_NUKE || this == NOSE_CLUSTER || this == NOSE_NAPALM;
	}

	/** 从尾到头找真正的弹头，避免装药/发动机在数组末尾时被当成弹头。 */
	public static OrdinanceKind noseFromLayout(@Nullable byte[] kinds) {
		if (kinds == null || kinds.length == 0) {
			return NOSE;
		}
		for (int i = kinds.length - 1; i >= 0; i--) {
			OrdinanceKind k = fromCode(kinds[i] & 0xFF);
			if (k.isNose()) {
				return k;
			}
		}
		return fromCode(kinds[kinds.length - 1] & 0xFF);
	}

	/** 凝固/毒气/核要贴地再炸，禁止高空近炸引信。 */
	public boolean wantsProximityFuse() {
		return this != NOSE_NAPALM && this != NOSE_GAS && this != NOSE_NUKE;
	}

	/** 中段：药心/主动、半主动、激光。对抗舱可单独成弹，也可和其中一段并存。 */
	public boolean isSeeker() {
		return this == CORE || this == GUIDE_SARH || this == GUIDE_ARH
				|| this == GUIDE_LASER || this == ECM;
	}

	public boolean isArh() {
		return this == CORE || this == GUIDE_ARH;
	}

	/** SARH/ARH/激光（药心算主动）。对抗没有寻的头。 */
	public boolean isGuide() {
		return this == CORE || this == GUIDE_SARH || this == GUIDE_ARH || this == GUIDE_LASER;
	}

	public OrdinanceKind asGuidance() {
		return isArh() ? GUIDE_ARH : this;
	}

	public boolean isMid() {
		return isTank() || isFiller() || isSeeker();
	}

	public BlockState visualState() {
		return visualState(false);
	}

	public BlockState visualState(boolean legacy) {
		Block block = switch (this) {
			case MOTOR -> RadarAddonMod.ORDINANCE_THRUSTER.get();
			case CHARGE -> RadarAddonMod.ORDINANCE_INLINE_WARHEAD.get();
			case CORE -> RadarAddonMod.ORDINANCE_CORE.get();
			case NOSE -> RadarAddonMod.ORDINANCE_HEAVY_WARHEAD.get();
			case NOSE_AP -> RadarAddonMod.ORDINANCE_WARHEAD_AP.get();
			case NOSE_GAS -> RadarAddonMod.ORDINANCE_WARHEAD_GAS.get();
			case NOSE_NUKE -> RadarAddonMod.ORDINANCE_WARHEAD_NUKE.get();
			case NOSE_CLUSTER -> RadarAddonMod.ORDINANCE_WARHEAD_CLUSTER.get();
			case NOSE_NAPALM -> RadarAddonMod.ORDINANCE_WARHEAD_NAPALM.get();
			case GUIDE_SARH -> RadarAddonMod.ORDINANCE_GUIDE_SARH.get();
			case GUIDE_ARH -> RadarAddonMod.ORDINANCE_GUIDE_ARH.get();
			case GUIDE_LASER -> RadarAddonMod.ORDINANCE_GUIDE_LASER.get();
			case ECM -> RadarAddonMod.ORDINANCE_ECM.get();
			case FILLER -> RadarAddonMod.ORDINANCE_CHARGE.get();
		};
		return OrdinanceLook.apply(block.defaultBlockState(), legacy);
	}
}
