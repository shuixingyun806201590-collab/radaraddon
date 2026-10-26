package com.yourname.radaraddon.deadlystrike;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 可视化作战程序。节点只返回意图，不发射。
 */
public final class DsGraphProgram implements DsProgram {

	public static final int MAX_NODES = 96;
	private static final DsGraphProgram AIR_DEFAULT = makeAirDefault();
	private static final DsGraphProgram GUN_DEFAULT = makeGunDogfight();
	private static final DsGraphProgram FOX2_DEFAULT = makeFox2Dogfight();
	private static final DsGraphProgram BVR_DEFAULT = makeBvrMix();
	private static final DsGraphProgram HELI_GUN_DEFAULT = makeHeliGun();
	private static final DsGraphProgram HELI_AGM_DEFAULT = makeHeliAgm();
	private static final DsGraphProgram BOMBER_DEFAULT = makeBomberDefault();
	private static final DsGraphProgram AGM_DEFAULT = makeAgmDefault();
	private static final DsGraphProgram TORPEDO_DEFAULT = makeTorpedoDefault();
	private static final DsGraphProgram MINE_DEFAULT = makeMineDefault();
	private static final DsGraphProgram ARM_DEFAULT = makeArmDefault();
	private static final DsGraphProgram PGM_DEFAULT = makePgmDefault();

	private final List<DsGraphNode> nodes;

	public DsGraphProgram(List<DsGraphNode> nodes) {
		this.nodes = new ArrayList<>();
		if (nodes == null) {
			return;
		}
		for (DsGraphNode node : nodes) {
			if (node == null || this.nodes.size() >= MAX_NODES) {
				continue;
			}
			this.nodes.add(node.copy());
		}
	}

	/** 空图时面板上的样子：有建议目标就交战，否则待命。 */
	public static DsGraphProgram starter() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 72, 1, -1));
		nodes.add(new DsGraphNode(1, DsNodeKind.IF_TARGET, 168, 64, 2, 3));
		nodes.add(new DsGraphNode(2, DsNodeKind.ENGAGE, 360, 40, -1, -1));
		nodes.add(new DsGraphNode(3, DsNodeKind.HOLD, 360, 120, -1, -1));
		return new DsGraphProgram(nodes);
	}

	/** 旧战斗机 IF 链 1–15，勿改节点号。新机炮格斗走 {@link #gunDefault()}。 */
	public static DsGraphProgram airDefault() {
		return AIR_DEFAULT;
	}

	/** 机炮格斗机默认图（default noxes 测试用）。 */
	public static DsGraphProgram gunDefault() {
		return GUN_DEFAULT;
	}

	/** 近距红外＋机炮（noxes-FOX2）。 */
	public static DsGraphProgram fox2Default() {
		return FOX2_DEFAULT;
	}

	/** 远距主动＋近距红外＋机炮（noxes-BVR）。 */
	public static DsGraphProgram bvrDefault() {
		return BVR_DEFAULT;
	}

	/** 直升机机枪悬停对正（rseji）。 */
	public static DsGraphProgram heliGunDefault() {
		return HELI_GUN_DEFAULT;
	}

	/** 直升机激光 AGM（rseji-AGM）。 */
	public static DsGraphProgram heliAgmDefault() {
		return HELI_AGM_DEFAULT;
	}

	/** 伊尔-28 / ye28 水平轰炸例子。不替换战斗机默认图。 */
	public static DsGraphProgram bomberDefault() {
		return BOMBER_DEFAULT;
	}

	/** 伊尔-28AGM：39 + 自动锁定射玩家 AGM。 */
	public static DsGraphProgram agmDefault() {
		return AGM_DEFAULT;
	}

	/** 伊尔-28torpedo：低空对准后投放制导鱼雷。 */
	public static DsGraphProgram torpedoDefault() {
		return TORPEDO_DEFAULT;
	}

	/** 伊尔-28mine：预判前方投放航空水雷。 */
	public static DsGraphProgram mineDefault() {
		return MINE_DEFAULT;
	}

	/** 伊尔-28ARM：雷达开机才射 KH-58。 */
	public static DsGraphProgram armDefault() {
		return ARM_DEFAULT;
	}

	/** 伊尔-28jdam：高空约 350 投放 JDAM-2 GPS。 */
	public static DsGraphProgram pgmDefault() {
		return PGM_DEFAULT;
	}

	/** 完整 39机动 + 投弹，画布上一张图。 */
	public static DsGraphProgram bomber39Strike() {
		return new DsGraphProgram(BOMBER_DEFAULT.copyNodes());
	}

	public static DsGraphProgram airProgram(boolean bomber) {
		return bomber ? BOMBER_DEFAULT : GUN_DEFAULT;
	}

	public static DsGraphProgram airProgram(boolean bomber, boolean agm) {
		return airProgram(bomber, agm, false);
	}

	public static DsGraphProgram airProgram(boolean bomber, boolean agm, boolean fox2) {
		return airProgram(bomber, agm, fox2, false);
	}

	public static DsGraphProgram airProgram(boolean bomber, boolean agm, boolean fox2, boolean bvr) {
		return airProgram(bomber, agm, fox2, bvr, false);
	}

	public static DsGraphProgram airProgram(boolean bomber, boolean agm, boolean fox2, boolean bvr, boolean heli) {
		return airProgram(bomber, agm, fox2, bvr, heli, false);
	}

	public static DsGraphProgram airProgram(boolean bomber, boolean agm, boolean fox2, boolean bvr, boolean heli,
			boolean heliAgm) {
		if (agm) {
			return AGM_DEFAULT;
		}
		if (bvr) {
			return BVR_DEFAULT;
		}
		if (fox2) {
			return FOX2_DEFAULT;
		}
		if (heliAgm) {
			return HELI_AGM_DEFAULT;
		}
		if (heli) {
			return HELI_GUN_DEFAULT;
		}
		return airProgram(bomber);
	}

	public static boolean looksLikeAgm(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeArm(program)) {
			return false;
		}
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind == null) {
				continue;
			}
			if (node.kind == DsNodeKind.IF_AGM_LOCK || node.kind == DsNodeKind.CFG_LOCK_CONE
					|| node.kind == DsNodeKind.CFG_LOCK_SEC || node.kind == DsNodeKind.CFG_TRACK_CONE) {
				return true;
			}
			if (node.kind == DsNodeKind.CFG_WEPKIND) {
				int w = node.arg0;
				if (node.tune != null && node.tune.length > 0) {
					w = Math.round(node.tune[0]);
				}
				if (DsTuneSheet.clampWeapon(w) == 8) {
					return true;
				}
			}
		}
		return false;
	}

	public static boolean looksLikePgm(DsGraphProgram program) {
		if (program == null || program.isEmpty()) {
			return false;
		}
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind != DsNodeKind.CFG_WEPKIND) {
				continue;
			}
			int w = node.arg0;
			if (node.tune != null && node.tune.length > 0) {
				w = Math.round(node.tune[0]);
			}
			if (DsTuneSheet.clampWeapon(w) == 11) {
				return true;
			}
		}
		return false;
	}

	public static boolean looksLikeMine(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeAgm(program) || looksLikeArm(program)
				|| looksLikePgm(program)) {
			return false;
		}
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind != DsNodeKind.CFG_WEPKIND) {
				continue;
			}
			int w = node.arg0;
			if (node.tune != null && node.tune.length > 0) {
				w = Math.round(node.tune[0]);
			}
			if (DsTuneSheet.clampWeapon(w) == 9) {
				return true;
			}
		}
		return false;
	}

	public static boolean looksLikeArm(DsGraphProgram program) {
		if (program == null || program.isEmpty()) {
			return false;
		}
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind != DsNodeKind.CFG_WEPKIND) {
				continue;
			}
			int w = node.arg0;
			if (node.tune != null && node.tune.length > 0) {
				w = Math.round(node.tune[0]);
			}
			if (DsTuneSheet.clampWeapon(w) == 10) {
				return true;
			}
		}
		return false;
	}

	public static boolean looksLikeTorpedo(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeAgm(program) || looksLikeArm(program)
				|| looksLikeMine(program) || looksLikePgm(program)) {
			return false;
		}
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind != DsNodeKind.CFG_WEPKIND) {
				continue;
			}
			int w = node.arg0;
			if (node.tune != null && node.tune.length > 0) {
				w = Math.round(node.tune[0]);
			}
			if (DsTuneSheet.clampWeapon(w) == 2) {
				return true;
			}
		}
		return false;
	}

	public static boolean looksLikeTailGun(DsGraphProgram program) {
		return tailGunNode(program) != null;
	}

	public static DsGraphNode tailGunNode(DsGraphProgram program) {
		if (program == null || program.isEmpty()) {
			return null;
		}
		for (DsGraphNode node : program.nodes) {
			if (node != null && node.kind == DsNodeKind.TAIL_GUN) {
				return node;
			}
		}
		return null;
	}

	public static boolean looksLikeBvr(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeAgm(program) || looksLikeArm(program)) {
			return false;
		}
		boolean gun = false;
		boolean close = false;
		boolean far = false;
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind == null) {
				continue;
			}
			if (node.kind == DsNodeKind.FIRE_GUN) {
				gun = true;
			}
			if (node.kind == DsNodeKind.FIRE_CLOSE) {
				close = true;
			}
			if (node.kind == DsNodeKind.FIRE_FAR) {
				far = true;
			}
		}
		return gun && close && far;
	}

	public static boolean looksLikeHeliAgm(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeAgm(program) || looksLikeBvr(program)
				|| looksLikeFox2(program)) {
			return false;
		}
		for (DsGraphNode node : program.nodes) {
			if (node != null && node.kind == DsNodeKind.NOTE && node.arg0 == 7) {
				return true;
			}
		}
		return false;
	}

	public static boolean looksLikeHeliGun(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeAgm(program) || looksLikeBvr(program)
				|| looksLikeFox2(program) || looksLikeHeliAgm(program)) {
			return false;
		}
		for (DsGraphNode node : program.nodes) {
			if (node != null && node.kind == DsNodeKind.NOTE && node.arg0 == 6) {
				return true;
			}
		}
		return false;
	}

	public static boolean looksLikeFox2(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeAgm(program) || looksLikeBvr(program)) {
			return false;
		}
		boolean gun = false;
		boolean close = false;
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind == null) {
				continue;
			}
			if (node.kind == DsNodeKind.FIRE_GUN) {
				gun = true;
			}
			if (node.kind == DsNodeKind.FIRE_CLOSE) {
				close = true;
			}
		}
		return gun && close;
	}

	public static boolean looksLikeBomber(DsGraphProgram program) {
		if (program == null || program.isEmpty() || looksLikeFox2(program) || looksLikeBvr(program)
				|| looksLikeHeliGun(program) || looksLikeHeliAgm(program) || looksLikeTorpedo(program)
				|| looksLikeAgm(program) || looksLikeMine(program) || looksLikeArm(program)
				|| looksLikePgm(program)) {
			return false;
		}
		boolean body = false;
		boolean drop = false;
		boolean dogfight = false;
		for (DsGraphNode node : program.nodes) {
			if (node == null || node.kind == null) {
				continue;
			}
			if (node.kind == DsNodeKind.CFG_AIR || node.kind == DsNodeKind.CFG_FLIGHT
					|| node.kind == DsNodeKind.CFG_WEAPON || node.kind == DsNodeKind.CFG_LOADOUT
					|| node.kind == DsNodeKind.CFG_POLICY || node.kind == DsNodeKind.CFG_SPEED
					|| node.kind == DsNodeKind.CFG_AMMO || node.kind == DsNodeKind.CFG_WEPKIND
					|| node.kind == DsNodeKind.CFG_YAW_RATE || node.kind == DsNodeKind.CFG_PITCH_RATE
					|| node.kind == DsNodeKind.CFG_WEPCLASS
					|| node.kind == DsNodeKind.CFG_LOCK_CONE || node.kind == DsNodeKind.CFG_LOCK_SEC
					|| node.kind == DsNodeKind.CFG_TRACK_CONE) {
				body = true;
			}
			if (node.kind == DsNodeKind.FIRE_CLOSE || node.kind == DsNodeKind.FIRE_FAR) {
				drop = true;
			}
			if (node.kind == DsNodeKind.IF_GUN || node.kind == DsNodeKind.IF_NEAR
					|| node.kind == DsNodeKind.IF_CLOSE) {
				dogfight = true;
			}
		}
		return body && drop && !dogfight;
	}

	private static DsGraphProgram makeAirDefault() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 72, 16, -1));
		nodes.add(cfg(16, DsNodeKind.CFG_POLICY, 120, 72, 18, DsTuneSheet.MID, null));
		nodes.add(knob(18, DsNodeKind.CFG_SPEED, 280, 72, 19, 48.0f));
		nodes.add(knob(19, DsNodeKind.CFG_WEPKIND, 440, 72, 17, 0.0f));
		nodes.add(knob(17, DsNodeKind.CFG_AMMO, 600, 72, 1, 6.0f));
		nodes.add(new DsGraphNode(1, DsNodeKind.IF_AMMO, 760, 64, 2, 8));
		nodes.add(new DsGraphNode(2, DsNodeKind.IF_INBOUND, 940, 64, 9, 3));
		nodes.add(new DsGraphNode(3, DsNodeKind.IF_TARGET, 1120, 64, 4, 10));
		nodes.add(new DsGraphNode(4, DsNodeKind.IF_GUN, 1300, 64, 11, 5));
		nodes.add(new DsGraphNode(5, DsNodeKind.IF_NEAR, 1480, 64, 12, 6));
		nodes.add(new DsGraphNode(6, DsNodeKind.IF_CLOSE, 1660, 64, 13, 7));
		nodes.add(new DsGraphNode(7, DsNodeKind.IF_RACK, 1840, 64, 14, 15));
		nodes.add(new DsGraphNode(8, DsNodeKind.RTB, 760, 140, -1, -1));
		nodes.add(new DsGraphNode(9, DsNodeKind.DEFEND, 940, 140, -1, -1));
		nodes.add(new DsGraphNode(10, DsNodeKind.HOLD, 1120, 140, -1, -1));
		nodes.add(new DsGraphNode(11, DsNodeKind.DEFEND, 1300, 140, -1, -1));
		nodes.add(new DsGraphNode(12, DsNodeKind.HOLD, 1480, 140, -1, -1));
		nodes.add(new DsGraphNode(13, DsNodeKind.ENGAGE, 1660, 140, -1, -1));
		nodes.add(new DsGraphNode(14, DsNodeKind.ENGAGE, 1840, 40, -1, -1));
		nodes.add(new DsGraphNode(15, DsNodeKind.HOLD, 1840, 140, -1, -1));
		return new DsGraphProgram(nodes);
	}

	/**
	 * 机炮格斗：炮弹沿机头直飞，提前量靠拉机头。
	 * 节点 id 从 16 起，不占用 makeAirDefault 的 1–15。
	 */
	private static DsGraphProgram makeGunDogfight() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 80, 16, -1));
		nodes.add(knob(16, DsNodeKind.CFG_SPEED, 140, 80, 17, 52.0f));
		nodes.add(knob(17, DsNodeKind.CFG_YAW_RATE, 300, 80, 18, 12.0f));
		nodes.add(knob(18, DsNodeKind.CFG_PITCH_RATE, 500, 80, 19, 6.0f));
		nodes.add(knob(19, DsNodeKind.CFG_WEPKIND, 700, 80, 20, 0.0f));
		nodes.add(knob(20, DsNodeKind.CFG_AMMO, 860, 80, 21, 30.0f));
		nodes.add(new DsGraphNode(21, DsNodeKind.IF_AMMO, 1040, 72, 22, 23));
		nodes.add(new DsGraphNode(22, DsNodeKind.IF_TARGET, 1220, 72, 24, 25));
		nodes.add(new DsGraphNode(23, DsNodeKind.RTB, 1040, 160, -1, -1));
		nodes.add(new DsGraphNode(25, DsNodeKind.HOLD, 1220, 160, -1, -1));
		nodes.add(new DsGraphNode(24, DsNodeKind.IF_INBOUND, 1400, 16, 26, 28));
		nodes.add(new DsGraphNode(26, DsNodeKind.CHAFF, 1580, 8, 27, -1));
		DsGraphNode beam = new DsGraphNode(27, DsNodeKind.TURN_BEAM, 1760, 8, 40, -1);
		beam.argVal = 90.0f;
		nodes.add(beam);
		nodes.add(new DsGraphNode(40, DsNodeKind.GOTO, 1940, 8, 24, -1));
		nodes.add(new DsGraphNode(28, DsNodeKind.IF_RANGE_GT, 1400, 160, 29, 30, 0, 0, 180.0f));
		nodes.add(new DsGraphNode(29, DsNodeKind.FACE, 1580, 152, -1, -1));
		nodes.add(new DsGraphNode(30, DsNodeKind.IF_RANGE_LT, 1400, 248, 31, 32, 0, 0, 25.0f));
		nodes.add(new DsGraphNode(31, DsNodeKind.SEPARATE, 1580, 240, -1, -1));
		nodes.add(new DsGraphNode(32, DsNodeKind.IF_NOSE, 1400, 336, 33, 34, 0, 0, 85.0f));
		nodes.add(new DsGraphNode(33, DsNodeKind.FIRE_GUN, 1580, 328, -1, -1));
		nodes.add(new DsGraphNode(34, DsNodeKind.FACE, 1580, 400, -1, -1));
		DsGraphNode note = new DsGraphNode(41, DsNodeKind.NOTE, 140, 200, -1, -1);
		note.arg0 = 3;
		nodes.add(note);
		return new DsGraphProgram(nodes);
	}

	/**
	 * 近距红外＋机炮：6 发 FOX-2。有弹先拉到 800。450–800 通场打弹（每趟最多 2），&lt;450 机炮，&lt;85 拉开到 800。
	 * 节点 id 从 16 起，不占用 makeAirDefault 的 1–15。
	 */
	private static DsGraphProgram makeFox2Dogfight() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 80, 16, -1));
		nodes.add(knob(16, DsNodeKind.CFG_SPEED, 140, 80, 17, 52.0f));
		nodes.add(knob(17, DsNodeKind.CFG_YAW_RATE, 300, 80, 18, 12.0f));
		nodes.add(knob(18, DsNodeKind.CFG_PITCH_RATE, 500, 80, 19, 6.0f));
		nodes.add(knob(19, DsNodeKind.CFG_WEPKIND, 700, 80, 20, 4.0f));
		nodes.add(knob(20, DsNodeKind.CFG_AMMO, 860, 80, 21, 6.0f));
		nodes.add(new DsGraphNode(21, DsNodeKind.IF_AMMO, 1040, 72, 22, 23));
		nodes.add(new DsGraphNode(22, DsNodeKind.IF_TARGET, 1220, 72, 24, 25));
		nodes.add(new DsGraphNode(23, DsNodeKind.IF_RANGE_LT, 1040, 160, 61, 62, 0, 0, 25.0f));
		nodes.add(new DsGraphNode(61, DsNodeKind.SEPARATE, 1220, 152, -1, -1));
		nodes.add(new DsGraphNode(62, DsNodeKind.IF_NOSE, 1040, 248, 63, 64, 0, 0, 85.0f));
		nodes.add(new DsGraphNode(63, DsNodeKind.FIRE_GUN, 1220, 240, -1, -1));
		nodes.add(new DsGraphNode(64, DsNodeKind.FACE, 1220, 328, -1, -1));
		nodes.add(new DsGraphNode(25, DsNodeKind.HOLD, 1220, 160, -1, -1));
		nodes.add(new DsGraphNode(24, DsNodeKind.IF_INBOUND, 1400, 16, 26, 28));
		nodes.add(new DsGraphNode(26, DsNodeKind.CHAFF, 1580, 8, 27, -1));
		DsGraphNode beam = new DsGraphNode(27, DsNodeKind.TURN_BEAM, 1760, 8, 40, -1);
		beam.argVal = 90.0f;
		nodes.add(beam);
		nodes.add(new DsGraphNode(40, DsNodeKind.GOTO, 1940, 8, 24, -1));
		nodes.add(new DsGraphNode(28, DsNodeKind.IF_RANGE_GT, 1400, 160, 29, 50, 0, 0, 800.0f));
		nodes.add(new DsGraphNode(29, DsNodeKind.FACE, 1580, 152, -1, -1));
		nodes.add(new DsGraphNode(50, DsNodeKind.IF_RANGE_LT, 1400, 248, 31, 70, 0, 0, 25.0f)); // GUN-1: break only to avoid collision (FighterAirPilot.GUN_BREAK)
		nodes.add(new DsGraphNode(31, DsNodeKind.SEPARATE, 1580, 240, -1, -1));
		nodes.add(new DsGraphNode(70, DsNodeKind.IF_RANGE_LT, 1400, 336, 71, 51, 0, 0, 450.0f));
		nodes.add(new DsGraphNode(71, DsNodeKind.IF_NOSE, 1400, 424, 72, 34, 0, 0, 85.0f));
		nodes.add(new DsGraphNode(72, DsNodeKind.FIRE_GUN, 1760, 416, -1, -1));
		nodes.add(new DsGraphNode(51, DsNodeKind.IF_NOSE, 1400, 512, 53, 34, 0, 0, 95.0f));
		DsGraphNode fox = new DsGraphNode(53, DsNodeKind.FIRE_CLOSE, 1760, 504, -1, -1, 0, 40, 1.0f);
		nodes.add(fox);
		nodes.add(new DsGraphNode(34, DsNodeKind.FACE, 1580, 592, -1, -1));
		DsGraphNode note = new DsGraphNode(41, DsNodeKind.NOTE, 140, 200, -1, -1);
		note.arg0 = 4;
		nodes.add(note);
		return new DsGraphProgram(nodes);
	}

	/**
	 * 远距主动＋近距红外＋机炮：6 发 FOX-3、2 发 FOX-2。
	 * &gt;2200 接近；800–2200 打远距（每趟最多 2，锁定报 RWR）；450–800 近距；&lt;450 机炮；&lt;85 拉开。
	 * 节点 id 从 16 起，不占用 makeAirDefault 的 1–15。
	 */
	private static DsGraphProgram makeBvrMix() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 80, 16, -1));
		nodes.add(knob(16, DsNodeKind.CFG_SPEED, 140, 80, 17, 52.0f));
		nodes.add(knob(17, DsNodeKind.CFG_YAW_RATE, 300, 80, 18, 12.0f));
		nodes.add(knob(18, DsNodeKind.CFG_PITCH_RATE, 500, 80, 19, 6.0f));
		nodes.add(knob(19, DsNodeKind.CFG_WEPKIND, 700, 80, 20, 5.0f));
		nodes.add(knob(20, DsNodeKind.CFG_AMMO, 860, 80, 21, 8.0f));
		nodes.add(new DsGraphNode(21, DsNodeKind.IF_AMMO, 1040, 72, 22, 23));
		nodes.add(new DsGraphNode(22, DsNodeKind.IF_TARGET, 1220, 72, 24, 25));
		nodes.add(new DsGraphNode(23, DsNodeKind.IF_RANGE_LT, 1040, 160, 61, 62, 0, 0, 25.0f));
		nodes.add(new DsGraphNode(61, DsNodeKind.SEPARATE, 1220, 152, -1, -1));
		nodes.add(new DsGraphNode(62, DsNodeKind.IF_NOSE, 1040, 248, 63, 64, 0, 0, 85.0f));
		nodes.add(new DsGraphNode(63, DsNodeKind.FIRE_GUN, 1220, 240, -1, -1));
		nodes.add(new DsGraphNode(64, DsNodeKind.FACE, 1220, 328, -1, -1));
		nodes.add(new DsGraphNode(25, DsNodeKind.HOLD, 1220, 160, -1, -1));
		nodes.add(new DsGraphNode(24, DsNodeKind.IF_INBOUND, 1400, 16, 26, 28));
		nodes.add(new DsGraphNode(26, DsNodeKind.CHAFF, 1580, 8, 27, -1));
		DsGraphNode beam = new DsGraphNode(27, DsNodeKind.TURN_BEAM, 1760, 8, 40, -1);
		beam.argVal = 90.0f;
		nodes.add(beam);
		nodes.add(new DsGraphNode(40, DsNodeKind.GOTO, 1940, 8, 24, -1));
		nodes.add(new DsGraphNode(28, DsNodeKind.IF_RANGE_GT, 1400, 160, 29, 50, 0, 0, 2200.0f));
		nodes.add(new DsGraphNode(29, DsNodeKind.FACE, 1580, 152, -1, -1));
		nodes.add(new DsGraphNode(50, DsNodeKind.IF_RANGE_LT, 1400, 248, 31, 70, 0, 0, 25.0f)); // GUN-1: break only to avoid collision (FighterAirPilot.GUN_BREAK)
		nodes.add(new DsGraphNode(31, DsNodeKind.SEPARATE, 1580, 240, -1, -1));
		nodes.add(new DsGraphNode(70, DsNodeKind.IF_RANGE_LT, 1400, 336, 71, 82, 0, 0, 450.0f));
		nodes.add(new DsGraphNode(71, DsNodeKind.IF_NOSE, 1400, 424, 72, 34, 0, 0, 85.0f));
		nodes.add(new DsGraphNode(72, DsNodeKind.FIRE_GUN, 1760, 416, -1, -1));
		nodes.add(new DsGraphNode(82, DsNodeKind.IF_RANGE_LT, 1400, 512, 83, 51, 0, 0, 800.0f));
		nodes.add(new DsGraphNode(83, DsNodeKind.IF_NOSE, 1400, 600, 84, 34, 0, 0, 95.0f));
		DsGraphNode fox = new DsGraphNode(84, DsNodeKind.FIRE_CLOSE, 1760, 592, -1, -1, 0, 40, 1.0f);
		nodes.add(fox);
		nodes.add(new DsGraphNode(51, DsNodeKind.IF_NOSE, 1400, 688, 53, 34, 0, 0, 95.0f));
		DsGraphNode far = new DsGraphNode(53, DsNodeKind.FIRE_FAR, 1760, 680, -1, -1, 0, 40, 1.0f);
		nodes.add(far);
		nodes.add(new DsGraphNode(34, DsNodeKind.FACE, 1580, 776, -1, -1));
		DsGraphNode note = new DsGraphNode(41, DsNodeKind.NOTE, 140, 200, -1, -1);
		note.arg0 = 5;
		nodes.add(note);
		return new DsGraphProgram(nodes);
	}

	/**
	 * 直升机机枪：海平面+60、450 悬停对正；少数通场飞跃船只。
	 * 节点 id 从 16 起，不占用 makeAirDefault 的 1–15。
	 */
	private static DsGraphProgram makeHeliGun() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 80, 16, -1));
		nodes.add(knob(16, DsNodeKind.CFG_SPEED, 140, 80, 17, 0.0f));
		nodes.add(knob(17, DsNodeKind.CFG_YAW_RATE, 300, 80, 18, 12.0f));
		nodes.add(knob(18, DsNodeKind.CFG_PITCH_RATE, 500, 80, 19, 4.0f));
		nodes.add(knob(19, DsNodeKind.CFG_WEPKIND, 700, 80, 20, 0.0f));
		nodes.add(knob(20, DsNodeKind.CFG_AMMO, 860, 80, 21, 30.0f));
		nodes.add(new DsGraphNode(21, DsNodeKind.IF_AMMO, 1040, 72, 22, 23));
		nodes.add(new DsGraphNode(22, DsNodeKind.IF_TARGET, 1220, 72, 24, 25));
		nodes.add(new DsGraphNode(23, DsNodeKind.RTB, 1040, 160, -1, -1));
		nodes.add(new DsGraphNode(25, DsNodeKind.HOLD, 1220, 160, -1, -1));
		nodes.add(new DsGraphNode(24, DsNodeKind.IF_INBOUND, 1400, 16, 26, 28));
		nodes.add(new DsGraphNode(26, DsNodeKind.CHAFF, 1580, 8, 27, -1));
		DsGraphNode beam = new DsGraphNode(27, DsNodeKind.TURN_BEAM, 1760, 8, 40, -1);
		beam.argVal = 90.0f;
		nodes.add(beam);
		nodes.add(new DsGraphNode(40, DsNodeKind.GOTO, 1940, 8, 24, -1));
		nodes.add(new DsGraphNode(28, DsNodeKind.FIRE_GUN, 1400, 160, -1, -1));
		DsGraphNode note = new DsGraphNode(41, DsNodeKind.NOTE, 140, 200, -1, -1);
		note.arg0 = 6;
		nodes.add(note);
		return new DsGraphProgram(nodes);
	}

	/**
	 * 直升机激光 AGM：450 悬停对正，远距离 16 发、一次 2 发间隔 1 秒、冷却 8 秒。
	 * 节点 id 从 16 起，不占用 makeAirDefault 的 1–15。
	 */
	private static DsGraphProgram makeHeliAgm() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 80, 16, -1));
		nodes.add(knob(16, DsNodeKind.CFG_SPEED, 140, 80, 17, 0.0f));
		nodes.add(knob(17, DsNodeKind.CFG_YAW_RATE, 300, 80, 18, 12.0f));
		nodes.add(knob(18, DsNodeKind.CFG_PITCH_RATE, 500, 80, 19, 4.0f));
		nodes.add(knob(19, DsNodeKind.CFG_WEPKIND, 700, 80, 20, 0.0f));
		nodes.add(knob(20, DsNodeKind.CFG_AMMO, 860, 80, 21, 16.0f));
		nodes.add(new DsGraphNode(21, DsNodeKind.IF_AMMO, 1040, 72, 22, 23));
		nodes.add(new DsGraphNode(22, DsNodeKind.IF_TARGET, 1220, 72, 24, 25));
		nodes.add(new DsGraphNode(23, DsNodeKind.RTB, 1040, 160, -1, -1));
		nodes.add(new DsGraphNode(25, DsNodeKind.HOLD, 1220, 160, -1, -1));
		nodes.add(new DsGraphNode(24, DsNodeKind.IF_INBOUND, 1400, 16, 26, 28));
		nodes.add(new DsGraphNode(26, DsNodeKind.CHAFF, 1580, 8, 27, -1));
		DsGraphNode beam = new DsGraphNode(27, DsNodeKind.TURN_BEAM, 1760, 8, 40, -1);
		beam.argVal = 90.0f;
		nodes.add(beam);
		nodes.add(new DsGraphNode(40, DsNodeKind.GOTO, 1940, 8, 24, -1));
		DsGraphNode fire = new DsGraphNode(28, DsNodeKind.FIRE_FAR, 1400, 160, -1, -1, 0, 20, 2.0f);
		nodes.add(fire);
		DsGraphNode note = new DsGraphNode(41, DsNodeKind.NOTE, 140, 200, -1, -1);
		note.arg0 = 7;
		nodes.add(note);
		return new DsGraphProgram(nodes);
	}

	/**
	 * ye28 图上是什么 tick 就做什么；距敌全是水平 XZ，不含高度。
	 * 来袭导弹：先抛诱饵再切向 90°、下滑、爬升并回跳。
	 * 火控锁定但没来弹：预备39线（1–2 / 10–11 点靠近目标）。
	 * 导弹脱锁或没锁定：机头回转目标后走投弹链。
	 */
	private static DsGraphProgram makeBomberDefault() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 80, 18, -1));
		nodes.add(knob(18, DsNodeKind.CFG_SPEED, 140, 80, 19, 48.0f));
		nodes.add(knob(19, DsNodeKind.CFG_YAW_RATE, 300, 80, 20, 5.0f));
		nodes.add(knob(20, DsNodeKind.CFG_PITCH_RATE, 500, 80, 1, 0.0f));
		nodes.add(cfg(1, DsNodeKind.CFG_AIR, 700, 80, 21, DsTuneSheet.MID, bomberAirTune()));
		nodes.add(knob(21, DsNodeKind.CFG_WEPKIND, 860, 80, 2, 7.0f));
		nodes.add(cfg(2, DsNodeKind.CFG_WEAPON, 1020, 80, 16, 7, bomberWeaponTune()));
		nodes.add(knob(16, DsNodeKind.CFG_AMMO, 1220, 80, 17, 5.0f));
		nodes.add(cfg(17, DsNodeKind.CFG_POLICY, 1380, 80, 3, DsTuneSheet.MID, null));
		nodes.add(new DsGraphNode(3, DsNodeKind.IF_AMMO, 1560, 72, 4, 8));
		nodes.add(new DsGraphNode(4, DsNodeKind.IF_TARGET, 1720, 72, 30, 9));
		nodes.add(new DsGraphNode(30, DsNodeKind.IF_INBOUND, 1880, 16, 41, 31));
		nodes.add(new DsGraphNode(31, DsNodeKind.IF_FC_LOCK, 1880, 72, 50, 5));
		DsGraphNode crank = new DsGraphNode(50, DsNodeKind.TURN_CRANK, 2060, 64, -1, -1);
		crank.argVal = 45.0f;
		nodes.add(crank);
		nodes.add(new DsGraphNode(41, DsNodeKind.CHAFF, 2060, 8, 42, -1));
		DsGraphNode beam = new DsGraphNode(42, DsNodeKind.TURN_BEAM, 2240, 8, 43, -1);
		beam.argVal = 90.0f;
		nodes.add(beam);
		DsGraphNode dive = new DsGraphNode(43, DsNodeKind.DIVE_BY, 2420, 0, 45, -1);
		dive.argVal = 20.0f;
		dive.arg0 = 20;
		dive.arg1 = 80;
		nodes.add(dive);
		DsGraphNode climbBy = new DsGraphNode(45, DsNodeKind.CLIMB_BY, 2600, 0, 47, -1);
		climbBy.argVal = 20.0f;
		climbBy.arg0 = 20;
		climbBy.arg1 = 80;
		nodes.add(climbBy);
		nodes.add(new DsGraphNode(47, DsNodeKind.GOTO, 2780, 8, 30, -1));
		nodes.add(new DsGraphNode(51, DsNodeKind.NOTE, 2240, 72, -1, -1));
		nodes.add(new DsGraphNode(5, DsNodeKind.IF_RANGE_GT, 1880, 200, 10, 15, 0, 0, 350.0f));
		nodes.add(new DsGraphNode(15, DsNodeKind.IF_RANGE_GT, 2060, 200, 10, 6, 0, 0, 300.0f));
		nodes.add(new DsGraphNode(6, DsNodeKind.IF_NOSE, 2240, 200, 7, 11, 0, 0, 20.0f));
		nodes.add(new DsGraphNode(7, DsNodeKind.IF_ALT_LT, 2420, 200, 12, 13, 0, 0, 80.0f));
		nodes.add(new DsGraphNode(8, DsNodeKind.RTB, 1560, 160, -1, -1));
		nodes.add(new DsGraphNode(9, DsNodeKind.SPEED_UP, 1720, 160, -1, -1, 0, 0, 48.0f));
		nodes.add(new DsGraphNode(10, DsNodeKind.FACE, 1880, 260, -1, -1));
		nodes.add(new DsGraphNode(11, DsNodeKind.SEPARATE, 2240, 260, -1, -1));
		nodes.add(new DsGraphNode(12, DsNodeKind.CLIMB, 2600, 168, -1, -1, 0, 0, 80.0f));
		DsGraphNode drop = new DsGraphNode(13, DsNodeKind.FIRE_CLOSE, 2420, 260, -1, -1, 0, 10, 5.0f);
		nodes.add(drop);
		return new DsGraphProgram(nodes);
	}

	/**
	 * il-28AGM：39 链不变，投弹换成机头锥角自动锁定 + 射玩家 AGM。
	 */
	private static DsGraphProgram makeAgmDefault() {
		List<DsGraphNode> nodes = new ArrayList<>();
		DsGraphNode start = new DsGraphNode(0, DsNodeKind.START, 8, 80, 18, -1);
		start.more = new int[]{70};
		nodes.add(start);
		nodes.add(knob(18, DsNodeKind.CFG_SPEED, 140, 80, 19, 48.0f));
		nodes.add(knob(19, DsNodeKind.CFG_YAW_RATE, 300, 80, 20, 12.0f));
		nodes.add(knob(20, DsNodeKind.CFG_PITCH_RATE, 500, 80, 1, 4.0f));
		nodes.add(cfg(1, DsNodeKind.CFG_AIR, 700, 80, 21, DsTuneSheet.MID, agmAirTune()));
		nodes.add(knob(21, DsNodeKind.CFG_WEPKIND, 860, 80, 2, 8.0f));
		nodes.add(cfg(2, DsNodeKind.CFG_WEAPON, 1020, 80, 16, 8, agmWeaponTune()));
		nodes.add(knob(16, DsNodeKind.CFG_AMMO, 1220, 80, 17, 4.0f));
		nodes.add(cfg(17, DsNodeKind.CFG_POLICY, 1380, 80, 52, DsTuneSheet.MID, null));
		nodes.add(knob(52, DsNodeKind.CFG_LOCK_CONE, 1560, 80, 53, 45.0f));
		nodes.add(knob(53, DsNodeKind.CFG_LOCK_SEC, 1740, 80, 54, 1.5f));
		nodes.add(knob(54, DsNodeKind.CFG_TRACK_CONE, 1920, 80, 3, 75.0f));
		nodes.add(new DsGraphNode(3, DsNodeKind.IF_AMMO, 2100, 72, 4, 8));
		nodes.add(new DsGraphNode(4, DsNodeKind.IF_TARGET, 2260, 72, 30, 9));
		nodes.add(new DsGraphNode(30, DsNodeKind.IF_INBOUND, 2420, 16, 41, 31));
		nodes.add(new DsGraphNode(31, DsNodeKind.IF_FC_LOCK, 2420, 72, 60, 55));
		nodes.add(new DsGraphNode(60, DsNodeKind.IF_RANGE_GT, 2600, 72, 50, 55, 0, 0, 1000.0f));
		DsGraphNode crank = new DsGraphNode(50, DsNodeKind.TURN_CRANK, 2780, 64, -1, -1);
		crank.argVal = 45.0f;
		nodes.add(crank);
		nodes.add(new DsGraphNode(41, DsNodeKind.CHAFF, 2600, 8, 42, -1));
		DsGraphNode beam = new DsGraphNode(42, DsNodeKind.TURN_BEAM, 2780, 8, 43, -1);
		beam.argVal = 90.0f;
		nodes.add(beam);
		DsGraphNode dive = new DsGraphNode(43, DsNodeKind.DIVE_BY, 2960, 0, 45, -1);
		dive.argVal = 20.0f;
		dive.arg0 = 20;
		dive.arg1 = 80;
		nodes.add(dive);
		DsGraphNode climbBy = new DsGraphNode(45, DsNodeKind.CLIMB_BY, 3140, 0, 47, -1);
		climbBy.argVal = 20.0f;
		climbBy.arg0 = 20;
		climbBy.arg1 = 80;
		nodes.add(climbBy);
		nodes.add(new DsGraphNode(47, DsNodeKind.GOTO, 3320, 8, 30, -1));
		nodes.add(new DsGraphNode(51, DsNodeKind.NOTE, 2780, 72, -1, -1));
		nodes.add(new DsGraphNode(55, DsNodeKind.IF_AGM_LOCK, 2420, 200, 56, 58));
		nodes.add(new DsGraphNode(58, DsNodeKind.IF_RANGE_GT, 2600, 200, 10, 11, 0, 0, 750.0f));
		DsGraphNode fire = new DsGraphNode(56, DsNodeKind.FIRE_FAR, 2780, 200, -1, -1, 0, 20, 1.0f);
		nodes.add(fire);
		nodes.add(new DsGraphNode(8, DsNodeKind.RTB, 2100, 160, -1, -1));
		nodes.add(new DsGraphNode(9, DsNodeKind.SPEED_UP, 2260, 160, -1, -1, 0, 0, 48.0f));
		nodes.add(new DsGraphNode(10, DsNodeKind.FACE, 2420, 260, -1, -1));
		nodes.add(new DsGraphNode(11, DsNodeKind.SEPARATE, 2240, 260, -1, -1));
		DsGraphNode tailNote = new DsGraphNode(70, DsNodeKind.NOTE, 140, 340, 71, -1);
		tailNote.arg0 = 2;
		nodes.add(tailNote);
		nodes.add(new DsGraphNode(71, DsNodeKind.TAIL_GUN, 360, 340, -1, -1, 60, 100, 200.0f));
		return new DsGraphProgram(nodes);
	}

	private static DsGraphProgram makeTorpedoDefault() {
		List<DsGraphNode> nodes = new ArrayList<>();
		nodes.add(new DsGraphNode(0, DsNodeKind.START, 8, 80, 18, -1));
		nodes.add(knob(18, DsNodeKind.CFG_SPEED, 140, 80, 19, 32.0f));
		nodes.add(knob(19, DsNodeKind.CFG_YAW_RATE, 300, 80, 20, 8.0f));
		nodes.add(knob(20, DsNodeKind.CFG_PITCH_RATE, 500, 80, 1, 6.0f));
		nodes.add(cfg(1, DsNodeKind.CFG_AIR, 700, 80, 21, DsTuneSheet.MID, torpedoAirTune()));
		nodes.add(knob(21, DsNodeKind.CFG_WEPKIND, 860, 80, 2, 2.0f));
		nodes.add(cfg(2, DsNodeKind.CFG_WEAPON, 1020, 80, 16, 2, torpedoWeaponTune()));
		nodes.add(knob(16, DsNodeKind.CFG_AMMO, 1220, 80, 17, 3.0f));
		nodes.add(cfg(17, DsNodeKind.CFG_POLICY, 1380, 80, 3, DsTuneSheet.MID, null));
		nodes.add(new DsGraphNode(3, DsNodeKind.IF_AMMO, 1560, 72, 4, 8));
		nodes.add(new DsGraphNode(4, DsNodeKind.IF_TARGET, 1720, 72, 5, 9));
		nodes.add(new DsGraphNode(5, DsNodeKind.IF_RANGE_GT, 1880, 72, 10, 15, 0, 0, 75.0f));
		nodes.add(new DsGraphNode(15, DsNodeKind.IF_RANGE_LT, 2060, 72, 11, 6, 0, 0, 20.0f));
		nodes.add(new DsGraphNode(6, DsNodeKind.IF_ALT_GT, 2240, 72, 14, 7, 0, 0, 18.0f));
		nodes.add(new DsGraphNode(7, DsNodeKind.IF_NOSE, 2420, 72, 13, 10, 0, 0, 30.0f));
		nodes.add(new DsGraphNode(8, DsNodeKind.RTB, 1560, 160, -1, -1));
		nodes.add(new DsGraphNode(9, DsNodeKind.SPEED_UP, 1720, 160, -1, -1, 0, 0, 32.0f));
		nodes.add(new DsGraphNode(10, DsNodeKind.FACE, 1880, 200, -1, -1));
		nodes.add(new DsGraphNode(11, DsNodeKind.SEPARATE, 2060, 200, -1, -1));
		nodes.add(new DsGraphNode(14, DsNodeKind.DIVE, 2240, 200, -1, -1, 0, 0, 12.0f));
		DsGraphNode drop = new DsGraphNode(13, DsNodeKind.FIRE_CLOSE, 2420, 200, -1, -1, 0, 20, 1.0f);
		nodes.add(drop);
		return new DsGraphProgram(nodes);
	}

	private static DsGraphProgram makeMineDefault() {
		DsGraphProgram src = makeBomberDefault();
		List<DsGraphNode> nodes = src.copyNodes();
		for (DsGraphNode node : nodes) {
			if (node == null || node.kind == null) {
				continue;
			}
			if (node.kind == DsNodeKind.CFG_WEPKIND) {
				node.arg0 = 9;
				node.argVal = 9.0f;
				node.tune = new float[]{9.0f};
			}
			if (node.kind == DsNodeKind.CFG_WEAPON) {
				node.arg0 = 9;
				if (node.tune != null && node.tune.length > 1) {
					node.tune[1] = 9.0f;
				}
			}
			if (node.kind == DsNodeKind.CFG_AMMO) {
				node.argVal = 8.0f;
				node.tune = new float[]{8.0f};
			}
		}
		return new DsGraphProgram(nodes);
	}

	private static DsGraphProgram makePgmDefault() {
		DsGraphProgram src = makeBomberDefault();
		List<DsGraphNode> nodes = src.copyNodes();
		for (DsGraphNode node : nodes) {
			if (node == null || node.kind == null) {
				continue;
			}
			if (node.kind == DsNodeKind.CFG_WEPKIND) {
				node.arg0 = 11;
				node.argVal = 11.0f;
				node.tune = new float[]{11.0f};
			}
			if (node.kind == DsNodeKind.CFG_WEAPON) {
				node.arg0 = 11;
				if (node.tune != null && node.tune.length > 1) {
					node.tune[1] = 11.0f;
				}
			}
			if (node.kind == DsNodeKind.CFG_AMMO) {
				node.argVal = 1.0f;
				node.tune = new float[]{1.0f};
			}
			if (node.kind == DsNodeKind.IF_RANGE_GT) {
				if (node.argVal >= 340.0f && node.argVal <= 360.0f) {
					node.argVal = 1000.0f;
				} else if (node.argVal >= 290.0f && node.argVal <= 310.0f) {
					node.argVal = 800.0f;
				}
			}
			if (node.kind == DsNodeKind.IF_ALT_LT) {
				node.argVal = 280.0f;
			}
			if (node.kind == DsNodeKind.CLIMB) {
				node.argVal = 350.0f;
			}
			if (node.kind == DsNodeKind.FIRE_CLOSE) {
				node.argVal = 1.0f;
				node.arg1 = 10;
			}
		}
		return new DsGraphProgram(nodes);
	}

	private static DsGraphProgram makeArmDefault() {
		DsGraphProgram src = makeAgmDefault();
		List<DsGraphNode> nodes = src.copyNodes();
		for (DsGraphNode node : nodes) {
			if (node == null || node.kind == null) {
				continue;
			}
			if (node.kind == DsNodeKind.CFG_WEPKIND) {
				node.arg0 = 10;
				node.argVal = 10.0f;
				node.tune = new float[]{10.0f};
			}
			if (node.kind == DsNodeKind.CFG_WEAPON) {
				node.arg0 = 10;
				if (node.tune != null && node.tune.length > 1) {
					node.tune[1] = 10.0f;
				}
			}
			if (node.kind == DsNodeKind.CFG_AMMO) {
				node.argVal = 8.0f;
				node.tune = new float[]{8.0f};
			}
		}
		return new DsGraphProgram(nodes);
	}

	private static DsGraphNode knob(int id, DsNodeKind kind, int x, int y, int next, float value) {
		int preset = kind == DsNodeKind.CFG_WEPKIND ? DsTuneSheet.clampWeapon(Math.round(value)) : 0;
		DsGraphNode node = new DsGraphNode(id, kind, x, y, next, -1, preset, 0, value, new float[]{value});
		node.ensureTune();
		if (node.tune != null && node.tune.length > 0) {
			node.tune[0] = value;
		}
		node.argVal = value;
		if (kind == DsNodeKind.CFG_WEPKIND) {
			node.arg0 = preset;
		}
		return node;
	}

	private static DsGraphNode cfg(int id, DsNodeKind kind, int x, int y, int next, int preset, float[] overlay) {
		DsGraphNode node = new DsGraphNode(id, kind, x, y, next, -1, preset, 0, 0.0f, overlay);
		node.ensureTune();
		if (overlay != null && node.tune != null) {
			System.arraycopy(overlay, 0, node.tune, 0, Math.min(overlay.length, node.tune.length));
		} else {
			DsTuneSheet.fill(kind, preset, node.tune);
		}
		return node;
	}

	private static float[] bomberFlightTune() {
		float[] t = new float[DsTuneSheet.len(DsNodeKind.CFG_FLIGHT)];
		DsTuneSheet.fill(DsNodeKind.CFG_FLIGHT, DsTuneSheet.MID, t);
		t[1] = 6.0f;
		t[2] = 4.0f;
		t[3] = 1.0f;
		t[4] = 10.0f;
		t[5] = 22.0f;
		t[6] = 1.5f;
		t[7] = 1.8f;
		t[8] = 0.5f;
		t[9] = 48.0f;
		t[10] = 1.2f;
		return t;
	}

	private static float[] bomberAirTune() {
		float[] t = new float[DsTuneSheet.len(DsNodeKind.CFG_AIR)];
		DsTuneSheet.fill(DsNodeKind.CFG_AIR, DsTuneSheet.MID, t);
		t[0] = 48.0f;
		t[1] = 0.0f;
		t[2] = 8.0f;
		t[3] = 8.0f;
		t[6] = 20.0f;
		t[15] = 0.0f;
		t[16] = 800.0f;
		t[21] = 8.0f;
		t[22] = 8.0f;
		t[23] = 8.0f;
		return t;
	}

	/** 导弹要提前很多开锁/发射，不能跟投弹一样贴到 350 才动手。 */
	private static float[] agmAirTune() {
		float[] t = bomberAirTune();
		t[2] = 500.0f;
		t[16] = 2000.0f;
		t[21] = 420.0f;
		t[22] = 520.0f;
		t[23] = 40.0f;
		return t;
	}

	private static float[] bomberWeaponTune() {
		float[] t = new float[DsTuneSheet.len(DsNodeKind.CFG_WEAPON)];
		DsTuneSheet.fill(DsNodeKind.CFG_WEAPON, 7, t);
		t[3] = 5.0f;
		t[4] = 10.0f;
		t[9] = -5.0f;
		return t;
	}

	private static float[] agmWeaponTune() {
		float[] t = new float[DsTuneSheet.len(DsNodeKind.CFG_WEAPON)];
		DsTuneSheet.fill(DsNodeKind.CFG_WEAPON, 8, t);
		return t;
	}

	private static float[] torpedoAirTune() {
		float[] t = bomberAirTune();
		t[2] = 160.0f;
		t[3] = 16.0f;
		t[16] = 500.0f;
		t[21] = 200.0f;
		t[22] = 280.0f;
		t[23] = 16.0f;
		return t;
	}

	private static float[] torpedoWeaponTune() {
		float[] t = new float[DsTuneSheet.len(DsNodeKind.CFG_WEAPON)];
		DsTuneSheet.fill(DsNodeKind.CFG_WEAPON, 2, t);
		return t;
	}

	private static float[] bomberLoadoutTune() {
		float[] t = new float[DsTuneSheet.len(DsNodeKind.CFG_LOADOUT)];
		DsTuneSheet.fill(DsNodeKind.CFG_LOADOUT, 7, t);
		t[0] = 48.0f;
		t[1] = 7.0f;
		t[2] = 5.0f;
		return t;
	}

	public float knob(DsNodeKind kind, float fallback) {
		if (kind == null) {
			return fallback;
		}
		for (DsGraphNode node : nodes) {
			if (node == null || node.kind != kind) {
				continue;
			}
			if (kind == DsNodeKind.CFG_WEPCLASS) {
				return DsWepClass.clamp(node.arg0);
			}
			node.ensureTune();
			if (node.tune != null && node.tune.length > 0 && Float.isFinite(node.tune[0])) {
				return node.tune[0];
			}
			if (Float.isFinite(node.argVal) && node.argVal != 0.0f) {
				return node.argVal;
			}
		}
		return fallback;
	}

	public static float knobOf(DsProgram program, DsNodeKind kind, float fallback) {
		if (program instanceof DsGraphProgram graph) {
			return graph.knob(kind, fallback);
		}
		return fallback;
	}

	public List<DsGraphNode> copyNodes() {
		List<DsGraphNode> copy = new ArrayList<>();
		for (DsGraphNode node : nodes) {
			copy.add(node.copy());
		}
		return copy;
	}

	/** 写入上船前去掉断线、重复 START 出口，避免旧链当鬼影子链。 */
	public DsGraphProgram readyToInstall() {
		List<DsGraphNode> copy = copyNodes();
		Set<Integer> ids = new HashSet<>();
		for (DsGraphNode node : copy) {
			if (node != null) {
				ids.add(node.id);
			}
		}
		Set<Integer> missing = new HashSet<>();
		for (DsGraphNode node : copy) {
			if (node == null) {
				continue;
			}
			if (node.alt >= 0 && !ids.contains(node.alt)) {
				node.alt = -1;
			}
			for (int id : node.nexts()) {
				if (id >= 0 && !ids.contains(id)) {
					missing.add(id);
				}
			}
		}
		if (!missing.isEmpty()) {
			for (DsGraphNode node : copy) {
				if (node != null) {
					node.dropNexts(missing);
				}
			}
		}
		return new DsGraphProgram(copy);
	}

	public boolean isEmpty() {
		return nodes.isEmpty();
	}

	@Override
	public DsIntent tick(DsWorldView view) {
		if (view == null || nodes.isEmpty()) {
			return DsIntent.hold();
		}
		DsGraphNode start = entry();
		Map<Integer, DsGraphNode> byId = index();
		if (start != null && start.kind == DsNodeKind.START && start.extraCount() > 0) {
			return tickFan(view, start);
		}
		DsGraphNode held = byId.get(DsGraphCursor.nodeOf(view.shipId, 0));
		if (scriptHold(held)) {
			return tickCursor(view, 0, held);
		}
		return tickFrom(view, byId, start, 0);
	}

	private static float argOr(float value, float fallback) {
		return value == 0.0f ? fallback : value;
	}

	private static boolean senseOk(DsNodeKind kind, DsGraphNode node, DsWorldView view) {
		float v = node == null ? 0.0f : node.argVal;
		if (kind == DsNodeKind.IF_RANGE_LT) {
			return DsIfCond.RANGE.matches(view, DsIfCmp.LT, argOr(v, 400.0f));
		}
		if (kind == DsNodeKind.IF_RANGE_GT) {
			return DsIfCond.RANGE.matches(view, DsIfCmp.GT, argOr(v, 400.0f));
		}
		if (kind == DsNodeKind.IF_SPEED_LT) {
			return DsIfCond.SPEED.matches(view, DsIfCmp.LT, argOr(v, 48.0f));
		}
		if (kind == DsNodeKind.IF_SPEED_GT) {
			return DsIfCond.SPEED.matches(view, DsIfCmp.GT, argOr(v, 48.0f));
		}
		if (kind == DsNodeKind.IF_ALT_LT) {
			return DsIfCond.ALT.matches(view, DsIfCmp.LT, argOr(v, 80.0f));
		}
		if (kind == DsNodeKind.IF_ALT_GT) {
			return DsIfCond.ALT.matches(view, DsIfCmp.GT, argOr(v, 80.0f));
		}
		if (kind == DsNodeKind.IF_NOSE) {
			return DsIfCond.NOSE.matches(view, DsIfCmp.GT, argOr(v, 50.0f));
		}
		if (kind == DsNodeKind.IF_CLOSING) {
			return DsIfCond.CLOSING.matches(view, DsIfCmp.LT, 0.0);
		}
		if (kind == DsNodeKind.IF_ROUNDS) {
			return DsIfCond.ROUNDS.matches(view, DsIfCmp.LT, argOr(v, 2.0f));
		}
		if (kind == DsNodeKind.IF_RADAR) {
			if (view.suggestedTarget == 0L) {
				return false;
			}
			double range = view.rangeHoriz();
			double max = view.radarRange > 0.0 ? view.radarRange : 400.0;
			return Double.isFinite(range) && range <= max;
		}
		if (kind == DsNodeKind.IF_DETECT) {
			return view.detectPct >= argOr(v, 50.0f);
		}
		if (kind == DsNodeKind.IF_FC_LOCK) {
			return view.fcLock;
		}
		if (kind == DsNodeKind.IF_AGM_LOCK) {
			return DsAgmLock.held(view.shipId);
		}
		return false;
	}

	public boolean needsCursor() {
		return chainNeedsCursor(entry());
	}

	private boolean chainNeedsCursor(DsGraphNode root) {
		if (root == null) {
			return false;
		}
		Map<Integer, DsGraphNode> byId = index();
		java.util.ArrayDeque<DsGraphNode> q = new java.util.ArrayDeque<>();
		HashSet<Integer> seen = new HashSet<>();
		q.add(root);
		while (!q.isEmpty()) {
			DsGraphNode n = q.poll();
			if (n == null || !seen.add(n.id)) {
				continue;
			}
			if (n.kind == DsNodeKind.WAIT || n.kind == DsNodeKind.COOLDOWN || n.kind == DsNodeKind.GOTO) {
				return true;
			}
			if (n.next >= 0) {
				q.add(byId.get(n.next));
			}
			if (n.alt >= 0) {
				q.add(byId.get(n.alt));
			}
			if (n.kind == DsNodeKind.START) {
				int[] nexts = n.nexts();
				for (int id : nexts) {
					q.add(byId.get(id));
				}
			}
		}
		return false;
	}

	private DsIntent tickFan(DsWorldView view, DsGraphNode start) {
		Map<Integer, DsGraphNode> byId = index();
		int[] roots = start.nexts();
		DsIntent best = DsIntent.hold();
		for (int i = 0; i < roots.length; i++) {
			DsGraphNode root = byId.get(roots[i]);
			if (root == null) {
				continue;
			}
			DsGraphNode held = byId.get(DsGraphCursor.nodeOf(view.shipId, i));
			DsIntent got = scriptHold(held)
					? tickCursor(view, i, held)
					: tickFrom(view, byId, root, i);
			best = prefer(best, got, view);
		}
		return best;
	}

	private static boolean scriptKind(DsNodeKind kind) {
		return kind == DsNodeKind.WAIT || kind == DsNodeKind.COOLDOWN || kind == DsNodeKind.GOTO
				|| kind == DsNodeKind.TURN_LEFT || kind == DsNodeKind.TURN_RIGHT
				|| kind == DsNodeKind.TURN_BEAM || kind == DsNodeKind.CLIMB_BY
				|| kind == DsNodeKind.DIVE_BY || kind == DsNodeKind.CHAFF;
	}

	private static boolean scriptHold(DsGraphNode node) {
		if (node == null || node.kind == null) {
			return false;
		}
		if (scriptKind(node.kind)) {
			return true;
		}
		return node.kind == DsNodeKind.FACE && node.next >= 0;
	}

	private static boolean attackResume(DsNodeKind kind) {
		return kind == DsNodeKind.IF_RANGE_GT || kind == DsNodeKind.IF_RANGE_LT
				|| kind == DsNodeKind.IF_NOSE || kind == DsNodeKind.IF_ALT_LT
				|| kind == DsNodeKind.IF_ALT_GT || kind == DsNodeKind.IF_AMMO
				|| kind == DsNodeKind.IF_TARGET || kind == DsNodeKind.FIRE_CLOSE
				|| kind == DsNodeKind.FIRE_FAR || kind == DsNodeKind.FIRE_GUN
				|| kind == DsNodeKind.RTB || kind == DsNodeKind.SPEED_UP
				|| kind == DsNodeKind.SPEED_DOWN || kind == DsNodeKind.SEPARATE
				|| kind == DsNodeKind.CLIMB || kind == DsNodeKind.DIVE
				|| kind == DsNodeKind.HOLD || kind == DsNodeKind.ENGAGE
				|| kind == DsNodeKind.DEFEND || kind == DsNodeKind.IF_GUN
				|| kind == DsNodeKind.IF_NEAR || kind == DsNodeKind.IF_CLOSE
				|| kind == DsNodeKind.IF_AGM_LOCK;
	}

	private DsIntent tickFrom(DsWorldView view, Map<Integer, DsGraphNode> byId, DsGraphNode cur) {
		return tickFrom(view, byId, cur, 0);
	}

	private DsIntent tickFrom(DsWorldView view, Map<Integer, DsGraphNode> byId, DsGraphNode cur, int chain) {
		int guard = 0;
		while (cur != null && guard++ < MAX_NODES + 4) {
			DsNodeKind kind = cur.kind == null ? DsNodeKind.HOLD : cur.kind;
			if (kind == DsNodeKind.START || kind.tune() || kind == DsNodeKind.GOTO
					|| kind == DsNodeKind.CFG_WEPCLASS || kind == DsNodeKind.NOTE
					|| kind == DsNodeKind.TAIL_GUN) {
				cur = byId.get(cur.next);
				continue;
			}
			if (kind == DsNodeKind.SET_VAR) {
				DsVarStore.set(view.shipId, cur.arg0, cur.num(view));
				cur = byId.get(cur.next);
				continue;
			}
			if (kind == DsNodeKind.IF_TARGET) {
				cur = byId.get(view.suggestedTarget != 0L ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_RACK) {
				cur = byId.get(view.rackSlots > 0 ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_ORD) {
				cur = byId.get(view.ordinanceSlots > 0 ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_AMMO) {
				cur = byId.get(view.ammo ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_INBOUND) {
				cur = byId.get(view.inbound ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_FC_LOCK) {
				cur = byId.get(view.fcLock ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_AGM_LOCK) {
				cur = byId.get(DsAgmLock.held(view.shipId) ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_GUN) {
				cur = byId.get(inRange(view, 0.0, 100.0) ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_NEAR) {
				cur = byId.get(inRange(view, 0.0, 300.0) && view.rangeToTarget < 300.0 ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_CLOSE) {
				cur = byId.get(inRange(view, 300.0, 400.0) ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF) {
				boolean ok = cur.ifOk(view);
				cur = byId.get(ok ? cur.next : cur.alt);
				continue;
			}
			if (kind == DsNodeKind.IF_RANGE_LT || kind == DsNodeKind.IF_RANGE_GT
					|| kind == DsNodeKind.IF_SPEED_LT || kind == DsNodeKind.IF_SPEED_GT
					|| kind == DsNodeKind.IF_ALT_LT || kind == DsNodeKind.IF_ALT_GT
					|| kind == DsNodeKind.IF_NOSE || kind == DsNodeKind.IF_CLOSING
					|| kind == DsNodeKind.IF_ROUNDS || kind == DsNodeKind.IF_RADAR
					|| kind == DsNodeKind.IF_DETECT) {
				cur = byId.get(senseOk(kind, cur, view) ? cur.next : cur.alt);
				continue;
			}
			if (scriptKind(kind) || (kind == DsNodeKind.FACE && cur.next >= 0)) {
				DsGraphCursor.setNode(view.shipId, chain, cur.id);
				return tickCursor(view, chain, cur);
			}
			if (kind == DsNodeKind.ENGAGE) {
				return DsIntent.engage(view.suggestedTarget);
			}
			if (kind == DsNodeKind.DEFEND) {
				return DsIntent.defend();
			}
			if (kind == DsNodeKind.RTB) {
				return new DsIntent(DsIntentKind.RTB, 0L, 0, argOr(cur.num(view), 5.0f));
			}
			if (kind == DsNodeKind.TURN_LEFT) {
				return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, -1, argOr(cur.num(view), 90.0f));
			}
			if (kind == DsNodeKind.TURN_RIGHT) {
				return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, 1, argOr(cur.num(view), 45.0f));
			}
			if (kind == DsNodeKind.TURN_BEAM) {
				return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, 2, argOr(cur.num(view), 90.0f));
			}
			if (kind == DsNodeKind.TURN_CRANK) {
				return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, 3, argOr(cur.num(view), 45.0f));
			}
			if (kind == DsNodeKind.SPEED_DOWN) {
				return new DsIntent(DsIntentKind.SPEED, view.suggestedTarget, 0, cur.accel(view));
			}
			if (kind == DsNodeKind.SPEED_UP) {
				return new DsIntent(DsIntentKind.SPEED, view.suggestedTarget, 1, cur.accel(view));
			}
			if (kind == DsNodeKind.CLIMB) {
				return new DsIntent(DsIntentKind.CLIMB, view.suggestedTarget, 0, cur.num(view));
			}
			if (kind == DsNodeKind.DIVE) {
				return new DsIntent(DsIntentKind.DIVE, view.suggestedTarget, 0, cur.num(view));
			}
			if (kind == DsNodeKind.CLIMB_BY) {
				return new DsIntent(DsIntentKind.CLIMB, view.suggestedTarget, minAgl(cur),
						argOr(cur.num(view), 20.0f), climbDurTicks(cur));
			}
			if (kind == DsNodeKind.DIVE_BY) {
				return new DsIntent(DsIntentKind.DIVE, view.suggestedTarget, minAgl(cur),
						argOr(cur.num(view), 20.0f), climbDurTicks(cur));
			}
			if (kind == DsNodeKind.FACE) {
				return new DsIntent(DsIntentKind.FACE, view.suggestedTarget);
			}
			if (kind == DsNodeKind.SEPARATE) {
				return new DsIntent(DsIntentKind.SEPARATE, view.suggestedTarget);
			}
			if (kind == DsNodeKind.FIRE_CLOSE) {
				return new DsIntent(DsIntentKind.FIRE_CLOSE, view.suggestedTarget, cur.intervalTicks(view, 10),
						argOr(cur.num(view), 5.0f));
			}
			if (kind == DsNodeKind.FIRE_FAR) {
				return new DsIntent(DsIntentKind.FIRE_FAR, view.suggestedTarget, cur.intervalTicks(view, 10),
						argOr(cur.num(view), 1.0f));
			}
			if (kind == DsNodeKind.FIRE_GUN) {
				return new DsIntent(DsIntentKind.FIRE_GUN, view.suggestedTarget, cur.intervalTicks(view, 10), 0.0f);
			}
			if (kind == DsNodeKind.CHAFF) {
				return new DsIntent(DsIntentKind.CHAFF, 0L);
			}
			return DsIntent.hold();
		}
		return DsIntent.hold();
	}

	private static DsIntent prefer(DsIntent a, DsIntent b) {
		if (b == null) {
			return a == null ? DsIntent.hold() : a;
		}
		if (a == null) {
			return b;
		}
		if (rank(b, null) > rank(a, null)) {
			return b;
		}
		return a;
	}

	private static DsIntent prefer(DsIntent a, DsIntent b, DsWorldView view) {
		if (b == null) {
			return a == null ? DsIntent.hold() : a;
		}
		if (a == null) {
			return b;
		}
		if (rank(b, view) > rank(a, view)) {
			return b;
		}
		return a;
	}

	private static int rank(DsIntent intent) {
		return rank(intent, null);
	}

	private static int rank(DsIntent intent, DsWorldView view) {
		if (intent == null || intent.kind == null) {
			return 0;
		}
		boolean threat = view != null && (view.inbound || view.fcLock);
		if (threat && (intent.kind == DsIntentKind.TURN || intent.kind == DsIntentKind.CHAFF
				|| intent.kind == DsIntentKind.CLIMB || intent.kind == DsIntentKind.DIVE
				|| intent.kind == DsIntentKind.WAIT || intent.kind == DsIntentKind.SPEED
				|| intent.kind == DsIntentKind.DEFEND || intent.kind == DsIntentKind.FACE)) {
			return 80;
		}
		return switch (intent.kind) {
			case RTB -> 70;
			case FIRE_FAR -> 60;
			case FIRE_CLOSE -> 55;
			case FIRE_GUN -> 50;
			case CHAFF -> 45;
			case DEFEND -> 40;
			case TURN, SPEED, CLIMB, DIVE, FACE, SEPARATE -> 30;
			case ENGAGE -> 20;
			case WAIT -> 10;
			default -> 0;
		};
	}

	private DsIntent tickCursor(DsWorldView view, int chain, DsGraphNode fallback) {
		Map<Integer, DsGraphNode> byId = index();
		int startId = DsGraphCursor.nodeOf(view.shipId, chain);
		DsGraphNode cur = byId.get(startId);
		if (cur == null) {
			cur = fallback;
		}
		int guard = 0;
		java.util.HashSet<Integer> seen = new java.util.HashSet<>();
		while (cur != null && guard++ < MAX_NODES + 8) {
			if (!seen.add(cur.id)) {
				DsGraphCursor.setNode(view.shipId, chain, cur.id);
				return DsIntent.hold();
			}
			DsNodeKind kind = cur.kind == null ? DsNodeKind.HOLD : cur.kind;
			if (!view.inbound && inboundBreak(kind)) {
				DsGraphCursor.setNode(view.shipId, chain, -1);
				return tickFrom(view, byId, chainRoot(byId, chain), chain);
			}
			if (kind == DsNodeKind.TURN_CRANK || (kind == DsNodeKind.FACE && cur.next < 0)) {
				DsGraphCursor.setNode(view.shipId, chain, -1);
				return actionOf(cur, view);
			}
			if (attackResume(kind)) {
				DsGraphCursor.setNode(view.shipId, chain, -1);
				return tickFrom(view, byId, cur, chain);
			}
			if (kind == DsNodeKind.START || kind.tune() || kind == DsNodeKind.GOTO
					|| kind == DsNodeKind.CFG_WEPCLASS || kind == DsNodeKind.NOTE
					|| kind == DsNodeKind.TAIL_GUN) {
				cur = advance(view.shipId, chain, byId, cur.next);
				continue;
			}
			if (kind == DsNodeKind.SET_VAR) {
				DsVarStore.set(view.shipId, cur.arg0, cur.num(view));
				cur = advance(view.shipId, chain, byId, cur.next);
				continue;
			}
			if (kind == DsNodeKind.WAIT || kind == DsNodeKind.COOLDOWN) {
				float sec = argOr(cur.num(view), kind == DsNodeKind.WAIT ? 3.0f : 12.0f);
				int ticks = Math.max(1, Math.round(sec * 20.0f));
				if (DsGraphCursor.waiting(view.shipId, chain, cur.id, view.gameTime, ticks)) {
					DsGraphCursor.setNode(view.shipId, chain, cur.id);
					return new DsIntent(DsIntentKind.WAIT, view.suggestedTarget);
				}
				cur = advance(view.shipId, chain, byId, cur.next);
				continue;
			}
			if (kind.branch()) {
				boolean ok;
				if (kind == DsNodeKind.IF_TARGET) {
					ok = view.suggestedTarget != 0L;
				} else if (kind == DsNodeKind.IF_RACK) {
					ok = view.rackSlots > 0;
				} else if (kind == DsNodeKind.IF_ORD) {
					ok = view.ordinanceSlots > 0;
				} else if (kind == DsNodeKind.IF_AMMO) {
					ok = view.ammo;
				} else if (kind == DsNodeKind.IF_INBOUND) {
					ok = view.inbound;
				} else if (kind == DsNodeKind.IF_FC_LOCK) {
					ok = view.fcLock;
				} else if (kind == DsNodeKind.IF_AGM_LOCK) {
					ok = DsAgmLock.held(view.shipId);
				} else if (kind == DsNodeKind.IF_GUN) {
					ok = inRange(view, 0.0, 100.0);
				} else if (kind == DsNodeKind.IF_NEAR) {
					ok = inRange(view, 0.0, 300.0) && view.rangeToTarget < 300.0;
				} else if (kind == DsNodeKind.IF_CLOSE) {
					ok = inRange(view, 300.0, 400.0);
				} else if (kind == DsNodeKind.IF) {
					ok = cur.ifOk(view);
				} else {
					ok = senseOk(kind, cur, view);
				}
				int dest = ok ? cur.next : cur.alt;
				if (dest < 0 || !byId.containsKey(dest)) {
					DsGraphCursor.setNode(view.shipId, chain, cur.id);
					return DsIntent.hold();
				}
				cur = advance(view.shipId, chain, byId, dest);
				continue;
			}
			if (cur.next < 0 || !byId.containsKey(cur.next)) {
				DsGraphCursor.setNode(view.shipId, chain, cur.id);
				return actionOf(cur, view);
			}
			int hold = actionHoldTicks(kind, cur, view);
			if (hold > 0 && DsGraphCursor.waiting(view.shipId, chain, cur.id, view.gameTime, hold)) {
				DsGraphCursor.setNode(view.shipId, chain, cur.id);
				return actionOf(cur, view);
			}
			cur = advance(view.shipId, chain, byId, cur.next);
			continue;
		}
		return DsIntent.hold();
	}

	private static DsGraphNode advance(long shipId, int chain, Map<Integer, DsGraphNode> byId, int next) {
		DsGraphCursor.setNode(shipId, chain, next);
		return byId.get(next);
	}

	private static DsIntent actionOf(DsGraphNode cur, DsWorldView view) {
		DsNodeKind kind = cur.kind == null ? DsNodeKind.HOLD : cur.kind;
		if (kind == DsNodeKind.ENGAGE) {
			return DsIntent.engage(view.suggestedTarget);
		}
		if (kind == DsNodeKind.DEFEND) {
			return DsIntent.defend();
		}
		if (kind == DsNodeKind.RTB) {
			return new DsIntent(DsIntentKind.RTB, 0L, 0, argOr(cur.num(view), 5.0f));
		}
		if (kind == DsNodeKind.TURN_LEFT) {
			return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, -1, argOr(cur.num(view), 90.0f));
		}
		if (kind == DsNodeKind.TURN_RIGHT) {
			return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, 1, argOr(cur.num(view), 45.0f));
		}
		if (kind == DsNodeKind.TURN_BEAM) {
			return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, 2, argOr(cur.num(view), 90.0f));
		}
		if (kind == DsNodeKind.TURN_CRANK) {
			return new DsIntent(DsIntentKind.TURN, view.suggestedTarget, 3, argOr(cur.num(view), 45.0f));
		}
		if (kind == DsNodeKind.SPEED_DOWN) {
			return new DsIntent(DsIntentKind.SPEED, view.suggestedTarget, 0, cur.accel(view));
		}
		if (kind == DsNodeKind.SPEED_UP) {
			return new DsIntent(DsIntentKind.SPEED, view.suggestedTarget, 1, cur.accel(view));
		}
		if (kind == DsNodeKind.CLIMB) {
			return new DsIntent(DsIntentKind.CLIMB, view.suggestedTarget, 0, cur.num(view));
		}
		if (kind == DsNodeKind.DIVE) {
			return new DsIntent(DsIntentKind.DIVE, view.suggestedTarget, 0, cur.num(view));
		}
		if (kind == DsNodeKind.CLIMB_BY) {
			return new DsIntent(DsIntentKind.CLIMB, view.suggestedTarget, minAgl(cur),
					argOr(cur.num(view), 20.0f), climbDurTicks(cur));
		}
		if (kind == DsNodeKind.DIVE_BY) {
			return new DsIntent(DsIntentKind.DIVE, view.suggestedTarget, minAgl(cur),
					argOr(cur.num(view), 20.0f), climbDurTicks(cur));
		}
		if (kind == DsNodeKind.FACE) {
			return new DsIntent(DsIntentKind.FACE, view.suggestedTarget);
		}
		if (kind == DsNodeKind.SEPARATE) {
			return new DsIntent(DsIntentKind.SEPARATE, view.suggestedTarget);
		}
		if (kind == DsNodeKind.FIRE_CLOSE) {
			return new DsIntent(DsIntentKind.FIRE_CLOSE, view.suggestedTarget, cur.intervalTicks(view, 10),
					argOr(cur.num(view), 5.0f));
		}
		if (kind == DsNodeKind.FIRE_FAR) {
			return new DsIntent(DsIntentKind.FIRE_FAR, view.suggestedTarget, cur.intervalTicks(view, 10),
					argOr(cur.num(view), 1.0f));
		}
		if (kind == DsNodeKind.FIRE_GUN) {
			return new DsIntent(DsIntentKind.FIRE_GUN, view.suggestedTarget, cur.intervalTicks(view, 10), 0.0f);
		}
		if (kind == DsNodeKind.CHAFF) {
			return new DsIntent(DsIntentKind.CHAFF, 0L);
		}
		return DsIntent.hold();
	}

	public static DsGraphProgram maneuver39Chain() {
		List<DsGraphNode> n = new ArrayList<>();
		n.add(new DsGraphNode(0, DsNodeKind.START, 8, 40, 1, -1));
		n.add(new DsGraphNode(1, DsNodeKind.IF_INBOUND, 140, 32, 5, 2));
		n.add(new DsGraphNode(2, DsNodeKind.IF_FC_LOCK, 140, 120, 3, 13));
		DsGraphNode crank = new DsGraphNode(3, DsNodeKind.TURN_CRANK, 360, 112, -1, -1);
		crank.argVal = 45.0f;
		n.add(crank);
		n.add(new DsGraphNode(5, DsNodeKind.CHAFF, 360, 24, 6, -1));
		DsGraphNode beam = new DsGraphNode(6, DsNodeKind.TURN_BEAM, 540, 24, 7, -1);
		beam.argVal = 90.0f;
		n.add(beam);
		DsGraphNode dive = new DsGraphNode(7, DsNodeKind.DIVE_BY, 740, 16, 9, -1);
		dive.argVal = 20.0f;
		dive.arg0 = 20;
		dive.arg1 = 80;
		n.add(dive);
		DsGraphNode climb = new DsGraphNode(9, DsNodeKind.CLIMB_BY, 960, 16, 11, -1);
		climb.argVal = 20.0f;
		climb.arg0 = 20;
		climb.arg1 = 80;
		n.add(climb);
		n.add(new DsGraphNode(11, DsNodeKind.GOTO, 1160, 24, 1, -1));
		n.add(new DsGraphNode(13, DsNodeKind.FACE, 360, 200, -1, -1));
		n.add(new DsGraphNode(14, DsNodeKind.NOTE, 540, 120, -1, -1));
		return new DsGraphProgram(n);
	}

	public static DsGraphProgram engageChain() {
		List<DsGraphNode> n = new ArrayList<>();
		n.add(new DsGraphNode(0, DsNodeKind.START, 8, 40, 1, -1));
		n.add(new DsGraphNode(1, DsNodeKind.IF_TARGET, 140, 32, 2, 6));
		n.add(new DsGraphNode(2, DsNodeKind.IF_RANGE_GT, 320, 32, 3, 4, 0, 0, 400.0f));
		DsGraphNode far = new DsGraphNode(3, DsNodeKind.FIRE_FAR, 520, 24, -1, -1);
		far.argVal = 1.0f;
		far.arg1 = 10;
		n.add(far);
		n.add(new DsGraphNode(4, DsNodeKind.IF_RANGE_LT, 320, 120, 5, 7, 0, 0, 100.0f));
		DsGraphNode gun = new DsGraphNode(5, DsNodeKind.FIRE_GUN, 520, 112, -1, -1);
		gun.arg1 = 10;
		n.add(gun);
		n.add(new DsGraphNode(6, DsNodeKind.HOLD, 140, 140, -1, -1));
		DsGraphNode close = new DsGraphNode(7, DsNodeKind.FIRE_CLOSE, 520, 200, -1, -1);
		close.argVal = 1.0f;
		close.arg1 = 10;
		n.add(close);
		return new DsGraphProgram(n);
	}

	public static DsGraphProgram agmStrikeChain() {
		List<DsGraphNode> n = new ArrayList<>();
		n.add(new DsGraphNode(0, DsNodeKind.START, 8, 40, 20, -1));
		n.add(knob(20, DsNodeKind.CFG_YAW_RATE, 140, 40, 21, 12.0f));
		n.add(knob(21, DsNodeKind.CFG_PITCH_RATE, 300, 40, 22, 4.0f));
		n.add(knob(22, DsNodeKind.CFG_SPEED, 460, 40, 1, 48.0f));
		n.add(knob(1, DsNodeKind.CFG_LOCK_CONE, 640, 40, 2, 45.0f));
		n.add(knob(2, DsNodeKind.CFG_LOCK_SEC, 820, 40, 3, 1.5f));
		n.add(knob(3, DsNodeKind.CFG_TRACK_CONE, 1000, 40, 4, 75.0f));
		n.add(knob(4, DsNodeKind.CFG_WEPKIND, 1180, 40, 5, 8.0f));
		n.add(new DsGraphNode(5, DsNodeKind.IF_TARGET, 860, 32, 6, -1));
		n.add(new DsGraphNode(6, DsNodeKind.IF_AGM_LOCK, 1040, 32, 7, 12));
		n.add(new DsGraphNode(12, DsNodeKind.IF_RANGE_GT, 1220, 32, 8, 11, 0, 0, 750.0f));
		DsGraphNode fire = new DsGraphNode(7, DsNodeKind.FIRE_FAR, 1400, 24, -1, -1, 0, 20, 1.0f);
		n.add(fire);
		n.add(new DsGraphNode(8, DsNodeKind.FACE, 1220, 120, -1, -1));
		n.add(new DsGraphNode(11, DsNodeKind.SEPARATE, 1040, 120, -1, -1));
		n.add(new DsGraphNode(9, DsNodeKind.NOTE, 680, 120, -1, -1));
		return new DsGraphProgram(n);
	}

	public static DsGraphProgram torpedoStrikeChain() {
		List<DsGraphNode> n = new ArrayList<>();
		n.add(new DsGraphNode(0, DsNodeKind.START, 8, 40, 1, -1));
		n.add(knob(1, DsNodeKind.CFG_YAW_RATE, 140, 40, 2, 8.0f));
		n.add(knob(2, DsNodeKind.CFG_PITCH_RATE, 320, 40, 3, 6.0f));
		n.add(knob(3, DsNodeKind.CFG_SPEED, 500, 40, 12, 32.0f));
		n.add(knob(12, DsNodeKind.CFG_WEPKIND, 680, 40, 4, 2.0f));
		n.add(new DsGraphNode(4, DsNodeKind.IF_TARGET, 680, 32, 5, -1));
		n.add(new DsGraphNode(5, DsNodeKind.IF_RANGE_GT, 860, 32, 8, 6, 0, 0, 75.0f));
		n.add(new DsGraphNode(6, DsNodeKind.IF_RANGE_LT, 1040, 32, 11, 13, 0, 0, 20.0f));
		n.add(new DsGraphNode(13, DsNodeKind.IF_ALT_GT, 1220, 32, 14, 7, 0, 0, 18.0f));
		n.add(new DsGraphNode(14, DsNodeKind.DIVE, 1400, 120, -1, -1, 0, 0, 12.0f));
		n.add(new DsGraphNode(7, DsNodeKind.IF_NOSE, 1220, 120, 9, 8, 0, 0, 25.0f));
		n.add(new DsGraphNode(8, DsNodeKind.FACE, 860, 200, -1, -1));
		DsGraphNode fire = new DsGraphNode(9, DsNodeKind.FIRE_CLOSE, 1580, 24, -1, -1, 0, 20, 1.0f);
		n.add(fire);
		n.add(new DsGraphNode(11, DsNodeKind.SEPARATE, 1040, 200, -1, -1));
		return new DsGraphProgram(n);
	}

	public static DsGraphProgram tailGunChain() {
		List<DsGraphNode> n = new ArrayList<>();
		DsGraphNode note = new DsGraphNode(0, DsNodeKind.NOTE, 8, 40, 1, -1);
		note.arg0 = 2;
		n.add(note);
		n.add(new DsGraphNode(1, DsNodeKind.TAIL_GUN, 220, 40, -1, -1, 60, 100, 200.0f));
		return new DsGraphProgram(n);
	}

	/** 积木群「机炮格斗」：可整段插入。 */
	public static DsGraphProgram gunDogfightChain() {
		List<DsGraphNode> n = new ArrayList<>();
		DsGraphNode note = new DsGraphNode(0, DsNodeKind.NOTE, 8, 200, -1, -1);
		note.arg0 = 3;
		n.add(note);
		n.add(new DsGraphNode(1, DsNodeKind.START, 8, 40, 2, -1));
		n.add(new DsGraphNode(2, DsNodeKind.IF_INBOUND, 160, 32, 3, 6));
		n.add(new DsGraphNode(3, DsNodeKind.CHAFF, 340, 24, 4, -1));
		DsGraphNode beam = new DsGraphNode(4, DsNodeKind.TURN_BEAM, 520, 24, 5, -1);
		beam.argVal = 90.0f;
		n.add(beam);
		n.add(new DsGraphNode(5, DsNodeKind.GOTO, 700, 24, 2, -1));
		n.add(new DsGraphNode(6, DsNodeKind.IF_RANGE_GT, 160, 120, 7, 8, 0, 0, 180.0f));
		n.add(new DsGraphNode(7, DsNodeKind.FACE, 360, 112, -1, -1));
		n.add(new DsGraphNode(8, DsNodeKind.IF_RANGE_LT, 160, 208, 9, 10, 0, 0, 25.0f));
		n.add(new DsGraphNode(9, DsNodeKind.SEPARATE, 360, 200, -1, -1));
		n.add(new DsGraphNode(10, DsNodeKind.IF_NOSE, 160, 296, 11, 12, 0, 0, 85.0f));
		n.add(new DsGraphNode(11, DsNodeKind.FIRE_GUN, 360, 288, -1, -1));
		n.add(new DsGraphNode(12, DsNodeKind.FACE, 360, 368, -1, -1));
		return new DsGraphProgram(n);
	}

	/** 积木群「红外格斗」：机炮格斗 + FOX-2。 */
	public static DsGraphProgram fox2DogfightChain() {
		List<DsGraphNode> n = new ArrayList<>();
		DsGraphNode note = new DsGraphNode(0, DsNodeKind.NOTE, 8, 200, -1, -1);
		note.arg0 = 4;
		n.add(note);
		n.add(new DsGraphNode(1, DsNodeKind.START, 8, 40, 2, -1));
		n.add(new DsGraphNode(2, DsNodeKind.IF_INBOUND, 160, 32, 3, 6));
		n.add(new DsGraphNode(3, DsNodeKind.CHAFF, 340, 24, 4, -1));
		DsGraphNode beam = new DsGraphNode(4, DsNodeKind.TURN_BEAM, 520, 24, 5, -1);
		beam.argVal = 90.0f;
		n.add(beam);
		n.add(new DsGraphNode(5, DsNodeKind.GOTO, 700, 24, 2, -1));
		n.add(new DsGraphNode(6, DsNodeKind.IF_RANGE_GT, 160, 120, 7, 8, 0, 0, 800.0f));
		n.add(new DsGraphNode(7, DsNodeKind.FACE, 360, 112, -1, -1));
		n.add(new DsGraphNode(8, DsNodeKind.IF_RANGE_LT, 160, 208, 9, 18, 0, 0, 85.0f));
		n.add(new DsGraphNode(9, DsNodeKind.SEPARATE, 360, 200, -1, -1));
		n.add(new DsGraphNode(18, DsNodeKind.IF_RANGE_LT, 160, 296, 14, 10, 0, 0, 450.0f));
		n.add(new DsGraphNode(14, DsNodeKind.IF_NOSE, 160, 384, 15, 17, 0, 0, 85.0f));
		n.add(new DsGraphNode(15, DsNodeKind.FIRE_GUN, 540, 376, -1, -1));
		n.add(new DsGraphNode(10, DsNodeKind.IF_NOSE, 160, 472, 12, 17, 0, 0, 95.0f));
		DsGraphNode fox = new DsGraphNode(12, DsNodeKind.FIRE_CLOSE, 540, 464, -1, -1, 0, 40, 1.0f);
		n.add(fox);
		n.add(new DsGraphNode(17, DsNodeKind.FACE, 540, 552, -1, -1));
		return new DsGraphProgram(n);
	}

	/** 积木群「远距格斗」：远距弹 + FOX-2 + 机炮。 */
	public static DsGraphProgram bvrMixChain() {
		List<DsGraphNode> n = new ArrayList<>();
		DsGraphNode note = new DsGraphNode(0, DsNodeKind.NOTE, 8, 200, -1, -1);
		note.arg0 = 5;
		n.add(note);
		n.add(new DsGraphNode(1, DsNodeKind.START, 8, 40, 2, -1));
		n.add(new DsGraphNode(2, DsNodeKind.IF_INBOUND, 160, 32, 3, 6));
		n.add(new DsGraphNode(3, DsNodeKind.CHAFF, 340, 24, 4, -1));
		DsGraphNode beam = new DsGraphNode(4, DsNodeKind.TURN_BEAM, 520, 24, 5, -1);
		beam.argVal = 90.0f;
		n.add(beam);
		n.add(new DsGraphNode(5, DsNodeKind.GOTO, 700, 24, 2, -1));
		n.add(new DsGraphNode(6, DsNodeKind.IF_RANGE_GT, 160, 120, 7, 8, 0, 0, 2200.0f));
		n.add(new DsGraphNode(7, DsNodeKind.FACE, 360, 112, -1, -1));
		n.add(new DsGraphNode(8, DsNodeKind.IF_RANGE_LT, 160, 208, 9, 18, 0, 0, 85.0f));
		n.add(new DsGraphNode(9, DsNodeKind.SEPARATE, 360, 200, -1, -1));
		n.add(new DsGraphNode(18, DsNodeKind.IF_RANGE_LT, 160, 296, 14, 20, 0, 0, 450.0f));
		n.add(new DsGraphNode(14, DsNodeKind.IF_NOSE, 160, 384, 15, 17, 0, 0, 85.0f));
		n.add(new DsGraphNode(15, DsNodeKind.FIRE_GUN, 540, 376, -1, -1));
		n.add(new DsGraphNode(20, DsNodeKind.IF_RANGE_LT, 160, 472, 10, 21, 0, 0, 800.0f));
		n.add(new DsGraphNode(10, DsNodeKind.IF_NOSE, 160, 560, 12, 17, 0, 0, 95.0f));
		DsGraphNode fox = new DsGraphNode(12, DsNodeKind.FIRE_CLOSE, 540, 552, -1, -1, 0, 40, 1.0f);
		n.add(fox);
		n.add(new DsGraphNode(21, DsNodeKind.IF_NOSE, 160, 648, 22, 17, 0, 0, 95.0f));
		DsGraphNode far = new DsGraphNode(22, DsNodeKind.FIRE_FAR, 540, 640, -1, -1, 0, 40, 1.0f);
		n.add(far);
		n.add(new DsGraphNode(17, DsNodeKind.FACE, 540, 736, -1, -1));
		return new DsGraphProgram(n);
	}

	/** 积木群「直升机机枪」：悬停对正射击，可整段插入。 */
	public static DsGraphProgram heliGunChain() {
		List<DsGraphNode> n = new ArrayList<>();
		DsGraphNode note = new DsGraphNode(0, DsNodeKind.NOTE, 8, 200, -1, -1);
		note.arg0 = 6;
		n.add(note);
		n.add(new DsGraphNode(1, DsNodeKind.START, 8, 40, 2, -1));
		n.add(new DsGraphNode(2, DsNodeKind.IF_INBOUND, 160, 32, 3, 6));
		n.add(new DsGraphNode(3, DsNodeKind.CHAFF, 340, 24, 4, -1));
		DsGraphNode beam = new DsGraphNode(4, DsNodeKind.TURN_BEAM, 520, 24, 5, -1);
		beam.argVal = 90.0f;
		n.add(beam);
		n.add(new DsGraphNode(5, DsNodeKind.GOTO, 700, 24, 2, -1));
		n.add(new DsGraphNode(6, DsNodeKind.FIRE_GUN, 160, 120, -1, -1));
		return new DsGraphProgram(n);
	}

	/** 积木群「直升机AGM」：悬停远距激光弹，可整段插入。 */
	public static DsGraphProgram heliAgmChain() {
		List<DsGraphNode> n = new ArrayList<>();
		DsGraphNode note = new DsGraphNode(0, DsNodeKind.NOTE, 8, 200, -1, -1);
		note.arg0 = 7;
		n.add(note);
		n.add(new DsGraphNode(1, DsNodeKind.START, 8, 40, 2, -1));
		n.add(new DsGraphNode(2, DsNodeKind.IF_INBOUND, 160, 32, 3, 6));
		n.add(new DsGraphNode(3, DsNodeKind.CHAFF, 340, 24, 4, -1));
		DsGraphNode beam = new DsGraphNode(4, DsNodeKind.TURN_BEAM, 520, 24, 5, -1);
		beam.argVal = 90.0f;
		n.add(beam);
		n.add(new DsGraphNode(5, DsNodeKind.GOTO, 700, 24, 2, -1));
		DsGraphNode fire = new DsGraphNode(6, DsNodeKind.FIRE_FAR, 160, 120, -1, -1, 0, 20, 2.0f);
		n.add(fire);
		return new DsGraphProgram(n);
	}

	/** 编队巡航：只定速 + 尾炮，不开投弹/AGM/39。 */
	public static DsGraphProgram raidCruise() {
		List<DsGraphNode> n = new ArrayList<>();
		DsGraphNode start = new DsGraphNode(0, DsNodeKind.START, 8, 80, 1, -1);
		start.more = new int[]{2};
		n.add(start);
		n.add(knob(1, DsNodeKind.CFG_SPEED, 160, 80, -1, 32.0f));
		DsGraphNode note = new DsGraphNode(2, DsNodeKind.NOTE, 160, 200, 3, -1);
		note.arg0 = 2;
		n.add(note);
		n.add(new DsGraphNode(3, DsNodeKind.TAIL_GUN, 380, 200, -1, -1, 60, 100, 200.0f));
		return new DsGraphProgram(n);
	}

	private static boolean inboundBreak(DsNodeKind kind) {
		return kind == DsNodeKind.CHAFF || kind == DsNodeKind.TURN_BEAM
				|| kind == DsNodeKind.DIVE_BY || kind == DsNodeKind.CLIMB_BY;
	}

	private DsGraphNode chainRoot(Map<Integer, DsGraphNode> byId, int chain) {
		DsGraphNode start = entry();
		if (start != null && start.kind == DsNodeKind.START && start.extraCount() > 0) {
			int[] roots = start.nexts();
			if (chain >= 0 && chain < roots.length) {
				DsGraphNode root = byId.get(roots[chain]);
				if (root != null) {
					return root;
				}
			}
		}
		return start;
	}

	private static int minAgl(DsGraphNode node) {
		int v = node == null ? 20 : node.arg0;
		return v < 1 ? 20 : v;
	}

	private static int climbDurTicks(DsGraphNode node) {
		if (node != null && node.arg1 > 0) {
			return Math.max(8, node.arg1);
		}
		return 80;
	}

	private static int actionHoldTicks(DsNodeKind kind, DsGraphNode node, DsWorldView view) {
		if (kind == DsNodeKind.TURN_LEFT || kind == DsNodeKind.TURN_RIGHT || kind == DsNodeKind.TURN_BEAM) {
			float deg = argOr(node.num(view), kind == DsNodeKind.TURN_RIGHT ? 45.0f : 90.0f);
			return Math.max(8, Math.round(Math.abs(deg) / 6.0f));
		}
		if (kind == DsNodeKind.CLIMB_BY || kind == DsNodeKind.DIVE_BY) {
			return climbDurTicks(node);
		}
		if (kind == DsNodeKind.CLIMB || kind == DsNodeKind.DIVE) {
			return 16;
		}
		if (kind == DsNodeKind.CHAFF) {
			return 12;
		}
		if (kind == DsNodeKind.FACE || kind == DsNodeKind.SEPARATE) {
			return 8;
		}
		if (kind == DsNodeKind.FIRE_CLOSE || kind == DsNodeKind.FIRE_FAR || kind == DsNodeKind.FIRE_GUN) {
			return 2;
		}
		return 1;
	}

	private static boolean inRange(DsWorldView view, double min, double max) {
		if (view == null || view.suggestedTarget == 0L) {
			return false;
		}
		double range = view.rangeHoriz();
		return Double.isFinite(range) && range >= min && range <= max;
	}

	private Map<Integer, DsGraphNode> index() {
		Map<Integer, DsGraphNode> byId = new HashMap<>();
		for (DsGraphNode node : nodes) {
			byId.putIfAbsent(node.id, node);
		}
		return byId;
	}

	private DsGraphNode entry() {
		for (DsGraphNode node : nodes) {
			if (node.kind == DsNodeKind.START) {
				return node;
			}
		}
		return nodes.get(0);
	}

	public void write(FriendlyByteBuf buf) {
		int n = Math.min(nodes.size(), MAX_NODES);
		buf.writeVarInt(n);
		for (int i = 0; i < n; i++) {
			writeNode(buf, nodes.get(i));
		}
	}

	public static DsGraphProgram read(FriendlyByteBuf buf) {
		int n = buf.readVarInt();
		if (n < 0 || n > MAX_NODES) {
			throw new IllegalArgumentException("ds graph");
		}
		List<DsGraphNode> nodes = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			nodes.add(readNode(buf));
		}
		return new DsGraphProgram(nodes);
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		ListTag list = new ListTag();
		int n = Math.min(nodes.size(), MAX_NODES);
		for (int i = 0; i < n; i++) {
			DsGraphNode node = nodes.get(i);
			CompoundTag e = new CompoundTag();
			e.putInt("id", node.id);
			e.putByte("k", (byte) node.kind.ordinal());
			e.putInt("x", node.x);
			e.putInt("y", node.y);
			e.putInt("n", node.next);
			e.putInt("a", node.alt);
			if (node.kind == DsNodeKind.START && node.more != null && node.more.length > 0) {
				e.putIntArray("nx", node.more);
			}
			e.putInt("a0", node.arg0);
			e.putInt("a1", node.arg1);
			e.putFloat("av", node.argVal);
			if (node.expr != null) {
				e.put("ex", DsExpr.save(node.expr));
			}
			if (node.exprR != null) {
				e.put("er", DsExpr.save(node.exprR));
			}
			node.ensureTune();
			if (node.tune != null && node.tune.length > 0) {
				e.putInt("tn", node.tune.length);
				for (int ti = 0; ti < node.tune.length; ti++) {
					e.putFloat("t" + ti, node.tune[ti]);
				}
			}
			list.add(e);
		}
		tag.put("n", list);
		return tag;
	}

	public static DsGraphProgram load(CompoundTag tag) {
		List<DsGraphNode> nodes = new ArrayList<>();
		if (tag == null || !tag.contains("n")) {
			return new DsGraphProgram(nodes);
		}
		ListTag list = tag.getList("n", 10);
		int n = Math.min(list.size(), MAX_NODES);
		for (int i = 0; i < n; i++) {
			CompoundTag e = list.getCompound(i);
			DsGraphNode loaded = new DsGraphNode(
					e.getInt("id"),
					DsNodeKind.byOrdinal(e.getByte("k")),
					clampCoord(e.getInt("x")),
					clampCoord(e.getInt("y")),
					e.getInt("n"),
					e.getInt("a"),
					e.getInt("a0"),
					e.getInt("a1"),
					e.contains("av") ? e.getFloat("av") : 0.0f,
					readTune(e));
			if (e.contains("ex")) {
				loaded.expr = DsExpr.load(e.getCompound("ex"));
			}
			if (e.contains("er")) {
				loaded.exprR = DsExpr.load(e.getCompound("er"));
			}
			if (e.contains("nx")) {
				loaded.more = e.getIntArray("nx");
			}
			loaded.ensureTune();
			nodes.add(loaded);
		}
		return new DsGraphProgram(nodes);
	}

	private static void writeNode(FriendlyByteBuf buf, DsGraphNode node) {
		buf.writeInt(node.id);
		buf.writeByte(node.kind.ordinal());
		buf.writeInt(clampCoord(node.x));
		buf.writeInt(clampCoord(node.y));
		buf.writeInt(node.next);
		buf.writeInt(node.alt);
		buf.writeInt(node.arg0);
		buf.writeInt(node.arg1);
		buf.writeFloat(node.argVal);
		node.ensureTune();
		int tn = node.tune == null ? 0 : Math.min(node.tune.length, DsTuneSheet.MAX);
		buf.writeByte(tn);
		for (int i = 0; i < tn; i++) {
			buf.writeFloat(node.tune[i]);
		}
		DsExpr.write(buf, node.expr);
		DsExpr.write(buf, node.exprR);
		int[] extra = node.kind == DsNodeKind.START && node.more != null ? node.more : null;
		int en = extra == null ? 0 : Math.min(extra.length, DsGraphNode.MAX_FAN - 1);
		buf.writeByte(en);
		for (int i = 0; i < en; i++) {
			buf.writeInt(extra[i]);
		}
	}

	private static DsGraphNode readNode(FriendlyByteBuf buf) {
		DsGraphNode node = new DsGraphNode(
				buf.readInt(),
				DsNodeKind.byOrdinal(buf.readByte()),
				clampCoord(buf.readInt()),
				clampCoord(buf.readInt()),
				buf.readInt(),
				buf.readInt(),
				buf.readInt(),
				buf.readInt(),
				buf.readFloat(),
				readTune(buf));
		node.ensureTune();
		node.expr = DsExpr.read(buf);
		node.exprR = DsExpr.read(buf);
		int en = buf.readUnsignedByte();
		if (en > 0 && en < DsGraphNode.MAX_FAN) {
			node.more = new int[en];
			for (int i = 0; i < en; i++) {
				node.more[i] = buf.readInt();
			}
		}
		return node;
	}

	private static float[] readTune(FriendlyByteBuf buf) {
		int n = buf.readUnsignedByte();
		if (n <= 0 || n > DsTuneSheet.MAX) {
			return null;
		}
		float[] t = new float[n];
		for (int i = 0; i < n; i++) {
			t[i] = buf.readFloat();
		}
		return t;
	}

	private static float[] readTune(CompoundTag e) {
		int n = e.getInt("tn");
		if (n <= 0 || n > DsTuneSheet.MAX) {
			return null;
		}
		float[] t = new float[n];
		for (int i = 0; i < n; i++) {
			t[i] = e.getFloat("t" + i);
		}
		return t;
	}

	private static int clampCoord(int v) {
		if (v < -40) {
			return -40;
		}
		if (v > 8000) {
			return 8000;
		}
		return v;
	}
}
