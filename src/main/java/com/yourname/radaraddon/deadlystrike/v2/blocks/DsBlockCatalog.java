package com.yourname.radaraddon.deadlystrike.v2.blocks;

import com.yourname.radaraddon.deadlystrike.v2.DsActionKind;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every block a player can place. Actions only request existing {@link DsActionKind}s; how a gun or a
 * turn is carried out stays in the existing adapters. New block ids are appended, never renamed: saved
 * programs refer to them by id.
 */
public final class DsBlockCatalog {
	public static final String EVENTS = "事件";
	public static final String CONTROL = "控制";
	public static final String SENSE = "判断";
	public static final String MANEUVER = "机动";
	public static final String WEAPON = "武器";
	public static final String MEMORY = "记忆";

	private static final Map<String, DsBlockSpec> ALL = build();

	private DsBlockCatalog() {
	}

	public static DsBlockSpec find(String id) {
		return id == null ? null : ALL.get(id);
	}

	/** Palette order: by category, then declaration order. */
	public static List<DsBlockSpec> all() {
		return Collections.unmodifiableList(new ArrayList<>(ALL.values()));
	}

	private static Map<String, DsBlockSpec> build() {
		Map<String, DsBlockSpec> m = new LinkedHashMap<>();
		// Events. Each stack starts with one; importance decides who gets the airframe when stacks disagree.
		hat(m, "on_tick", "一直执行", "每一拍都从上往下执行这一串。", null, 30);
		hat(m, "on_air_target", "发现空中目标时", "有可用的空中目标才执行；目标消失就停下，下次从头开始。", DsBlockSense.HAS_AIR, 60);
		hat(m, "on_ground_target", "有地面目标时", "有可用的地面/水面目标才执行。", DsBlockSense.HAS_GROUND, 40);
		hat(m, "on_threat", "有导弹来袭时", "确认有导弹来袭才执行；没确认不算威胁。", DsBlockSense.INBOUND, 90);

		// Control.
		put(m, new DsBlockSpec("if", DsBlockShape.STATEMENT, CONTROL, "如果 <cond> 那么 {then}",
				"条件成立才执行里面的积木。", List.of(), List.of("cond"), List.of("then"), null, "NONE", DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("if_else", DsBlockShape.STATEMENT, CONTROL, "如果 <cond> 那么 {then} 否则 {else}",
				"条件成立执行上面一格，否则执行下面一格。", List.of(), List.of("cond"), List.of("then", "else"), null, "NONE",
				DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("repeat_until", DsBlockShape.STATEMENT, CONTROL, "重复 {do} 直到 <until>",
				"每拍执行一遍里面的积木，直到条件成立。", List.of(), List.of("until"), List.of("do"), null, "NONE",
				DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("wait", DsBlockShape.STATEMENT, CONTROL, "等待 {sec} 秒",
				"这一串停在这里，不占用飞机。", List.of(DsBlockParam.number("sec", "等待时间", "秒", 0.05, 600, 3)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("stop", DsBlockShape.STATEMENT, CONTROL, "结束，下次从头开始",
				"跳过后面的积木，下一拍从事件重新开始。", List.of(), List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));

		// Sense. Unknown values never count as true, and NOT of unknown is still unknown.
		cond(m, "has_air_target", "发现空中目标", DsBlockSense.HAS_AIR);
		cond(m, "has_ground_target", "有地面目标", DsBlockSense.HAS_GROUND);
		cond(m, "missile_inbound", "有导弹来袭", DsBlockSense.INBOUND);
		cond(m, "gun_ready", "机炮可用", DsBlockSense.GUN_READY);
		cond(m, "nose_on_target", "机头已对准目标", DsBlockSense.NOSE_ON);
		cond(m, "fc_lock", "火控已锁定", DsBlockSense.FC_LOCK);
		cond(m, "agm_lock", "对地已锁定", DsBlockSense.AGM_LOCK);
		cond(m, "bomb_commit", "已进入投弹航段", DsBlockSense.BOMB_COMMIT);
		cond(m, "hard_safety", "硬安全打断", DsBlockSense.HARD_SAFETY);
		cond(m, "release_point", "到达投弹点", DsBlockSense.RELEASE_POINT);
		compare(m, "range_lt", "目标距离小于 {dist} 格", DsBlockSense.RANGE, "dist", "距离", 1, 4000, 300);
		compare(m, "range_gt", "目标距离大于 {dist} 格", DsBlockSense.RANGE, "dist", "距离", 1, 4000, 800);
		compare(m, "alt_lt", "高度低于 {alt} 格", DsBlockSense.ALTITUDE, "alt", "高度", -64, 2000, 80);
		compare(m, "alt_gt", "高度高于 {alt} 格", DsBlockSense.ALTITUDE, "alt", "高度", -64, 2000, 200);
		put(m, new DsBlockSpec("var_gt", DsBlockShape.CONDITION, MEMORY, "记忆 {var} 大于 {value}", "比较自己记下的数。",
				List.of(DsBlockParam.variable("var", "记忆名"), DsBlockParam.number("value", "数值", "", -1.0e6, 1.0e6, 0)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("var_lt", DsBlockShape.CONDITION, MEMORY, "记忆 {var} 小于 {value}", "比较自己记下的数。",
				List.of(DsBlockParam.variable("var", "记忆名"), DsBlockParam.number("value", "数值", "", -1.0e6, 1.0e6, 0)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("and", DsBlockShape.CONDITION, SENSE, "<a> 并且 <b>", "两个都成立。", List.of(),
				List.of("a", "b"), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("or", DsBlockShape.CONDITION, SENSE, "<a> 或者 <b>", "任意一个成立。", List.of(),
				List.of("a", "b"), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("not", DsBlockShape.CONDITION, SENSE, "不是 <a>", "条件不成立时成立；不知道的仍算不知道。",
				List.of(), List.of("a"), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));

		// Memory, scoped to this program instance.
		put(m, new DsBlockSpec("set_var", DsBlockShape.STATEMENT, MEMORY, "把记忆 {var} 设为 {value}", "记下一个数，只属于这份程序。",
				List.of(DsBlockParam.variable("var", "记忆名"), DsBlockParam.number("value", "数值", "", -1.0e6, 1.0e6, 0)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));
		put(m, new DsBlockSpec("change_var", DsBlockShape.STATEMENT, MEMORY, "把记忆 {var} 增加 {value}", "可以填负数来减少。",
				List.of(DsBlockParam.variable("var", "记忆名"), DsBlockParam.number("value", "数值", "", -1.0e6, 1.0e6, 1)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, null, 0));

		// Maneuvers: requests to the existing flight controller, limited by the airframe.
		action(m, "fly_to_target", MANEUVER, "飞向 {target}", "朝选定的目标飞。", DsActionKind.FLIGHT_MANEUVER, "PARAM",
				DsHoldRule.ONCE, targetParam());
		action(m, "turn", MANEUVER, "向 {dir} 转 {deg} 度", "按机体能力转弯，转完才执行下一块。", DsActionKind.GRAPH_TURN, "NONE",
				DsHoldRule.ANGLE, DsBlockParam.choice("dir", "方向", "LEFT", "左", "RIGHT", "右"),
				DsBlockParam.number("deg", "角度", "度", 5, 180, 90));
		action(m, "climb", MANEUVER, "爬升 {sec} 秒", "", DsActionKind.GRAPH_CLIMB, "NONE", DsHoldRule.SECONDS,
				DsBlockParam.number("sec", "时长", "秒", 0.25, 30, 1));
		action(m, "dive", MANEUVER, "俯冲 {sec} 秒", "", DsActionKind.GRAPH_DIVE, "NONE", DsHoldRule.SECONDS,
				DsBlockParam.number("sec", "时长", "秒", 0.25, 30, 1));
		action(m, "speed", MANEUVER, "{mode}", "", DsActionKind.GRAPH_SPEED, "NONE", DsHoldRule.ONCE,
				DsBlockParam.choice("mode", "速度", "FAST", "加速", "SLOW", "减速"));
		action(m, "face", MANEUVER, "机头对准 {target}", "", DsActionKind.GRAPH_FACE, "PARAM", DsHoldRule.FIXED, targetParam());
		action(m, "separate", MANEUVER, "拉开距离", "", DsActionKind.GRAPH_SEPARATE, "AIR", DsHoldRule.ONCE);
		action(m, "defend", MANEUVER, "防御机动", "", DsActionKind.GRAPH_DEFEND, "NONE", DsHoldRule.ONCE);
		action(m, "engage", MANEUVER, "进入格斗", "", DsActionKind.GRAPH_ENGAGE, "AIR", DsHoldRule.ONCE);
		action(m, "rtb", MANEUVER, "返航", "", DsActionKind.GRAPH_RTB, "NONE", DsHoldRule.ONCE);
		action(m, "loiter", MANEUVER, "盘旋待命", "", DsActionKind.FLIGHT_MANEUVER, "NONE", DsHoldRule.ONCE);

		// Weapons: requests only. The weapon provider still checks mount, ammo, cooldown and alignment.
		action(m, "nose_gun", WEAPON, "机炮射击空中目标", "需要机头对准，炮没准备好会被拒绝。", DsActionKind.NOSE_GUN_BURST, "AIR",
				DsHoldRule.ONCE);
		action(m, "heli_gun", WEAPON, "机枪射击 {target}", "直升机机枪。", DsActionKind.HELI_GUN_BURST, "PARAM", DsHoldRule.ONCE,
				targetParam());
		action(m, "tail_gun", WEAPON, "尾炮射击", "", DsActionKind.TAIL_GUN_BURST, "AIR", DsHoldRule.ONCE);
		action(m, "aam_close", WEAPON, "发射近距空空弹", "", DsActionKind.AAM_CLOSE, "AIR", DsHoldRule.ONCE);
		action(m, "aam_far", WEAPON, "发射远距空空弹", "", DsActionKind.AAM_FAR, "AIR", DsHoldRule.ONCE);
		action(m, "agm", WEAPON, "发射对地导弹", "", DsActionKind.AGM_FIRE, "GROUND", DsHoldRule.ONCE);
		action(m, "bomb", WEAPON, "投弹", "要在投弹航段内才会被接受。", DsActionKind.BOMB_RELEASE, "GROUND", DsHoldRule.ONCE);
		action(m, "flare", WEAPON, "释放干扰弹", "", DsActionKind.COUNTERMEASURE, "NONE", DsHoldRule.ONCE);
		put(m, new DsBlockSpec("wingman_engaged", DsBlockShape.CONDITION, SENSE, "僚机在 {dist} 格内交战",
				"同队有人正在打目标，并且离我不远。", List.of(DsBlockParam.number("dist", "距离", "格", 1, 4000, 400)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, DsBlockSense.WINGMAN_ENGAGED, 0));
		compare(m, "teammate_count", "同队人数大于 {n}", DsBlockSense.TEAMMATE_COUNT, "n", "人数", 0, 16, 1);
		cond(m, "in_salvo_window", "齐射窗口已开", DsBlockSense.IN_SALVO);
		cond(m, "bitten", "被咬尾", DsBlockSense.BITTEN);
		action(m, "cover_wingman", MANEUVER, "去咬正在咬僚机的人", "朝咬自己人的敌机飞。", DsActionKind.GRAPH_ENGAGE, "BITER",
				DsHoldRule.ONCE);
		action(m, "wait_salvo", CONTROL, "等待齐射窗口 {sec} 秒", "第一架进包线时开始倒计时；到点大家一起打。等太久也会放行。",
				DsActionKind.SALVO_WAIT, "NONE", DsHoldRule.SECONDS, DsBlockParam.number("sec", "等待", "秒", 0.25, 5, 2));
		action(m, "open_window", CONTROL, "打开齐射窗口 {sec} 秒", "立刻放行同队开火。", DsActionKind.SALVO_OPEN, "NONE",
				DsHoldRule.ONCE, DsBlockParam.number("sec", "时长", "秒", 0.5, 60, 2));
		cond(m, "rwr_fcr", "火控雷达告警", DsBlockSense.RWR_FCR);
		cond(m, "rwr_search", "搜索雷达告警", DsBlockSense.RWR_SEARCH);
		put(m, new DsBlockSpec("rwr_in_cone", DsBlockShape.CONDITION, SENSE, "告警在机头 {deg} 度内",
				"相对方位未知时不成立。", List.of(DsBlockParam.number("deg", "锥角", "度", 5, 90, 30)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, DsBlockSense.RWR_CONE, 0));
		cond(m, "torpedo_envelope", "鱼雷投放包线内", DsBlockSense.TORPEDO_ENV);
		cond(m, "fan_bearing_ok", "扇面方位已到位", DsBlockSense.FAN_BEARING);
		put(m, new DsBlockSpec("on_mine_line", DsBlockShape.CONDITION, SENSE, "已在布雷线 {line} 上",
				"同队共用一条未存档的航线。", List.of(DsBlockParam.number("line", "线号", "", 1, 8, 1)),
				List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, DsBlockSense.ON_MINE_LINE, 0));
		cond(m, "mines_empty", "水雷已空", DsBlockSense.MINES_EMPTY);
		action(m, "arm", WEAPON, "发射反辐射导弹", "要对准正在辐射的源。", DsActionKind.ARM_FIRE, "RWR",
				DsHoldRule.ONCE);
		action(m, "pgm", WEAPON, "投放精确制导弹 {guide}", "GPS 打船位；激光/电视要有锁定。", DsActionKind.PGM_RELEASE,
				"GROUND", DsHoldRule.ONCE, DsBlockParam.choice("guide", "制导", "GPS", "GPS", "LASER", "激光", "TV", "电视"));
		action(m, "torpedo", WEAPON, "投放鱼雷", "只走空投包线。", DsActionKind.TORPEDO_RELEASE, "GROUND",
				DsHoldRule.ONCE);
		action(m, "face_rwr", MANEUVER, "机头对准告警源", "", DsActionKind.GRAPH_FACE, "RWR", DsHoldRule.FIXED);
		action(m, "fly_to_line", MANEUVER, "飞向布雷线 {line}", "第一次把当前航向冻成约 2 公里线段。",
				DsActionKind.FLIGHT_MANEUVER, "LINE", DsHoldRule.ONCE, DsBlockParam.number("line", "线号", "", 1, 8, 1));
		action(m, "mine_drop", WEAPON, "沿布雷线 {line} 投水雷，间距 {spacing} 格", "不走对地齐射。",
				DsActionKind.MINE_DROP, "LINE", DsHoldRule.ONCE, DsBlockParam.number("line", "线号", "", 1, 8, 1),
				DsBlockParam.number("spacing", "间距", "格", 8, 200, 24));
		return Collections.unmodifiableMap(m);
	}

	private static DsBlockParam targetParam() {
		return DsBlockParam.choice("target", "目标", "AIR", "空中目标", "GROUND", "地面目标");
	}

	static DsBlockParam priorityParam(int def) {
		return DsBlockParam.number("priority", "重要程度", "", 1, 100, def);
	}

	private static void hat(Map<String, DsBlockSpec> m, String id, String label, String help, String sense, int priority) {
		put(m, new DsBlockSpec(id, DsBlockShape.HAT, EVENTS, label + "（重要程度 {priority}）", help,
				List.of(priorityParam(priority)), List.of(), List.of(), null, "NONE", DsHoldRule.ONCE, sense, priority));
	}

	private static void cond(Map<String, DsBlockSpec> m, String id, String label, String sense) {
		put(m, new DsBlockSpec(id, DsBlockShape.CONDITION, SENSE, label, "", List.of(), List.of(), List.of(), null, "NONE",
				DsHoldRule.ONCE, sense, 0));
	}

	private static void compare(Map<String, DsBlockSpec> m, String id, String label, String sense, String key, String name,
			double min, double max, double def) {
		put(m, new DsBlockSpec(id, DsBlockShape.CONDITION, SENSE, label, "不知道距离/高度时不成立。",
				List.of(DsBlockParam.number(key, name, "格", min, max, def)), List.of(), List.of(), null, "NONE",
				DsHoldRule.ONCE, sense, 0));
	}

	private static void action(Map<String, DsBlockSpec> m, String id, String category, String label, String help,
			DsActionKind kind, String target, DsHoldRule hold, DsBlockParam... params) {
		put(m, new DsBlockSpec(id, DsBlockShape.STATEMENT, category, label, help, List.of(params), List.of(), List.of(), kind,
				target, hold, null, 0));
	}

	private static void put(Map<String, DsBlockSpec> m, DsBlockSpec spec) {
		if (m.put(spec.id, spec) != null) throw new IllegalStateException("duplicate block " + spec.id);
	}
}
