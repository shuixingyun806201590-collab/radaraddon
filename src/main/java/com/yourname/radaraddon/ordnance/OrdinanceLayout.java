package com.yourname.radaraddon.ordnance;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * 从发动机到弹头的一整根，全部顶层类型，禁止挂到 EventBus。
 */
public final class OrdinanceLayout {

	public final List<BlockPos> fromTail;
	public final byte[] kinds;
	public final int charges;
	public final Direction axis;
	public final Vec3 yardCenter;

	public OrdinanceLayout(List<BlockPos> fromTail, byte[] kinds, int charges, Direction axis, Vec3 yardCenter) {
		this.fromTail = fromTail;
		this.kinds = kinds;
		this.charges = charges;
		this.axis = axis;
		this.yardCenter = yardCenter;
	}

	public int length() {
		return kinds == null ? 0 : kinds.length;
	}

	public float hePower() {
		return OrdinanceLaunch.hePowerFromYield(
				Math.max(0, charges) * OrdinanceTankBlockEntity.LEGACY_HE,
				OrdinanceKind.countFillers(kinds));
	}

	public BlockPos corePos() {
		if (fromTail == null || kinds == null) {
			return null;
		}
		BlockPos ecm = null;
		for (int i = 0; i < kinds.length && i < fromTail.size(); i++) {
			OrdinanceKind k = OrdinanceKind.fromCode(kinds[i] & 0xFF);
			if (k.isGuide()) {
				return fromTail.get(i);
			}
			if (k == OrdinanceKind.ECM && ecm == null) {
				ecm = fromTail.get(i);
			}
		}
		if (ecm != null) {
			return ecm;
		}
		return fromTail.isEmpty() ? null : fromTail.get(0);
	}

	public OrdinanceKind noseKind() {
		return OrdinanceKind.noseFromLayout(kinds);
	}

	public OrdinanceKind guideKind() {
		if (kinds == null) {
			return null;
		}
		for (byte b : kinds) {
			OrdinanceKind k = OrdinanceKind.fromCode(b & 0xFF);
			if (k == OrdinanceKind.ECM) {
				continue;
			}
			if (k.isGuide()) {
				return k.asGuidance();
			}
		}
		return null;
	}

	public boolean hasEcm() {
		if (kinds == null) {
			return false;
		}
		for (byte b : kinds) {
			if (OrdinanceKind.fromCode(b & 0xFF) == OrdinanceKind.ECM) {
				return true;
			}
		}
		return false;
	}
}
