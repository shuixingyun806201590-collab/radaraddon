package com.yourname.radaraddon.deadlystrike;

/**
 * 程序图上的一个节点。顶层类，坐标给面板画，next/alt 是下一点的 id，-1 表示没有。
 * START 的 {@link #more} 是额外出口，接多条链时不覆盖 {@link #next}。
 */
public final class DsGraphNode {

	public static final int BOX_W = 88;
	public static final int BOX_H = 22;
	public static final int MAX_FAN = 8;

	public int id;
	public DsNodeKind kind;
	public int x;
	public int y;
	public int next;
	public int alt;
	public int arg0;
	public int arg1;
	public float argVal;
	public float[] tune;
	public DsExpr expr;
	public DsExpr exprR;
	/** START 除 {@link #next} 以外的出口。其它砖忽略。 */
	public int[] more;

	public DsGraphNode(int id, DsNodeKind kind, int x, int y, int next, int alt) {
		this(id, kind, x, y, next, alt, 0, 0, 0.0f, null);
	}

	public DsGraphNode(int id, DsNodeKind kind, int x, int y, int next, int alt, int arg0, int arg1, float argVal) {
		this(id, kind, x, y, next, alt, arg0, arg1, argVal, null);
	}

	public DsGraphNode(int id, DsNodeKind kind, int x, int y, int next, int alt, int arg0, int arg1, float argVal,
			float[] tune) {
		this.id = id;
		this.kind = kind == null ? DsNodeKind.HOLD : kind;
		this.x = x;
		this.y = y;
		this.next = next;
		this.alt = alt;
		this.arg0 = arg0;
		this.arg1 = arg1;
		this.argVal = Float.isFinite(argVal) ? argVal : 0.0f;
		this.tune = copyTune(tune);
	}

	public DsGraphNode copy() {
		DsGraphNode n = new DsGraphNode(id, kind, x, y, next, alt, arg0, arg1, argVal, tune);
		n.expr = DsExpr.copyOf(expr);
		n.exprR = DsExpr.copyOf(exprR);
		if (more != null && more.length > 0) {
			n.more = new int[more.length];
			System.arraycopy(more, 0, n.more, 0, more.length);
		}
		return n;
	}

	public int extraCount() {
		if (kind != DsNodeKind.START) {
			return 0;
		}
		int n = nexts().length;
		return next >= 0 ? Math.max(0, n - 1) : n;
	}

	public int[] nexts() {
		java.util.ArrayList<Integer> ids = new java.util.ArrayList<>();
		if (next >= 0) {
			ids.add(next);
		}
		if (kind == DsNodeKind.START && more != null) {
			for (int id : more) {
				if (id >= 0 && !ids.contains(id)) {
					ids.add(id);
				}
			}
		}
		int[] out = new int[ids.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = ids.get(i);
		}
		return out;
	}

	public void addNext(int id) {
		if (id < 0 || id == this.id) {
			return;
		}
		if (next < 0) {
			next = id;
			return;
		}
		if (next == id) {
			return;
		}
		if (kind != DsNodeKind.START) {
			next = id;
			return;
		}
		if (more != null) {
			for (int e : more) {
				if (e == id) {
					return;
				}
			}
		}
		int n = more == null ? 0 : more.length;
		if (n >= MAX_FAN - 1) {
			return;
		}
		int[] nx = new int[n + 1];
		if (n > 0) {
			System.arraycopy(more, 0, nx, 0, n);
		}
		nx[n] = id;
		more = nx;
	}

	public boolean removeNext(int id) {
		if (next == id) {
			if (more != null && more.length > 0) {
				next = more[0];
				if (more.length == 1) {
					more = null;
				} else {
					int[] nx = new int[more.length - 1];
					System.arraycopy(more, 1, nx, 0, nx.length);
					more = nx;
				}
			} else {
				next = -1;
			}
			return true;
		}
		if (more == null || more.length == 0) {
			return false;
		}
		int idx = -1;
		for (int i = 0; i < more.length; i++) {
			if (more[i] == id) {
				idx = i;
				break;
			}
		}
		if (idx < 0) {
			return false;
		}
		if (more.length == 1) {
			more = null;
			return true;
		}
		int[] nx = new int[more.length - 1];
		System.arraycopy(more, 0, nx, 0, idx);
		System.arraycopy(more, idx + 1, nx, idx, more.length - idx - 1);
		more = nx;
		return true;
	}

	public void clearNexts() {
		next = -1;
		more = null;
	}

	public void dropNexts(java.util.Collection<Integer> drop) {
		if (drop == null || drop.isEmpty()) {
			return;
		}
		int[] all = nexts();
		next = -1;
		more = null;
		for (int id : all) {
			if (!drop.contains(id)) {
				addNext(id);
			}
		}
	}

	public void remapNexts(java.util.Map<Integer, Integer> map) {
		if (map == null) {
			return;
		}
		int[] all = nexts();
		next = -1;
		more = null;
		for (int id : all) {
			int mapped = id >= 0 ? map.getOrDefault(id, -1) : -1;
			if (mapped >= 0) {
				addNext(mapped);
			}
		}
	}


	public float num(DsWorldView view) {
		if (expr != null) {
			return (float) expr.eval(view);
		}
		return argVal;
	}

	public float numR(DsWorldView view, float fallback) {
		if (exprR != null) {
			return (float) exprR.eval(view);
		}
		return fallback;
	}

	public float accel(DsWorldView view) {
		float a = num(view);
		if (a <= 0.01f) {
			a = 8.0f;
		}
		if (kind == DsNodeKind.SPEED_UP && a >= 24.0f) {
			return 8.0f;
		}
		return a;
	}

	public int intervalTicks(DsWorldView view, int fallback) {
		if (exprR != null) {
			return Math.max(1, (int) Math.round(exprR.eval(view) * 20.0));
		}
		return arg1 > 0 ? arg1 : fallback;
	}

	public boolean ifOk(DsWorldView view) {
		if (expr != null) {
			return expr.truth(view);
		}
		DsIfCond cond = DsIfCond.byOrdinal(arg0);
		return cond.matches(view, DsIfCmp.byOrdinal(arg1), num(view));
	}

	public int slotCount() {
		if (kind == DsNodeKind.FIRE_CLOSE || kind == DsNodeKind.FIRE_FAR) {
			return 2;
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			ensureTune();
			return tune == null ? 0 : Math.min(6, tune.length);
		}
		if (kind == DsNodeKind.CLIMB_BY || kind == DsNodeKind.DIVE_BY || kind == DsNodeKind.TAIL_GUN) {
			return 3;
		}
		if (kind == DsNodeKind.FIRE_GUN || kind == DsNodeKind.SPEED_UP || kind == DsNodeKind.SPEED_DOWN
				|| kind == DsNodeKind.WAIT || kind == DsNodeKind.COOLDOWN || kind == DsNodeKind.RTB
				|| kind == DsNodeKind.TURN_LEFT || kind == DsNodeKind.TURN_RIGHT
				|| kind == DsNodeKind.CLIMB || kind == DsNodeKind.DIVE || kind == DsNodeKind.SET_VAR
				|| kind == DsNodeKind.IF || kind == DsNodeKind.CFG_WEPCLASS
				|| kind == DsNodeKind.TURN_BEAM || kind == DsNodeKind.TURN_CRANK
				|| kind == DsNodeKind.CFG_LOCK_CONE || kind == DsNodeKind.CFG_LOCK_SEC
				|| kind == DsNodeKind.CFG_TRACK_CONE) {
			return 1;
		}
		return 0;
	}

	public void ensureTune() {
		int n = DsTuneSheet.len(kind);
		if (n <= 0) {
			tune = null;
			return;
		}
		if (tune != null && tune.length == n) {
			return;
		}
		float[] next = new float[n];
		int preset;
		if (kind == DsNodeKind.CFG_WEAPON || kind == DsNodeKind.CFG_LOADOUT
				|| kind == DsNodeKind.CFG_WEPKIND) {
			preset = DsTuneSheet.clampWeapon(arg0);
		} else if (kind == DsNodeKind.CFG_POLICY) {
			preset = arg0 >= 1 && arg0 <= 5 ? arg0 : 2;
		} else {
			preset = DsTuneSheet.clampPreset(arg0);
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			System.arraycopy(DsEngagePolicy.fromDifficulty(preset).toTune(), 0, next, 0, Math.min(12, n));
		} else {
			DsTuneSheet.fill(kind, preset, next);
		}
		if (tune != null) {
			System.arraycopy(tune, 0, next, 0, Math.min(tune.length, n));
		}
		tune = next;
	}

	private static float[] copyTune(float[] src) {
		if (src == null || src.length == 0) {
			return null;
		}
		int n = Math.min(src.length, DsTuneSheet.MAX);
		float[] out = new float[n];
		System.arraycopy(src, 0, out, 0, n);
		return out;
	}

	public void seedDefaults() {
		if (kind == DsNodeKind.TURN_LEFT || kind == DsNodeKind.TURN_BEAM) {
			argVal = 90.0f;
		} else if (kind == DsNodeKind.TURN_CRANK) {
			argVal = 45.0f;
		} else if (kind == DsNodeKind.TURN_RIGHT) {
			argVal = 45.0f;
		} else if (kind == DsNodeKind.CLIMB_BY || kind == DsNodeKind.DIVE_BY) {
			argVal = 20.0f;
			arg0 = 20;
			arg1 = 80;
		} else if (kind == DsNodeKind.NOTE) {
			arg0 = 0;
		} else if (kind == DsNodeKind.SPEED_DOWN) {
			argVal = 8.0f;
		} else if (kind == DsNodeKind.SPEED_UP) {
			argVal = 8.0f;
		} else if (kind == DsNodeKind.RTB) {
			argVal = 5.0f;
		} else if (kind == DsNodeKind.SET_VAR) {
			arg0 = 0;
			argVal = 0.0f;
		} else if (kind == DsNodeKind.CFG_WEPCLASS) {
			arg0 = 0;
		} else if (kind == DsNodeKind.FIRE_CLOSE || kind == DsNodeKind.FIRE_FAR) {
			if (argVal <= 0.0f) {
				argVal = kind == DsNodeKind.FIRE_CLOSE ? 5.0f : 1.0f;
			}
			if (arg1 <= 0) {
				arg1 = 10;
			}
		} else if (kind == DsNodeKind.FIRE_GUN) {
			if (arg1 <= 0) {
				arg1 = 10;
			}
		} else if (kind == DsNodeKind.TAIL_GUN) {
			if (argVal <= 0.0f) {
				argVal = 200.0f;
			}
			if (arg0 <= 0) {
				arg0 = 60;
			}
			if (arg1 <= 0) {
				arg1 = 100;
			}
		} else if (kind == DsNodeKind.IF) {
			arg0 = DsIfCond.RANGE.ordinal();
			arg1 = DsIfCmp.LT.ordinal();
			argVal = 400.0f;
		} else if (kind == DsNodeKind.IF_RANGE_LT || kind == DsNodeKind.IF_RANGE_GT) {
			argVal = 400.0f;
		} else if (kind == DsNodeKind.IF_SPEED_LT || kind == DsNodeKind.IF_SPEED_GT) {
			argVal = 48.0f;
		} else if (kind == DsNodeKind.IF_ALT_LT || kind == DsNodeKind.IF_ALT_GT) {
			argVal = 80.0f;
		} else if (kind == DsNodeKind.IF_NOSE) {
			argVal = 50.0f;
		} else if (kind == DsNodeKind.IF_ROUNDS) {
			argVal = 2.0f;
		} else if (kind == DsNodeKind.WAIT) {
			argVal = 3.0f;
		} else if (kind == DsNodeKind.COOLDOWN) {
			argVal = 12.0f;
		} else if (kind == DsNodeKind.IF_DETECT) {
			argVal = 50.0f;
		} else if (kind != null && kind.tune()) {
			if (kind == DsNodeKind.CFG_WEAPON || kind == DsNodeKind.CFG_LOADOUT
					|| kind == DsNodeKind.CFG_WEPKIND) {
				arg0 = 0;
			} else if (kind == DsNodeKind.CFG_POLICY) {
				arg0 = 2;
			} else if (kind != null && kind.knob()) {
				arg0 = 0;
			} else {
				arg0 = DsTuneSheet.MID;
			}
			arg1 = 0;
			ensureTune();
			if (kind == DsNodeKind.CFG_POLICY) {
				float[] t = DsEngagePolicy.fromDifficulty(arg0).toTune();
				System.arraycopy(t, 0, tune, 0, Math.min(t.length, tune.length));
			} else {
				DsTuneSheet.fill(kind, arg0, tune);
			}
			if (kind.knob() && tune != null && tune.length > 0) {
				argVal = tune[0];
			}
		}
	}

	public int boxW() {
		String text = face();
		int chars = text == null ? 4 : text.length();
		int px = chars * 8 + 28;
		if (kind != null && kind.branch()) {
			px += 22;
		}
		if (px > 200) {
			px = Math.max(BOX_W + 16, px / 2 + 24);
		}
		if (kind == DsNodeKind.NOTE) {
			return 196;
		}
		if (kind == DsNodeKind.FIRE_CLOSE || kind == DsNodeKind.FIRE_FAR || kind == DsNodeKind.FIRE_GUN
				|| kind == DsNodeKind.CFG_WEAPON || kind == DsNodeKind.CLIMB_BY || kind == DsNodeKind.DIVE_BY
				|| kind == DsNodeKind.TAIL_GUN) {
			return 196;
		}
		if (kind == DsNodeKind.SET_VAR || kind == DsNodeKind.IF) {
			return Math.max(128, Math.min(200, px));
		}
		if (kind == DsNodeKind.START) {
			return Math.max(100, Math.min(160, px));
		}
		if (px < BOX_W) {
			return BOX_W;
		}
		if (px > 200) {
			return 200;
		}
		return px;
	}

	public int boxH() {
		String text = face();
		int chars = text == null ? 0 : text.length();
		int px = chars * 8 + 28;
		if (kind != null && kind.branch()) {
			px += 22;
		}
		if (px > 200) {
			return 36;
		}
		if (kind != null && kind.branch()) {
			return 28;
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return 8 + slotCount() * 12;
		}
		if (kind == DsNodeKind.NOTE) {
			return 72;
		}
		if (kind == DsNodeKind.FIRE_CLOSE || kind == DsNodeKind.FIRE_FAR || kind == DsNodeKind.FIRE_GUN
				|| kind == DsNodeKind.SET_VAR || kind == DsNodeKind.IF
				|| kind == DsNodeKind.CLIMB_BY || kind == DsNodeKind.DIVE_BY
				|| kind == DsNodeKind.TURN_BEAM || kind == DsNodeKind.TURN_CRANK
				|| kind == DsNodeKind.TURN_LEFT || kind == DsNodeKind.TURN_RIGHT
				|| kind == DsNodeKind.WAIT || kind == DsNodeKind.COOLDOWN
				|| kind == DsNodeKind.TAIL_GUN) {
			return kind == DsNodeKind.CLIMB_BY || kind == DsNodeKind.DIVE_BY || kind == DsNodeKind.TAIL_GUN ? 40 : 36;
		}
		if (kind == DsNodeKind.START) {
			return 24;
		}
		return BOX_H;
	}

	public String face() {
		String arg = argText();
		if (arg == null || arg.isEmpty()) {
			return facePrefix();
		}
		return facePrefix() + " " + arg;
	}

	public String facePrefix() {
		if (kind == DsNodeKind.START) {
			return "1 开始";
		}
		if (kind == DsNodeKind.TURN_LEFT) {
			return "向左转";
		}
		if (kind == DsNodeKind.TURN_RIGHT) {
			return "向右转";
		}
		if (kind == DsNodeKind.TURN_BEAM) {
			return "机头垂直来袭";
		}
		if (kind == DsNodeKind.TURN_CRANK) {
			return "预备39线";
		}
		if (kind == DsNodeKind.NOTE) {
			return DsNoteText.of(arg0);
		}
		if (kind == DsNodeKind.TAIL_GUN) {
			return "尾炮";
		}
		if (kind == DsNodeKind.CLIMB_BY) {
			return "爬升";
		}
		if (kind == DsNodeKind.DIVE_BY) {
			return "下滑";
		}
		if (kind == DsNodeKind.SPEED_DOWN) {
			return "匀减速";
		}
		if (kind == DsNodeKind.SPEED_UP) {
			return "匀加速";
		}
		if (kind == DsNodeKind.CLIMB) {
			return argVal <= 0.0f ? "爬升" : "爬升到";
		}
		if (kind == DsNodeKind.DIVE) {
			return argVal <= 0.0f ? "下滑" : "下滑到";
		}
		if (kind == DsNodeKind.IF) {
			if (expr != null) {
				return "如果";
			}
			DsIfCond cond = DsIfCond.byOrdinal(arg0);
			if (!cond.numeric()) {
				return "如果" + cond.label();
			}
			if (cond == DsIfCond.NOSE) {
				return "如果机头对准 >";
			}
			if (cond == DsIfCond.WEPCLASS) {
				return "如果武器大类 =";
			}
			return "如果" + cond.label() + " " + DsIfCmp.byOrdinal(arg1).symbol();
		}
		if (kind == DsNodeKind.IF_RANGE_LT) {
			return "如果距敌 <";
		}
		if (kind == DsNodeKind.IF_RANGE_GT) {
			return "如果距敌 >";
		}
		if (kind == DsNodeKind.IF_SPEED_LT) {
			return "如果速度 <";
		}
		if (kind == DsNodeKind.IF_SPEED_GT) {
			return "如果速度 >";
		}
		if (kind == DsNodeKind.FIRE_CLOSE) {
			return argVal >= 2.0f ? "投小航弹" : "近距开火";
		}
		if (kind == DsNodeKind.IF_ALT_LT) {
			return "如果离目标高 <";
		}
		if (kind == DsNodeKind.IF_ALT_GT) {
			return "如果离目标高 >";
		}
		if (kind == DsNodeKind.IF_NOSE) {
			return "如果机头对准 >";
		}
		if (kind == DsNodeKind.IF_ROUNDS) {
			return "如果弹数 <";
		}
		if (kind == DsNodeKind.IF_CLOSING) {
			return "如果正在接近";
		}
		if (kind == DsNodeKind.IF_TARGET) {
			return "如果有目标";
		}
		if (kind == DsNodeKind.IF_INBOUND) {
			return "如果来袭导弹";
		}
		if (kind == DsNodeKind.IF_FC_LOCK) {
			return "如果火控雷达锁定";
		}
		if (kind == DsNodeKind.IF_AMMO) {
			return "如果有弹药";
		}
		if (kind == DsNodeKind.IF_RACK) {
			return "如果有挂架";
		}
		if (kind == DsNodeKind.IF_ORD) {
			return "如果有药心";
		}
		if (kind == DsNodeKind.IF_GUN) {
			return "如果距敌 < 100";
		}
		if (kind == DsNodeKind.IF_NEAR) {
			return "如果距敌 < 300";
		}
		if (kind == DsNodeKind.IF_CLOSE) {
			return "如果距敌 300~400";
		}
		if (kind == DsNodeKind.CFG_FLIGHT) {
			return "飞控全表";
		}
		if (kind == DsNodeKind.CFG_AIR) {
			ensureTune();
			boolean dive = tune != null && tune.length > 1 && tune[1] >= 0.5f;
			return "空战 俯冲" + (dive ? "开" : "关");
		}
		if (kind == DsNodeKind.CFG_SURVIVE) {
			return DsTuneSheet.presetLabel(kind, arg0);
		}
		if (kind == DsNodeKind.CFG_WEAPON) {
			return "武器细项 " + DsTuneSheet.weaponLabel(arg0);
		}
		if (kind == DsNodeKind.CFG_SPEED) {
			return "最大速度";
		}
		if (kind == DsNodeKind.CFG_AMMO) {
			return "备弹";
		}
		if (kind == DsNodeKind.CFG_WEPKIND) {
			ensureTune();
			int w = arg0;
			if (tune != null && tune.length > 0) {
				w = Math.round(tune[0]);
			}
			return "小类 " + DsTuneSheet.weaponLabel(w);
		}
		if (kind == DsNodeKind.CFG_WEPCLASS) {
			return "大类 " + DsWepClass.label(arg0);
		}
		if (kind == DsNodeKind.SET_VAR) {
			return "把 " + DsExpr.varName(arg0) + " 设为";
		}
		if (kind == DsNodeKind.CFG_YAW_RATE) {
			return "每拍水平转向";
		}
		if (kind == DsNodeKind.CFG_PITCH_RATE) {
			return "每拍俯仰";
		}
		if (kind == DsNodeKind.CFG_LOCK_CONE) {
			return "锁定锥角";
		}
		if (kind == DsNodeKind.CFG_LOCK_SEC) {
			return "锁定秒";
		}
		if (kind == DsNodeKind.CFG_TRACK_CONE) {
			return "跟踪锥角";
		}
		if (kind == DsNodeKind.IF_AGM_LOCK) {
			return "如果AGM锁定";
		}
		if (kind == DsNodeKind.IF_RADAR) {
			return "进入雷达距";
		}
		if (kind == DsNodeKind.WAIT) {
			return "等待";
		}
		if (kind == DsNodeKind.IF_DETECT) {
			return "探测率 ≥";
		}
		if (kind == DsNodeKind.COOLDOWN) {
			return "冷却";
		}
		if (kind == DsNodeKind.GOTO) {
			return "回跳";
		}
		if (kind == DsNodeKind.CFG_POLICY) {
			ensureTune();
			int d = 2;
			if (tune != null && tune.length > 0) {
				d = Math.max(1, Math.min(5, Math.round(tune[0])));
			}
			return "交战策略 难度" + d;
		}
		if (kind == DsNodeKind.CFG_LOADOUT) {
			ensureTune();
			String speed = "—";
			String ammo = "—";
			String wep = DsTuneSheet.weaponLabel(arg0);
			if (tune != null && tune.length > 0) {
				speed = Integer.toString(Math.round(tune[0]));
			}
			if (tune != null && tune.length > 1) {
				wep = DsTuneSheet.weaponLabel(Math.round(tune[1]));
			}
			if (tune != null && tune.length > 2) {
				ammo = Integer.toString(Math.round(tune[2]));
			}
			return "速度" + speed + " 弹药" + ammo + " " + wep;
		}
		return kind.label();
	}

	public String argText() {
		if (kind == DsNodeKind.TURN_LEFT || kind == DsNodeKind.TURN_RIGHT || kind == DsNodeKind.TURN_BEAM
				|| kind == DsNodeKind.TURN_CRANK) {
			float fb = kind == DsNodeKind.TURN_BEAM || kind == DsNodeKind.TURN_LEFT ? 90.0f : 45.0f;
			return whole(argVal, fb) + "°";
		}
		if (kind == DsNodeKind.CLIMB_BY || kind == DsNodeKind.DIVE_BY) {
			int n = whole(argVal, 20);
			int floor = arg0 > 0 ? arg0 : 20;
			float sec = arg1 > 0 ? arg1 / 20.0f : 4.0f;
			return n + "格 " + (Math.round(sec * 10.0f) / 10.0f) + "秒 最低离地" + floor;
		}
		if (kind == DsNodeKind.SPEED_DOWN || kind == DsNodeKind.SPEED_UP) {
			if (expr != null) {
				return expr.face();
			}
			return whole(argVal, 8) + "格/秒²";
		}
		if (kind == DsNodeKind.CLIMB) {
			return argVal <= 0.0f ? "+40" : Integer.toString(whole(argVal, 0));
		}
		if (kind == DsNodeKind.DIVE) {
			return argVal <= 0.0f ? "-16" : Integer.toString(whole(argVal, 0));
		}
		if (kind == DsNodeKind.IF) {
			if (expr != null) {
				return expr.face();
			}
			DsIfCond cond = DsIfCond.byOrdinal(arg0);
			if (!cond.numeric()) {
				return "";
			}
			if (cond == DsIfCond.NOSE) {
				return whole(argVal, 50) + "%";
			}
			if (cond == DsIfCond.WEPCLASS) {
				return DsWepClass.label(Math.round(argVal));
			}
			return Integer.toString(whole(argVal, cond.defaultValue()));
		}
		if (kind == DsNodeKind.IF_RANGE_LT || kind == DsNodeKind.IF_RANGE_GT) {
			return Integer.toString(whole(argVal, 400));
		}
		if (kind == DsNodeKind.IF_SPEED_LT || kind == DsNodeKind.IF_SPEED_GT) {
			return Integer.toString(whole(argVal, 48));
		}
		if (kind == DsNodeKind.IF_ALT_LT || kind == DsNodeKind.IF_ALT_GT) {
			return Integer.toString(whole(argVal, 80));
		}
		if (kind == DsNodeKind.IF_NOSE) {
			return whole(argVal, 50) + "%";
		}
		if (kind == DsNodeKind.IF_ROUNDS) {
			return Integer.toString(whole(argVal, 2));
		}
		if (kind == DsNodeKind.FIRE_CLOSE || kind == DsNodeKind.FIRE_FAR) {
			String n = expr != null ? expr.face() : Integer.toString(whole(argVal, kind == DsNodeKind.FIRE_CLOSE ? 5 : 1));
			float sec = arg1 > 0 ? arg1 / 20.0f : 0.5f;
			String gap = exprR != null ? exprR.face() : (Math.round(sec * 10.0f) / 10.0f) + "秒";
			return "发数" + n + " 间隔" + gap;
		}
		if (kind == DsNodeKind.FIRE_GUN) {
			float sec = arg1 > 0 ? arg1 / 20.0f : 0.5f;
			return exprR != null ? exprR.face() : (Math.round(sec * 10.0f) / 10.0f) + "秒";
		}
		if (kind == DsNodeKind.TAIL_GUN) {
			int range = whole(argVal, 200);
			float burst = (arg0 > 0 ? arg0 : 60) / 20.0f;
			float cool = (arg1 > 0 ? arg1 : 100) / 20.0f;
			return range + "格 点射" + (Math.round(burst * 10.0f) / 10.0f) + "秒 冷却"
					+ (Math.round(cool * 10.0f) / 10.0f) + "秒";
		}
		if (kind == DsNodeKind.RTB) {
			return (expr != null ? expr.face() : Integer.toString(whole(argVal, 5))) + "秒";
		}
		if (kind == DsNodeKind.SET_VAR) {
			return expr != null ? expr.face() : Integer.toString(whole(argVal, 0));
		}
		if (kind == DsNodeKind.CFG_WEPCLASS) {
			return DsWepClass.label(arg0);
		}
		if (kind == DsNodeKind.WAIT || kind == DsNodeKind.COOLDOWN) {
			return whole(argVal, kind == DsNodeKind.WAIT ? 3 : 12) + "秒";
		}
		if (kind == DsNodeKind.IF_DETECT) {
			return whole(argVal, 50) + "%";
		}
		if (kind == DsNodeKind.CFG_SPEED) {
			ensureTune();
			float v = tune != null && tune.length > 0 ? tune[0] : argVal;
			return Integer.toString(whole(v, 48));
		}
		if (kind == DsNodeKind.CFG_AMMO) {
			ensureTune();
			float v = tune != null && tune.length > 0 ? tune[0] : argVal;
			return Integer.toString(whole(v, 6));
		}
		if (kind == DsNodeKind.CFG_YAW_RATE) {
			ensureTune();
			float v = tune != null && tune.length > 0 ? tune[0] : argVal;
			return DsTuneSheet.format(kind, 0, v) + "°/拍";
		}
		if (kind == DsNodeKind.CFG_PITCH_RATE) {
			ensureTune();
			float v = tune != null && tune.length > 0 ? tune[0] : argVal;
			if (v <= 0.01f) {
				return "关";
			}
			return DsTuneSheet.format(kind, 0, v) + "°/拍";
		}
		if (kind == DsNodeKind.CFG_LOCK_CONE || kind == DsNodeKind.CFG_TRACK_CONE) {
			ensureTune();
			float v = tune != null && tune.length > 0 ? tune[0] : argVal;
			float fb = kind == DsNodeKind.CFG_TRACK_CONE ? 75.0f : 45.0f;
			return whole(v, fb) + "°";
		}
		if (kind == DsNodeKind.CFG_LOCK_SEC) {
			ensureTune();
			float v = tune != null && tune.length > 0 ? tune[0] : argVal;
			float sec = v > 0.2f ? v : 3.0f;
			return (Math.round(sec * 10.0f) / 10.0f) + "秒";
		}
		return "";
	}

	private static int whole(float v, float fallback) {
		float x = v == 0.0f && fallback != 0.0f ? fallback : v;
		return Math.round(x);
	}
}
