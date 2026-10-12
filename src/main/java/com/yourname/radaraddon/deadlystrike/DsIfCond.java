package com.yourname.radaraddon.deadlystrike;

/**
 * 通用「如果」积木的条件。顶层枚举。
 */
public enum DsIfCond {
	TARGET,
	INBOUND,
	AMMO,
	RACK,
	CLOSING,
	RANGE,
	SPEED,
	ALT,
	NOSE,
	ROUNDS,
	DETECT,
	RADAR,
	WEPCLASS,
	FC_LOCK,
	AGM_LOCK;

	public boolean numeric() {
		return this == RANGE || this == SPEED || this == ALT || this == NOSE || this == ROUNDS
				|| this == DETECT || this == RADAR || this == WEPCLASS;
	}

	public String label() {
		if (this == INBOUND) {
			return "来袭导弹";
		}
		if (this == FC_LOCK) {
			return "火控雷达锁定";
		}
		if (this == AGM_LOCK) {
			return "AGM锁定";
		}
		if (this == AMMO) {
			return "有弹药";
		}
		if (this == RACK) {
			return "有挂架";
		}
		if (this == CLOSING) {
			return "正在接近";
		}
		if (this == RANGE) {
			return "距敌";
		}
		if (this == SPEED) {
			return "速度";
		}
		if (this == ALT) {
			return "离目标高";
		}
		if (this == NOSE) {
			return "机头对准";
		}
		if (this == ROUNDS) {
			return "剩余弹数";
		}
		if (this == DETECT) {
			return "探测率";
		}
		if (this == RADAR) {
			return "雷达距";
		}
		if (this == WEPCLASS) {
			return "武器大类";
		}
		return "有目标";
	}

	public boolean matches(DsWorldView view, DsIfCmp cmp, double value) {
		if (view == null) {
			return false;
		}
		if (!numeric()) {
			if (this == INBOUND) {
				return view.inbound;
			}
			if (this == FC_LOCK) {
				return view.fcLock;
			}
			if (this == AGM_LOCK) {
				return DsAgmLock.held(view.shipId);
			}
			if (this == AMMO) {
				return view.ammo;
			}
			if (this == RACK) {
				return view.rackSlots > 0;
			}
			if (this == CLOSING) {
				return view.closing;
			}
			return view.suggestedTarget != 0L;
		}
		double x = sample(view);
		DsIfCmp how = cmp == null ? DsIfCmp.LT : cmp;
		if (how == DsIfCmp.GT) {
			return x > value;
		}
		if (how == DsIfCmp.EQ) {
			return Math.abs(x - value) < 0.51;
		}
		return x < value;
	}

	public double sample(DsWorldView view) {
		if (view == null) {
			return 0.0;
		}
		if (this == RANGE) {
			return view.rangeHoriz();
		}
		if (this == SPEED) {
			return view.speed;
		}
		if (this == ALT) {
			if (Double.isFinite(view.altAbove)) {
				return view.altAbove;
			}
			return view.pos.y;
		}
		if (this == NOSE) {
			return view.noseDot * 100.0;
		}
		if (this == ROUNDS) {
			return view.rounds;
		}
		if (this == DETECT) {
			return view.detectPct;
		}
		if (this == RADAR) {
			return view.radarRange;
		}
		if (this == WEPCLASS) {
			return view.wepClass;
		}
		return 0.0;
	}

	public float defaultValue() {
		if (this == SPEED) {
			return 48.0f;
		}
		if (this == ALT) {
			return 80.0f;
		}
		if (this == NOSE) {
			return 50.0f;
		}
		if (this == ROUNDS) {
			return 2.0f;
		}
		if (this == DETECT) {
			return 50.0f;
		}
		if (this == RADAR) {
			return 400.0f;
		}
		if (this == WEPCLASS) {
			return 0.0f;
		}
		return 400.0f;
	}

	public static DsIfCond byOrdinal(int ordinal) {
		DsIfCond[] all = values();
		if (ordinal < 0 || ordinal >= all.length) {
			return RANGE;
		}
		return all[ordinal];
	}
}
