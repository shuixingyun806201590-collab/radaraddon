package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;

/**
 * 发射瞬间的油/当量/导引快照。只读已有 BE，不 getBlockEntity。
 */
public final class OrdinanceBuild {

	public static final int TANK_CAP = 10000;
	public static final double RANGE_PER_FUEL = 1.2;
	public static final float DEFAULT_ACCEL = 1.0F;

	public final byte[] kinds;
	public final int dieselFilled;
	public final int dieselQuota;
	public final int heUnits;
	public final double rangeM;
	public final float midAccel;
	public final float termAccel;
	public final boolean fuelReady;
	public final OrdinanceKind nose;
	@Nullable
	public final OrdinanceKind guide;
	public final boolean ecm;

	public OrdinanceBuild(byte[] kinds, int dieselFilled, int dieselQuota, int heUnits, double rangeM,
			float midAccel, float termAccel, boolean fuelReady, OrdinanceKind nose,
			@Nullable OrdinanceKind guide, boolean ecm) {
		this.kinds = kinds;
		this.dieselFilled = dieselFilled;
		this.dieselQuota = dieselQuota;
		this.heUnits = heUnits;
		this.rangeM = rangeM;
		this.midAccel = midAccel;
		this.termAccel = termAccel;
		this.fuelReady = fuelReady;
		this.nose = nose == null ? OrdinanceKind.NOSE : nose;
		this.guide = guide;
		this.ecm = ecm;
	}

	public float hePower() {
		return OrdinanceLaunch.hePowerFromYield(heUnits, OrdinanceKind.countFillers(kinds));
	}

	public int fuelPct() {
		if (dieselQuota <= 0) {
			return 100;
		}
		return Mth.clamp((dieselFilled * 100) / dieselQuota, 0, 100);
	}

	public static OrdinanceBuild from(Level level, OrdinanceLayout layout) {
		int dieselQ = 0;
		int dieselF = 0;
		int he = 0;
		float mid = DEFAULT_ACCEL;
		float term = DEFAULT_ACCEL;
		if (layout != null && layout.fromTail != null) {
			for (int i = 0; i < layout.fromTail.size(); i++) {
				BlockPos p = layout.fromTail.get(i);
				OrdinanceKind k = i < layout.kinds.length
						? OrdinanceKind.fromCode(layout.kinds[i] & 0xFF) : null;
				BlockEntity be = ExistingBlockEntities.get(level, p);
				if (k != null && k.isTank()) {
					if (be instanceof OrdinanceTankBlockEntity tank) {
						dieselQ += tank.dieselQuota();
						dieselF += tank.dieselFilled();
						he += tank.heQuota();
					} else {
						he += OrdinanceTankBlockEntity.LEGACY_HE;
					}
				}
				if (k == OrdinanceKind.MOTOR && be instanceof OrdinanceEngineBlockEntity eng) {
					mid = eng.midAccel();
					term = eng.termAccel();
				}
			}
		}
		return finish(layout, dieselF, dieselQ, he, mid, term);
	}

	public static OrdinanceBuild fromContraption(Contraption contraption, OrdinanceLayout layout) {
		int dieselQ = 0;
		int dieselF = 0;
		int he = 0;
		float mid = DEFAULT_ACCEL;
		float term = DEFAULT_ACCEL;
		if (contraption != null && layout != null && layout.fromTail != null) {
			for (int i = 0; i < layout.fromTail.size(); i++) {
				BlockPos local = layout.fromTail.get(i);
				OrdinanceKind k = i < layout.kinds.length
						? OrdinanceKind.fromCode(layout.kinds[i] & 0xFF) : null;
				BlockEntity be = contraption.presentBlockEntities.get(local);
				if (k != null && k.isTank()) {
					if (be instanceof OrdinanceTankBlockEntity tank) {
						dieselQ += tank.dieselQuota();
						dieselF += tank.dieselFilled();
						he += tank.heQuota();
					} else {
						he += OrdinanceTankBlockEntity.LEGACY_HE;
					}
				}
				if (k == OrdinanceKind.MOTOR && be instanceof OrdinanceEngineBlockEntity eng) {
					mid = eng.midAccel();
					term = eng.termAccel();
				}
			}
		}
		return finish(layout, dieselF, dieselQ, he, mid, term);
	}

	private static OrdinanceBuild finish(@Nullable OrdinanceLayout layout, int dieselF, int dieselQ, int he,
			float mid, float term) {
		byte[] kinds = layout == null || layout.kinds == null
				? new byte[]{(byte) OrdinanceKind.MOTOR.ordinal(), (byte) OrdinanceKind.CORE.ordinal(),
				(byte) OrdinanceKind.NOSE.ordinal()}
				: layout.kinds.clone();
		boolean ready = dieselQ <= 0 || dieselF >= dieselQ;
		double range = dieselQ <= 0
				? OrdinanceBallisticFlight.RANGE_M
				: Math.min(OrdinanceBallisticFlight.RANGE_M, dieselF * RANGE_PER_FUEL);
		OrdinanceKind nose = layout == null ? OrdinanceKind.NOSE : layout.noseKind();
		if (!nose.isNose()) {
			nose = OrdinanceKind.NOSE;
		}
		return new OrdinanceBuild(kinds, dieselF, dieselQ, Math.max(0, he), range, mid, term, ready,
				nose, layout == null ? null : layout.guideKind(), layout != null && layout.hasEcm());
	}

	public static int fuelPctAtCore(LevelAccessor level, BlockPos corePos) {
		OrdinanceBuild build = buildAt(level, corePos);
		return build == null ? 0 : build.fuelPct();
	}

	public static boolean fuelReadyAtCore(LevelAccessor level, BlockPos corePos) {
		OrdinanceBuild build = buildAt(level, corePos);
		return build != null && build.fuelReady;
	}

	@Nullable
	private static OrdinanceBuild buildAt(LevelAccessor level, BlockPos corePos) {
		if (!(level instanceof Level lv) || corePos == null) {
			return null;
		}
		OrdinanceLayout layout = OrdinanceScan.scanWorldOrMount(lv, corePos);
		if (layout == null) {
			return null;
		}
		BlockEntity be = ExistingBlockEntities.get(lv, corePos);
		if (com.yourname.radaraddon.cannon.CannonScopeAim.isMount(be)) {
			var poce = com.yourname.radaraddon.cannon.CannonScopeAim.contraptionOf(be);
			if (poce != null && poce.getContraption() != null) {
				return fromContraption(poce.getContraption(), layout);
			}
		}
		return from(lv, layout);
	}

	public void stamp(CompoundTag dst) {
		if (dst == null) {
			return;
		}
		dst.putInt(OrdinanceBallisticFlight.NBT_FUEL, dieselFilled);
		dst.putInt(OrdinanceBallisticFlight.NBT_FUEL_LEFT, dieselFilled);
		dst.putInt(OrdinanceBallisticFlight.NBT_FUEL_Q, dieselQuota);
		dst.putInt(OrdinanceBallisticFlight.NBT_HE, heUnits);
		dst.putDouble(OrdinanceBallisticFlight.NBT_RANGE, rangeM);
		dst.putFloat(OrdinanceBallisticFlight.NBT_MID, midAccel);
		dst.putFloat(OrdinanceBallisticFlight.NBT_TERM, termAccel);
		dst.putByte(OrdinanceBallisticFlight.NBT_NOSE, (byte) nose.ordinal());
		dst.putByte(OrdinanceBallisticFlight.NBT_GUIDE, guide == null ? (byte) -1 : (byte) guide.ordinal());
		dst.putBoolean(OrdinanceBallisticFlight.NBT_ECM, ecm);
	}

	public static double rangeOf(CompoundTag nbt) {
		if (nbt != null && nbt.contains(OrdinanceBallisticFlight.NBT_RANGE)) {
			double r = nbt.getDouble(OrdinanceBallisticFlight.NBT_RANGE);
			if (r > 1.0) {
				return Math.min(OrdinanceBallisticFlight.RANGE_M, r);
			}
		}
		return OrdinanceBallisticFlight.RANGE_M;
	}
}
