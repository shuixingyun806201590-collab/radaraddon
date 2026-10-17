package com.yourname.radaraddon.deadlystrike.v2;

/** Pure prerequisites. Does not read the world. Arbiter does not call this. */
public final class DsActionPrereq {
	private DsActionPrereq() {}

	public static DsActionVerdict check(DsActionPrereqInput in) {
		if (in == null || in.kind() == null) return DsActionVerdict.NO_WEAPON;
		DsWeaponStock stock = in.stock();
		if (stock == null || !stock.present) return DsActionVerdict.NO_WEAPON;
		if (stock.ammo == 0) return DsActionVerdict.NO_AMMO;
        if (stock.ammo < 0) return DsActionVerdict.UNKNOWN_STOCK;
		if (stock.cooldown > 0) return DsActionVerdict.COOLDOWN;
		DsActionKind kind = in.kind();
		if (in.selfDefenseActive() && (kind == DsActionKind.PGM_RELEASE || kind == DsActionKind.TORPEDO_RELEASE)) {
			return DsActionVerdict.SELF_DEFENSE;
		}
		if (kind == DsActionKind.PGM_RELEASE) {
			DsGuidanceHint hint = in.guidanceHint() == null ? DsGuidanceHint.NONE : in.guidanceHint();
			if (hint == DsGuidanceHint.GPS) {
				if (!in.hasFixPoint()) return DsActionVerdict.NEED_FIX_POINT;
			} else if (hint == DsGuidanceHint.LASER) {
				if (!in.hasLaserSource()) return DsActionVerdict.NEED_LASER;
			} else if (hint == DsGuidanceHint.TV) {
				if (!in.hasOpticalLock()) return DsActionVerdict.NEED_LOCK;
			} else {
				return DsActionVerdict.NEED_FIX_POINT;
			}
		}
		if (kind == DsActionKind.TORPEDO_RELEASE && !in.envelopeOk()) {
			return DsActionVerdict.OUT_OF_ENVELOPE;
		}
		if (kind == DsActionKind.ARM_FIRE && !in.emitterCueInCone()) {
			return DsActionVerdict.NEED_EMITTER;
		}
		return DsActionVerdict.OK;
	}
}
