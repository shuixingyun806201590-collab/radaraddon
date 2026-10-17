package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.LaserPodRackScan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Plain-Chinese readout of the 2D BVR graph for the console. Top-level so the
 * Screen never grows an inner type (Forge ModuleClassLoader CNF).
 */
public final class DsGraphReadout {
	private DsGraphReadout() {
	}

	public static String statusLine(List<DsGraphNode> nodes, List<DsWeaponBrief> weapons) {
		return "最大速度 " + speedText(nodes) + "  弹药 " + ammoText(nodes, weapons) + "  武器 " + weaponKind(nodes, weapons);
	}

	public static String spineJoined(List<DsGraphNode> nodes) {
		List<String> lines = spine(nodes);
		if (lines.isEmpty()) {
			return "空图";
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < lines.size(); i++) {
			if (i > 0) {
				sb.append(" · ");
			}
			sb.append(lines.get(i));
		}
		return sb.toString();
	}

	public static List<String> spine(List<DsGraphNode> nodes) {
		List<String> out = new ArrayList<>();
		if (nodes == null || nodes.isEmpty()) {
			return out;
		}
		Map<Integer, DsGraphNode> byId = index(nodes);
		DsGraphProgram shown = new DsGraphProgram(nodes);
		boolean pgm = DsGraphProgram.looksLikePgm(shown);
		boolean bomber = pgm || DsGraphProgram.looksLikeBomber(shown);
		DsGraphNode start = startOf(nodes);
		if (start == null) {
			return out;
		}
		int[] roots = start.nexts();
		if (roots.length == 0) {
			return out;
		}
		Set<Integer> seen = new HashSet<>();
		for (int r = 0; r < roots.length; r++) {
			int cur = roots[r];
			int guard = 0;
			while (cur >= 0 && guard++ < DsGraphProgram.MAX_NODES) {
				if (!seen.add(cur)) {
					break;
				}
				DsGraphNode node = byId.get(cur);
				if (node == null || node.kind == null) {
					break;
				}
				if (node.kind.tune() || node.kind == DsNodeKind.NOTE) {
					cur = node.next;
					continue;
				}
				if (node.kind.branch()) {
					out.add(branchLine(node, byId, bomber, pgm));
					cur = node.next;
					continue;
				}
				out.add(actionName(node, bomber, pgm));
				cur = node.next;
			}
		}
		return out;
	}

	public static String speedText(List<DsGraphNode> nodes) {
		float speed = maxSpeed(nodes);
		if (!(speed > 0.0f) || !Float.isFinite(speed)) {
			return "—";
		}
		if (Math.abs(speed - Math.round(speed)) < 0.05f) {
			return String.valueOf(Math.round(speed));
		}
		return String.format("%.1f", speed);
	}

	public static float maxSpeed(List<DsGraphNode> nodes) {
		float flight = Float.NaN;
		float air = Float.NaN;
		float loadout = Float.NaN;
		float speed = Float.NaN;
		if (nodes != null) {
			for (DsGraphNode node : nodes) {
				if (node == null) {
					continue;
				}
				node.ensureTune();
				if (node.kind == DsNodeKind.CFG_FLIGHT && node.tune != null && node.tune.length > 9) {
					flight = node.tune[9];
				}
				if (node.kind == DsNodeKind.CFG_AIR && node.tune != null && node.tune.length > 0) {
					air = node.tune[0];
				}
				if (node.kind == DsNodeKind.CFG_LOADOUT && node.tune != null && node.tune.length > 0) {
					loadout = node.tune[0];
				}
				if (node.kind == DsNodeKind.CFG_SPEED && node.tune != null && node.tune.length > 0) {
					speed = node.tune[0];
				}
			}
		}
		if (Float.isFinite(speed) && speed > 0.0f) {
			return speed;
		}
		if (Float.isFinite(loadout) && loadout > 0.0f) {
			return loadout;
		}
		if (Float.isFinite(flight) && flight > 0.0f) {
			return flight;
		}
		if (Float.isFinite(air) && air > 0.0f) {
			return air;
		}
		return 0.0f;
	}

	public static String ammoText(List<DsGraphNode> nodes, List<DsWeaponBrief> weapons) {
		if (nodes != null) {
			for (DsGraphNode node : nodes) {
				if (node != null && node.kind == DsNodeKind.CFG_AMMO) {
					node.ensureTune();
					if (node.tune != null && node.tune.length > 0) {
						return Integer.toString(Math.round(node.tune[0]));
					}
				}
				if (node != null && node.kind == DsNodeKind.CFG_LOADOUT) {
					node.ensureTune();
					if (node.tune != null && node.tune.length > 2) {
						return Integer.toString(Math.round(node.tune[2]));
					}
				}
			}
		}
		return ammoText(weapons);
	}

	public static String ammoText(List<DsWeaponBrief> weapons) {
		if (weapons == null || weapons.isEmpty()) {
			return "无挂架";
		}
		int loaded = 0;
		for (DsWeaponBrief brief : weapons) {
			if (brief != null && brief.loaded) {
				loaded++;
			}
		}
		return loaded + "/" + weapons.size();
	}

	public static String weaponKind(List<DsGraphNode> nodes, List<DsWeaponBrief> weapons) {
		if (nodes != null) {
			for (DsGraphNode node : nodes) {
				if (node != null && node.kind == DsNodeKind.CFG_WEPKIND) {
					node.ensureTune();
					int w = node.arg0;
					if (node.tune != null && node.tune.length > 0) {
						w = Math.round(node.tune[0]);
					}
					return DsTuneSheet.weaponLabel(w);
				}
				if (node != null && node.kind == DsNodeKind.CFG_LOADOUT && node.tune != null && node.tune.length > 1) {
					return DsTuneSheet.weaponLabel(Math.round(node.tune[1]));
				}
				if (node != null && node.kind == DsNodeKind.CFG_WEAPON) {
					String label = DsTuneSheet.weaponLabel(node.arg0);
					if (label != null && !label.isEmpty() && !"关".equals(label)) {
						return label;
					}
				}
			}
		}
		if (weapons != null) {
			for (DsWeaponBrief brief : weapons) {
				if (brief == null) {
					continue;
				}
				if (brief.kind == LaserPodRackScan.KIND_LITTLE_BOMB) {
					return "小航弹";
				}
				String label = brief.label();
				if (label != null && !label.isEmpty()) {
					int sp = label.lastIndexOf(' ');
					return sp >= 0 ? label.substring(sp + 1) : label;
				}
			}
		}
		return "—";
	}

	private static String branchLine(DsGraphNode node, Map<Integer, DsGraphNode> byId, boolean bomber, boolean pgm) {
		String yes = destName(node.next, byId, bomber, pgm);
		String no = destName(node.alt, byId, bomber, pgm);
		if (bomber && node.kind == DsNodeKind.IF_RANGE_GT) {
			int r = Math.max(1, Math.round(node.argVal));
			if ("偏航回转".equals(yes)) {
				yes = r + "m偏航回转进场";
			}
			return "水平距敌>" + r + " 是→" + yes + "  否→" + no;
		}
		return node.face() + " 是→" + yes + "  否→" + no;
	}

	private static String destName(int id, Map<Integer, DsGraphNode> byId, boolean bomber, boolean pgm) {
		if (id < 0) {
			return "停";
		}
		DsGraphNode node = byId.get(id);
		if (node == null || node.kind == null) {
			return "停";
		}
		if (node.kind.tune() || node.kind == DsNodeKind.NOTE) {
			return destName(node.next, byId, bomber, pgm);
		}
		if (node.kind.branch()) {
			String face = node.face();
			return face.startsWith("如果") ? face.substring(2) : face;
		}
		return actionName(node, bomber, pgm);
	}

	private static String actionName(DsGraphNode node, boolean bomber, boolean pgm) {
		if (node == null) {
			return "停";
		}
		if (bomber) {
			if (node.kind == DsNodeKind.FACE) {
				return "偏航回转";
			}
			if (node.kind == DsNodeKind.SEPARATE) {
				return "离开";
			}
			if (node.kind == DsNodeKind.CLIMB) {
				int h = Math.max(1, Math.round(node.argVal > 0.0f ? node.argVal : 80.0f));
				return pgm ? "爬到高度" + h : "爬到目标+" + h;
			}
			if (node.kind == DsNodeKind.SPEED_UP) {
				return "平飞";
			}
			if (node.kind == DsNodeKind.FIRE_CLOSE) {
				int n = Math.max(1, Math.round(node.argVal));
				float gap = node.arg1 > 0 ? node.arg1 / 20.0f : 0.5f;
				String gapTxt = Math.abs(gap - 0.5f) < 0.02f ? "0.5" : String.format("%.1f", gap);
				return pgm
						? "GPS投放JDAM-2 " + n + "×" + gapTxt + "s"
						: "弹道预测落点投小航弹 " + n + "×" + gapTxt + "s";
			}
		}
		if (node.kind == DsNodeKind.FIRE_CLOSE && node.argVal >= 2.0f) {
			int n = Math.round(node.argVal);
			return node.kind.label() + " " + n + "发";
		}
		return node.face();
	}

	private static DsGraphNode startOf(List<DsGraphNode> nodes) {
		for (DsGraphNode node : nodes) {
			if (node != null && node.kind == DsNodeKind.START) {
				return node;
			}
		}
		return nodes.get(0);
	}

	private static Map<Integer, DsGraphNode> index(List<DsGraphNode> nodes) {
		Map<Integer, DsGraphNode> byId = new HashMap<>();
		for (DsGraphNode node : nodes) {
			if (node != null) {
				byId.putIfAbsent(node.id, node);
			}
		}
		return byId;
	}
}
