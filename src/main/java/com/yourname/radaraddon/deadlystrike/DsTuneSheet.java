package com.yourname.radaraddon.deadlystrike;

/**
 * TAOV 机体积木的字段表和推荐档。顶层类，无内部类型。
 */
public final class DsTuneSheet {

	public static final int MAX = 24;
	public static final int GOOD = 0;
	public static final int MID = 1;
	public static final int POOR = 2;
	public static final int WEAPON_KINDS = 12;

	private DsTuneSheet() {
	}

	public static int len(DsNodeKind kind) {
		if (kind == DsNodeKind.CFG_FLIGHT) {
			return 14;
		}
		if (kind == DsNodeKind.CFG_AIR) {
			return 24;
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return 11;
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return 10;
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			return 12;
		}
		if (kind == DsNodeKind.CFG_LOADOUT) {
			return 3;
		}
		if (kind == DsNodeKind.CFG_SPEED || kind == DsNodeKind.CFG_AMMO
				|| kind == DsNodeKind.CFG_WEPKIND || kind == DsNodeKind.CFG_YAW_RATE
				|| kind == DsNodeKind.CFG_PITCH_RATE
				|| kind == DsNodeKind.CFG_LOCK_CONE || kind == DsNodeKind.CFG_LOCK_SEC
				|| kind == DsNodeKind.CFG_TRACK_CONE) {
			return 1;
		}
		return 0;
	}

	public static String name(DsNodeKind kind, int i) {
		String[] names = names(kind);
		if (names == null || i < 0 || i >= names.length) {
			return "项";
		}
		return names[i];
	}

	public static float step(DsNodeKind kind, int i) {
		float[] steps = steps(kind);
		if (steps == null || i < 0 || i >= steps.length) {
			return 1.0f;
		}
		return steps[i];
	}

	public static void fill(DsNodeKind kind, int preset, float[] dest) {
		float[] src = row(kind, preset);
		if (dest == null || src == null) {
			return;
		}
		int n = Math.min(dest.length, src.length);
		System.arraycopy(src, 0, dest, 0, n);
	}

	public static String presetLabel(DsNodeKind kind, int preset) {
		int p = clampPreset(preset);
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return p == GOOD ? "生存好" : p == POOR ? "生存差" : "生存中";
		}
		if (kind == DsNodeKind.CFG_WEAPON || kind == DsNodeKind.CFG_LOADOUT
				|| kind == DsNodeKind.CFG_WEPKIND) {
			return weaponLabel(preset);
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			int d = preset >= 1 && preset <= 5 ? preset : 2;
			return "难度" + d;
		}
		return p == GOOD ? "机动好" : p == POOR ? "机动差" : "机动中";
	}

	public static String weaponLabel(int kind) {
		if (kind == 0) {
			return "CBC高爆机炮";
		}
		if (kind == 1) {
			return "CBC穿甲机炮";
		}
		if (kind == 2) {
			return "鱼雷";
		}
		if (kind == 3) {
			return "火箭";
		}
		if (kind == 4) {
			return "本模近距弹";
		}
		if (kind == 5) {
			return "本模远距弹";
		}
		if (kind == 6) {
			return "本模机炮";
		}
		if (kind == 7) {
			return "小航弹";
		}
		if (kind == 8) {
			return "本模AGM";
		}
		if (kind == 9) {
			return "航空水雷";
		}
		if (kind == 10) {
			return "KH58反辐射";
		}
		if (kind == 11) {
			return "精确制导炸弹";
		}
		return "CBC高爆机炮";
	}

	public static boolean ourWeapon(int kind) {
		return kind >= 4 && kind <= 11;
	}

	public static String taovWeaponName(int kind) {
		if (kind == 0) {
			return "FLAK_AUTOCANNON";
		}
		if (kind == 1) {
			return "AP_AUTOCANNON";
		}
		if (kind == 2) {
			return "TORPEDO";
		}
		if (kind == 3) {
			return "HE_ROCKET";
		}
		return "";
	}

	public static String taovWeaponId(int kind) {
		if (kind == 0) {
			return "flak_autocannon";
		}
		if (kind == 1) {
			return "ap_autocannon";
		}
		if (kind == 2) {
			return "torpedo";
		}
		if (kind == 3) {
			return "he_rocket";
		}
		return "";
	}

	public static int clampPreset(int preset) {
		if (preset < 0) {
			return MID;
		}
		if (preset > POOR) {
			return POOR;
		}
		return preset;
	}

	public static int clampWeapon(int kind) {
		if (kind < 0) {
			return 0;
		}
		if (kind >= WEAPON_KINDS) {
			return WEAPON_KINDS - 1;
		}
		return kind;
	}

	public static int clampIndex(DsNodeKind kind, int i) {
		int n = len(kind);
		if (n <= 0) {
			return 0;
		}
		if (i < 0) {
			return 0;
		}
		if (i >= n) {
			return n - 1;
		}
		return i;
	}

	public static boolean flag(DsNodeKind kind, int i) {
		if (kind == DsNodeKind.CFG_AIR) {
			return i == 1;
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return i >= 8 && i <= 10;
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return i >= 6 && i <= 8;
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			return i >= 6 && i <= 11;
		}
		return false;
	}

	public static String format(DsNodeKind kind, int i, float v) {
		if (kind == DsNodeKind.CFG_LOADOUT && i == 1) {
			return weaponLabel(Math.round(v));
		}
		if (kind == DsNodeKind.CFG_WEPKIND && i == 0) {
			return weaponLabel(Math.round(v));
		}
		if (flag(kind, i)) {
			return v >= 0.5f ? "开" : "关";
		}
		float x = clampField(kind, i, v);
		float st = step(kind, i);
		if (st >= 1.0f) {
			return Integer.toString(Math.round(x));
		}
		if (st < 0.05f) {
			return String.format(java.util.Locale.ROOT, "%.2f", x);
		}
		return String.format(java.util.Locale.ROOT, "%.1f", x);
	}

	public static float clampField(DsNodeKind kind, int i, float v) {
		float[] lo = mins(kind);
		float[] hi = maxs(kind);
		float x = Float.isFinite(v) ? v : 0.0f;
		if (lo != null && i >= 0 && i < lo.length) {
			x = Math.max(lo[i], x);
		}
		if (hi != null && i >= 0 && i < hi.length) {
			x = Math.min(hi[i], x);
		}
		return x;
	}

	private static String[] names(DsNodeKind kind) {
		if (kind == DsNodeKind.CFG_FLIGHT) {
			return new String[]{
					"总增益", "偏航增益", "俯仰增益", "激进横滚", "平衡横滚", "角度容差",
					"最大扭转", "最大偏航", "最大俯仰", "速度", "速度增量", "速度增益",
					"角阻", "前进阻"};
		}
		if (kind == DsNodeKind.CFG_AIR) {
			return new String[]{
					"理想速度", "俯冲", "离开距离", "离开高度", "平飞速率", "俯冲速率",
					"平飞高度", "俯冲高度", "最终高度", "攻击安全高", "逃逸安全高", "激进攻击",
					"保守攻击", "规避最小转", "规避最大转", "变向概率", "启发距离", "接近软化",
					"最小RW", "最大RW", "转向角", "追击安全距", "追击离开距", "追击离开高"};
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return new String[]{
					"质量伤害阈", "质量截止", "浮力", "失效距离", "存活时间", "爆抗削弱",
					"装甲削弱", "保护时长", "加保护", "卡死追踪", "掉战利品"};
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return new String[]{
					"寿命", "炮口", "散布", "剩余", "开火冷却", "装填冷却",
					"附加船速", "附加角速度", "无重力", "炮口高度"};
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			return new String[]{
					"难度", "锁定", "冷却", "齐射", "近界", "远界",
					"挂架", "药心", "AAM", "SAM", "AGM", "机头"};
		}
		if (kind == DsNodeKind.CFG_LOADOUT) {
			return new String[]{"最大速度", "武器种类", "弹药"};
		}
		if (kind == DsNodeKind.CFG_SPEED) {
			return new String[]{"最大速度"};
		}
		if (kind == DsNodeKind.CFG_AMMO) {
			return new String[]{"备弹"};
		}
		if (kind == DsNodeKind.CFG_WEPKIND) {
			return new String[]{"武器种类"};
		}
		if (kind == DsNodeKind.CFG_YAW_RATE) {
			return new String[]{"每拍水平转向"};
		}
		if (kind == DsNodeKind.CFG_PITCH_RATE) {
			return new String[]{"每拍俯仰"};
		}
		if (kind == DsNodeKind.CFG_LOCK_CONE) {
			return new String[]{"锁定锥角"};
		}
		if (kind == DsNodeKind.CFG_LOCK_SEC) {
			return new String[]{"锁定秒"};
		}
		if (kind == DsNodeKind.CFG_TRACK_CONE) {
			return new String[]{"跟踪锥角"};
		}
		return null;
	}

	private static float[] steps(DsNodeKind kind) {
		if (kind == DsNodeKind.CFG_FLIGHT) {
			return new float[]{0.1f, 0.5f, 1.0f, 1.0f, 0.5f, 5.0f, 1.0f, 0.1f, 0.1f, 2.0f, 0.1f, 1.0f, 0.01f, 0.01f};
		}
		if (kind == DsNodeKind.CFG_AIR) {
			return new float[]{2.0f, 1.0f, 20.0f, 5.0f, 0.05f, 0.05f, 5.0f, 5.0f, 5.0f, 5.0f, 5.0f, 0.05f,
					0.05f, 0.05f, 0.05f, 0.05f, 20.0f, 0.1f, 0.05f, 0.05f, 5.0f, 5.0f, 20.0f, 5.0f};
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return new float[]{0.02f, 0.02f, 0.05f, 100.0f, 20.0f, 0.05f, 0.1f, 20.0f, 1.0f, 1.0f, 1.0f};
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return new float[]{20.0f, 0.5f, 1.0f, 1.0f, 4.0f, 20.0f, 1.0f, 1.0f, 1.0f, 1.0f};
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			return new float[]{1.0f, 4.0f, 4.0f, 1.0f, 40.0f, 200.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f};
		}
		if (kind == DsNodeKind.CFG_LOADOUT) {
			return new float[]{2.0f, 1.0f, 1.0f};
		}
		if (kind == DsNodeKind.CFG_SPEED) {
			return new float[]{2.0f};
		}
		if (kind == DsNodeKind.CFG_AMMO) {
			return new float[]{1.0f};
		}
		if (kind == DsNodeKind.CFG_WEPKIND) {
			return new float[]{1.0f};
		}
		if (kind == DsNodeKind.CFG_YAW_RATE || kind == DsNodeKind.CFG_PITCH_RATE) {
			return new float[]{0.5f};
		}
		if (kind == DsNodeKind.CFG_LOCK_CONE) {
			return new float[]{15.0f};
		}
		if (kind == DsNodeKind.CFG_LOCK_SEC) {
			return new float[]{0.5f};
		}
		if (kind == DsNodeKind.CFG_TRACK_CONE) {
			return new float[]{5.0f};
		}
		return null;
	}

	private static float[] mins(DsNodeKind kind) {
		if (kind == DsNodeKind.CFG_FLIGHT) {
			return new float[]{0.1f, 0.2f, 0.5f, 1.0f, 0.5f, 8.0f, 1.0f, 0.1f, 0.1f, 12.0f, 0.2f, 1.0f, 0.0f, 0.0f};
		}
		if (kind == DsNodeKind.CFG_AIR) {
			return new float[]{12.0f, 0.0f, 40.0f, 5.0f, 0.05f, 0.05f, 4.0f, 8.0f, 4.0f, 8.0f, 10.0f, 0.2f,
					0.2f, 0.1f, 0.2f, 0.0f, 40.0f, 0.2f, 0.05f, 0.1f, 5.0f, 8.0f, 40.0f, 8.0f};
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return new float[]{0.5f, 0.4f, 0.2f, 80.0f, 20.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f};
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return new float[]{20.0f, 0.2f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, -16.0f};
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			return new float[]{1.0f, 1.0f, 1.0f, 1.0f, 0.0f, 80.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f};
		}
		if (kind == DsNodeKind.CFG_LOADOUT) {
			return new float[]{12.0f, 0.0f, 0.0f};
		}
		if (kind == DsNodeKind.CFG_SPEED) {
			return new float[]{12.0f};
		}
		if (kind == DsNodeKind.CFG_AMMO) {
			return new float[]{0.0f};
		}
		if (kind == DsNodeKind.CFG_WEPKIND) {
			return new float[]{0.0f};
		}
		if (kind == DsNodeKind.CFG_YAW_RATE) {
			return new float[]{0.5f};
		}
		if (kind == DsNodeKind.CFG_PITCH_RATE) {
			return new float[]{0.0f};
		}
		if (kind == DsNodeKind.CFG_LOCK_CONE) {
			return new float[]{15.0f};
		}
		if (kind == DsNodeKind.CFG_LOCK_SEC) {
			return new float[]{0.5f};
		}
		if (kind == DsNodeKind.CFG_TRACK_CONE) {
			return new float[]{15.0f};
		}
		return null;
	}

	private static float[] maxs(DsNodeKind kind) {
		if (kind == DsNodeKind.CFG_FLIGHT) {
			return new float[]{2.0f, 12.0f, 24.0f, 40.0f, 12.0f, 80.0f, 24.0f, 4.0f, 4.0f, 72.0f, 4.0f, 40.0f, 0.3f, 0.3f};
		}
		if (kind == DsNodeKind.CFG_AIR) {
			return new float[]{72.0f, 1.0f, 1200.0f, 200.0f, 1.5f, 1.5f, 80.0f, 160.0f, 80.0f, 160.0f, 200.0f, 1.0f,
					1.0f, 2.0f, 3.0f, 1.0f, 1200.0f, 4.0f, 1.0f, 1.5f, 90.0f, 120.0f, 1200.0f, 200.0f};
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return new float[]{1.0f, 1.0f, 2.0f, 8000.0f, 2400.0f, 2.0f, 2.0f, 1200.0f, 1.0f, 1.0f, 1.0f};
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return new float[]{800.0f, 24.0f, 40.0f, 32.0f, 80.0f, 1200.0f, 1.0f, 1.0f, 1.0f, 16.0f};
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			return new float[]{5.0f, 200.0f, 200.0f, 8.0f, 8000.0f, 16000.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f};
		}
		if (kind == DsNodeKind.CFG_LOADOUT) {
			return new float[]{72.0f, 11.0f, 32.0f};
		}
		if (kind == DsNodeKind.CFG_SPEED) {
			return new float[]{72.0f};
		}
		if (kind == DsNodeKind.CFG_AMMO) {
			return new float[]{32.0f};
		}
		if (kind == DsNodeKind.CFG_WEPKIND) {
			return new float[]{11.0f};
		}
		if (kind == DsNodeKind.CFG_YAW_RATE || kind == DsNodeKind.CFG_PITCH_RATE) {
			return new float[]{30.0f};
		}
		if (kind == DsNodeKind.CFG_LOCK_CONE) {
			return new float[]{180.0f};
		}
		if (kind == DsNodeKind.CFG_LOCK_SEC) {
			return new float[]{30.0f};
		}
		if (kind == DsNodeKind.CFG_TRACK_CONE) {
			return new float[]{180.0f};
		}
		return null;
	}

	private static float[] row(DsNodeKind kind, int preset) {
		int p = kind == DsNodeKind.CFG_WEAPON ? 0 : clampPreset(preset);
		if (kind == DsNodeKind.CFG_FLIGHT) {
			if (p == GOOD) {
				return new float[]{1.0f, 5.0f, 12.0f, 20.0f, 4.0f, 28.0f, 12.0f, 1.8f, 1.8f, 56.0f, 2.2f, 20.0f, 0.03f, 0.03f};
			}
			if (p == POOR) {
				return new float[]{0.4f, 1.5f, 4.0f, 8.0f, 2.0f, 55.0f, 4.0f, 0.45f, 0.45f, 36.0f, 0.7f, 8.0f, 0.08f, 0.08f};
			}
			return new float[]{0.7f, 3.0f, 8.0f, 15.0f, 3.0f, 40.0f, 8.0f, 1.0f, 1.0f, 48.0f, 1.4f, 15.0f, 0.05f, 0.05f};
		}
		if (kind == DsNodeKind.CFG_AIR) {
			if (p == GOOD) {
				return new float[]{56.0f, 0.0f, 220.0f, 28.0f, 0.7f, 0.5f, 16.0f, 56.0f, 12.0f, 28.0f, 70.0f, 0.85f,
						0.5f, 0.8f, 1.6f, 0.65f, 240.0f, 1.2f, 0.15f, 0.7f, 24.0f, 20.0f, 220.0f, 28.0f};
			}
			if (p == POOR) {
				return new float[]{36.0f, 0.0f, 450.0f, 70.0f, 0.3f, 0.15f, 28.0f, 90.0f, 20.0f, 70.0f, 120.0f, 1.0f,
						0.7f, 0.25f, 0.5f, 0.3f, 420.0f, 2.0f, 0.3f, 0.45f, 40.0f, 50.0f, 450.0f, 70.0f};
			}
			return new float[]{48.0f, 0.0f, 300.0f, 40.0f, 0.5f, 0.3f, 20.0f, 70.0f, 15.0f, 40.0f, 90.0f, 0.95f,
					0.55f, 0.5f, 1.0f, 0.5f, 300.0f, 1.5f, 0.2f, 0.6f, 30.0f, 30.0f, 300.0f, 40.0f};
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			if (p == GOOD) {
				return new float[]{0.82f, 0.65f, 1.15f, 2400.0f, 800.0f, 0.08f, 0.4f, 400.0f, 1.0f, 1.0f, 0.0f};
			}
			if (p == POOR) {
				return new float[]{0.99f, 0.97f, 0.85f, 500.0f, 80.0f, 0.8f, 1.0f, 40.0f, 0.0f, 0.0f, 0.0f};
			}
			return new float[]{0.96f, 0.9f, 1.0f, 1300.0f, 290.0f, 0.25f, 1.0f, 200.0f, 0.0f, 1.0f, 0.0f};
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			int w = clampWeapon(preset);
			if (w == 0) {
				return new float[]{80.0f, 8.0f, 3.0f, 8.0f, 4.0f, 40.0f, 1.0f, 1.0f, 0.0f, 5.0f};
			}
			if (w == 1) {
				return new float[]{80.0f, 10.0f, 2.0f, 8.0f, 4.0f, 40.0f, 1.0f, 1.0f, 0.0f, 5.0f};
			}
			if (w == 2) {
				return new float[]{200.0f, 2.0f, 9.0f, 3.0f, 0.0f, 400.0f, 1.0f, 1.0f, 0.0f, 5.0f};
			}
			if (w == 3) {
				return new float[]{120.0f, 4.0f, 6.0f, 4.0f, 8.0f, 80.0f, 1.0f, 1.0f, 0.0f, 3.0f};
			}
			if (w == 7) {
				return new float[]{200.0f, 2.0f, 4.0f, 5.0f, 10.0f, 40.0f, 1.0f, 0.0f, 0.0f, -5.0f};
			}
			return new float[]{200.0f, 2.0f, 4.0f, 6.0f, 0.0f, 40.0f, 1.0f, 0.0f, 0.0f, 0.0f};
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			return DsEngagePolicy.fromDifficulty(2).toTune();
		}
		if (kind == DsNodeKind.CFG_LOADOUT) {
			int w = clampWeapon(preset);
			float ammo = w == 7 ? 5.0f : 6.0f;
			return new float[]{48.0f, w, ammo};
		}
		if (kind == DsNodeKind.CFG_SPEED) {
			return new float[]{48.0f};
		}
		if (kind == DsNodeKind.CFG_AMMO) {
			return new float[]{6.0f};
		}
		if (kind == DsNodeKind.CFG_WEPKIND) {
			return new float[]{clampWeapon(preset)};
		}
		if (kind == DsNodeKind.CFG_YAW_RATE) {
			return new float[]{5.0f};
		}
		if (kind == DsNodeKind.CFG_PITCH_RATE) {
			return new float[]{0.0f};
		}
		if (kind == DsNodeKind.CFG_LOCK_CONE) {
			return new float[]{45.0f};
		}
		if (kind == DsNodeKind.CFG_LOCK_SEC) {
			return new float[]{3.0f};
		}
		if (kind == DsNodeKind.CFG_TRACK_CONE) {
			return new float[]{75.0f};
		}
		return null;
	}
}
