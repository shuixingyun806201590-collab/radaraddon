package com.yourname.radaraddon.deadlystrike;

/**
 * 作战程序图的节点种类。顶层枚举。新种类只追加在末尾。
 */
public enum DsNodeKind {
	START,
	IF_TARGET,
	IF_RACK,
	IF_ORD,
	ENGAGE,
	DEFEND,
	HOLD,
	RTB,
	IF_AMMO,
	IF_INBOUND,
	IF_GUN,
	IF_NEAR,
	IF_CLOSE,
	IF,
	TURN_LEFT,
	TURN_RIGHT,
	SPEED_DOWN,
	SPEED_UP,
	CLIMB,
	DIVE,
	FACE,
	SEPARATE,
	FIRE_CLOSE,
	FIRE_FAR,
	FIRE_GUN,
	CHAFF,
	IF_RANGE_LT,
	IF_RANGE_GT,
	IF_SPEED_LT,
	IF_SPEED_GT,
	IF_ALT_LT,
	IF_ALT_GT,
	IF_NOSE,
	IF_CLOSING,
	IF_ROUNDS,
	CFG_FLIGHT,
	CFG_AIR,
	CFG_SURVIVE,
	CFG_WEAPON,
	CFG_POLICY,
	CFG_LOADOUT,
	CFG_SPEED,
	CFG_AMMO,
	CFG_WEPKIND,
	CFG_YAW_RATE,
	CFG_PITCH_RATE,
	IF_RADAR,
	WAIT,
	IF_DETECT,
	COOLDOWN,
	GOTO,
	CFG_WEPCLASS,
	SET_VAR,
	IF_FC_LOCK,
	TURN_BEAM,
	CLIMB_BY,
	DIVE_BY,
	TURN_CRANK,
	NOTE,
	CFG_LOCK_CONE,
	CFG_LOCK_SEC,
	CFG_TRACK_CONE,
	IF_AGM_LOCK,
	TAIL_GUN;

	public boolean branch() {
		return this == IF_TARGET || this == IF_RACK || this == IF_ORD
				|| this == IF_AMMO || this == IF_INBOUND || this == IF_GUN
				|| this == IF_NEAR || this == IF_CLOSE || this == IF
				|| this == IF_RANGE_LT || this == IF_RANGE_GT
				|| this == IF_SPEED_LT || this == IF_SPEED_GT
				|| this == IF_ALT_LT || this == IF_ALT_GT
				|| this == IF_NOSE || this == IF_CLOSING || this == IF_ROUNDS
				|| this == IF_RADAR || this == IF_DETECT || this == IF_FC_LOCK
				|| this == IF_AGM_LOCK;
	}

	public boolean motion() {
		return this == TURN_LEFT || this == TURN_RIGHT || this == SPEED_DOWN || this == SPEED_UP
				|| this == CLIMB || this == DIVE || this == FACE || this == SEPARATE
				|| this == TURN_BEAM || this == CLIMB_BY || this == DIVE_BY || this == TURN_CRANK;
	}

	public boolean combat() {
		return this == ENGAGE || this == DEFEND || this == HOLD || this == RTB
				|| this == FIRE_CLOSE || this == FIRE_FAR || this == FIRE_GUN || this == CHAFF
				|| this == WAIT || this == COOLDOWN || this == GOTO || this == SET_VAR || this == NOTE
				|| this == TAIL_GUN;
	}

	public boolean tune() {
		return this == CFG_FLIGHT || this == CFG_AIR || this == CFG_SURVIVE || this == CFG_WEAPON
				|| this == CFG_POLICY || this == CFG_LOADOUT
				|| this == CFG_SPEED || this == CFG_AMMO || this == CFG_WEPKIND
				|| this == CFG_YAW_RATE || this == CFG_PITCH_RATE
				|| this == CFG_LOCK_CONE || this == CFG_LOCK_SEC || this == CFG_TRACK_CONE;
	}

	public boolean knob() {
		return this == CFG_SPEED || this == CFG_AMMO || this == CFG_WEPKIND
				|| this == CFG_YAW_RATE || this == CFG_PITCH_RATE
				|| this == CFG_WEPCLASS
				|| this == CFG_LOCK_CONE || this == CFG_LOCK_SEC || this == CFG_TRACK_CONE;
	}

	public boolean presetCycle() {
		return this == CFG_FLIGHT || this == CFG_AIR || this == CFG_SURVIVE || this == CFG_WEAPON
				|| this == CFG_POLICY || this == CFG_LOADOUT || this == CFG_WEPKIND
				|| this == CFG_WEPCLASS;
	}

	public boolean hasArg() {
		return this == IF || this == TURN_LEFT || this == TURN_RIGHT
				|| this == SPEED_DOWN || this == SPEED_UP || this == CLIMB || this == DIVE
				|| this == IF_RANGE_LT || this == IF_RANGE_GT
				|| this == IF_SPEED_LT || this == IF_SPEED_GT
				|| this == IF_ALT_LT || this == IF_ALT_GT
				|| this == IF_NOSE || this == IF_ROUNDS
				|| this == IF_DETECT || this == WAIT || this == COOLDOWN
				|| this == FIRE_CLOSE || this == FIRE_FAR || this == FIRE_GUN
				|| this == RTB || this == SET_VAR || this == CFG_WEPCLASS
				|| this == TURN_BEAM || this == CLIMB_BY || this == DIVE_BY || this == TURN_CRANK
				|| this == NOTE || this == TAIL_GUN
				|| this == CFG_LOCK_CONE || this == CFG_LOCK_SEC || this == CFG_TRACK_CONE;
	}

	public String label() {
		if (this == START) {
			return "起点";
		}
		if (this == IF_TARGET) {
			return "有目标";
		}
		if (this == IF_RACK) {
			return "有挂架";
		}
		if (this == IF_ORD) {
			return "有药心";
		}
		if (this == ENGAGE) {
			return "交战";
		}
		if (this == DEFEND) {
			return "防御";
		}
		if (this == HOLD) {
			return "待命";
		}
		if (this == RTB) {
			return "返航";
		}
		if (this == IF_AMMO) {
			return "有弹药";
		}
		if (this == IF_INBOUND) {
			return "来袭导弹";
		}
		if (this == IF_GUN) {
			return "距敌 < 100";
		}
		if (this == IF_NEAR) {
			return "距敌 < 300";
		}
		if (this == IF_CLOSE) {
			return "距敌 300~400";
		}
		if (this == IF) {
			return "如果";
		}
		if (this == TURN_LEFT) {
			return "向左转";
		}
		if (this == TURN_RIGHT) {
			return "向右转";
		}
		if (this == SPEED_DOWN) {
			return "匀减速";
		}
		if (this == SPEED_UP) {
			return "匀加速";
		}
		if (this == CLIMB) {
			return "爬升";
		}
		if (this == DIVE) {
			return "下滑";
		}
		if (this == FACE) {
			return "机头对准目标";
		}
		if (this == SEPARATE) {
			return "拉开";
		}
		if (this == FIRE_CLOSE) {
			return "射近距弹";
		}
		if (this == FIRE_FAR) {
			return "射远距弹";
		}
		if (this == FIRE_GUN) {
			return "机炮";
		}
		if (this == TAIL_GUN) {
			return "尾炮";
		}
		if (this == CHAFF) {
			return "投放诱饵";
		}
		if (this == IF_RANGE_LT) {
			return "距敌 <";
		}
		if (this == IF_RANGE_GT) {
			return "距敌 >";
		}
		if (this == IF_SPEED_LT) {
			return "速度 <";
		}
		if (this == IF_SPEED_GT) {
			return "速度 >";
		}
		if (this == IF_ALT_LT) {
			return "高度 <";
		}
		if (this == IF_ALT_GT) {
			return "高度 >";
		}
		if (this == IF_NOSE) {
			return "机头对准";
		}
		if (this == IF_CLOSING) {
			return "正在接近";
		}
		if (this == IF_ROUNDS) {
			return "弹数 <";
		}
		if (this == CFG_FLIGHT) {
			return "飞控全表";
		}
		if (this == CFG_AIR) {
			return "空战";
		}
		if (this == CFG_SURVIVE) {
			return "生存";
		}
		if (this == CFG_WEAPON) {
			return "武器细项";
		}
		if (this == CFG_POLICY) {
			return "交战策略";
		}
		if (this == CFG_LOADOUT) {
			return "速度弹药";
		}
		if (this == CFG_SPEED) {
			return "最大速度";
		}
		if (this == CFG_AMMO) {
			return "备弹";
		}
		if (this == CFG_WEPKIND) {
			return "武器小类";
		}
		if (this == CFG_WEPCLASS) {
			return "武器大类";
		}
		if (this == SET_VAR) {
			return "设变量";
		}
		if (this == CFG_YAW_RATE) {
			return "每拍水平转向";
		}
		if (this == CFG_PITCH_RATE) {
			return "每拍俯仰";
		}
		if (this == IF_RADAR) {
			return "进入雷达距";
		}
		if (this == WAIT) {
			return "等待";
		}
		if (this == IF_DETECT) {
			return "探测率 ≥";
		}
		if (this == COOLDOWN) {
			return "冷却";
		}
		if (this == GOTO) {
			return "回跳";
		}
		if (this == IF_FC_LOCK) {
			return "火控雷达锁定";
		}
		if (this == TURN_BEAM) {
			return "机头垂直来袭";
		}
		if (this == TURN_CRANK) {
			return "预备39线";
		}
		if (this == NOTE) {
			return "注释";
		}
		if (this == CFG_LOCK_CONE) {
			return "锁定锥角";
		}
		if (this == CFG_LOCK_SEC) {
			return "锁定秒";
		}
		if (this == CFG_TRACK_CONE) {
			return "跟踪锥角";
		}
		if (this == IF_AGM_LOCK) {
			return "如果AGM锁定";
		}
		if (this == CLIMB_BY) {
			return "爬升格";
		}
		if (this == DIVE_BY) {
			return "下滑格";
		}
		return "待命";
	}

	public static DsNodeKind byName(String name) {
		if (name == null || name.isBlank()) {
			return HOLD;
		}
		DsNodeKind[] all = values();
		for (int i = 0; i < all.length; i++) {
			if (all[i].name().equals(name)) {
				return all[i];
			}
		}
		return HOLD;
	}

	public static DsNodeKind byOrdinal(int ordinal) {
		DsNodeKind[] all = values();
		if (ordinal < 0 || ordinal >= all.length) {
			return START;
		}
		return all[ordinal];
	}
}
