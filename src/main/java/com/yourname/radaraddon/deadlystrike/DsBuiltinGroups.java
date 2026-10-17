package com.yourname.radaraddon.deadlystrike;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 模组内置积木群。jar 资源优先，解析失败退回 Java 工厂。顶层类。
 */
public final class DsBuiltinGroups {

	public static final String MANEUVER39 = "39机动防御";
	public static final String BOMB39 = "39投弹";
	public static final String AGM = "AGM攻击";
	public static final String TORPEDO = "鱼雷攻击";
	public static final String TAIL = "尾炮防御";
	public static final String GUN = "机炮格斗";
	public static final String FOX2 = "红外格斗";
	public static final String BVR = "远距格斗";
	public static final String HELI_GUN = "直升机机枪";
	public static final String HELI_AGM = "直升机AGM";
	public static final String ENGAGE = "交战";
	public static final String RES_MANEUVER39 = "39_maneuver.json";
	public static final String RES_BOMB39 = "39_bomb.json";
	public static final String RES_ENGAGE = "engage.json";

	private DsBuiltinGroups() {
	}

	public static List<DsLibraryEntry> all() {
		List<DsLibraryEntry> out = new ArrayList<>();
		out.add(entry(BOMB39, bomb39()));
		out.add(entry(AGM, agmStrike()));
		out.add(entry(TORPEDO, torpedoStrike()));
		out.add(entry(TAIL, tailGun()));
		out.add(entry(GUN, gunDogfight()));
		out.add(entry(FOX2, fox2Dogfight()));
		out.add(entry(BVR, bvrMix()));
		out.add(entry(HELI_GUN, heliGun()));
		out.add(entry(HELI_AGM, heliAgm()));
		out.add(entry(ENGAGE, engage()));
		return out;
	}

	public static boolean builtinName(String name) {
		if (name == null || name.isBlank()) {
			return false;
		}
		return MANEUVER39.equals(name) || BOMB39.equals(name) || AGM.equals(name) || TORPEDO.equals(name)
				|| TAIL.equals(name) || GUN.equals(name) || FOX2.equals(name) || BVR.equals(name)
				|| HELI_GUN.equals(name) || HELI_AGM.equals(name) || ENGAGE.equals(name);
	}

	public static DsGraphProgram program(String name) {
		if (BOMB39.equals(name)) {
			return bomb39();
		}
		if (MANEUVER39.equals(name)) {
			return maneuver39();
		}
		if (AGM.equals(name)) {
			return agmStrike();
		}
		if (TORPEDO.equals(name)) {
			return torpedoStrike();
		}
		if (TAIL.equals(name)) {
			return tailGun();
		}
		if (GUN.equals(name)) {
			return gunDogfight();
		}
		if (FOX2.equals(name)) {
			return fox2Dogfight();
		}
		if (BVR.equals(name)) {
			return bvrMix();
		}
		if (HELI_GUN.equals(name)) {
			return heliGun();
		}
		if (HELI_AGM.equals(name)) {
			return heliAgm();
		}
		if (ENGAGE.equals(name)) {
			return engage();
		}
		return null;
	}

	public static DsGraphProgram bomb39() {
		DsGraphProgram fromRes = loadResource(RES_BOMB39);
		return fromRes != null ? fromRes : DsGraphProgram.bomber39Strike();
	}

	public static DsGraphProgram maneuver39() {
		DsGraphProgram fromRes = loadResource(RES_MANEUVER39);
		return fromRes != null ? fromRes : DsGraphProgram.maneuver39Chain();
	}

	public static DsGraphProgram engage() {
		DsGraphProgram fromRes = loadResource(RES_ENGAGE);
		return fromRes != null ? fromRes : DsGraphProgram.engageChain();
	}

	public static DsGraphProgram agmStrike() {
		return DsGraphProgram.agmStrikeChain();
	}

	public static DsGraphProgram torpedoStrike() {
		return DsGraphProgram.torpedoStrikeChain();
	}

	public static DsGraphProgram tailGun() {
		return DsGraphProgram.tailGunChain();
	}

	public static DsGraphProgram gunDogfight() {
		return DsGraphProgram.gunDogfightChain();
	}

	public static DsGraphProgram fox2Dogfight() {
		return DsGraphProgram.fox2DogfightChain();
	}

	public static DsGraphProgram bvrMix() {
		return DsGraphProgram.bvrMixChain();
	}

	public static DsGraphProgram heliGun() {
		return DsGraphProgram.heliGunChain();
	}

	public static DsGraphProgram heliAgm() {
		return DsGraphProgram.heliAgmChain();
	}

	private static DsLibraryEntry entry(String name, DsGraphProgram program) {
		DsLibraryEntry e = new DsLibraryEntry();
		e.name = name;
		e.program = program;
		e.source = DsLibraryEntry.SRC_GROUP;
		e.local = false;
		e.air = true;
		e.note = "builtin";
		e.time = 0L;
		return e;
	}

	private static DsGraphProgram loadResource(String file) {
		String path = "/assets/radaraddon/ai_groups/" + file;
		try (InputStream in = DsBuiltinGroups.class.getResourceAsStream(path)) {
			if (in == null) {
				return null;
			}
			String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			DsGraphProgram program = parse(text);
			if (program == null || program.isEmpty()) {
				return null;
			}
			return program;
		} catch (Exception ignored) {
			return null;
		}
	}

	private static DsGraphProgram parse(String text) {
		JsonObject root = JsonParser.parseString(text).getAsJsonObject();
		JsonArray arr = root.getAsJsonArray("nodes");
		if (arr == null || arr.isEmpty()) {
			return null;
		}
		List<DsGraphNode> nodes = new ArrayList<>();
		for (JsonElement el : arr) {
			if (el == null || !el.isJsonObject()) {
				continue;
			}
			JsonObject o = el.getAsJsonObject();
			DsNodeKind kind = DsNodeKind.byName(str(o, "k"));
			DsGraphNode node = new DsGraphNode(
					num(o, "id"),
					kind,
					num(o, "x"),
					num(o, "y"),
					num(o, "n", -1),
					num(o, "a", -1),
					num(o, "a0"),
					num(o, "a1"),
					flo(o, "av"));
			nodes.add(node);
		}
		return nodes.isEmpty() ? null : new DsGraphProgram(nodes);
	}

	private static String str(JsonObject o, String key) {
		return o.has(key) ? o.get(key).getAsString() : "";
	}

	private static int num(JsonObject o, String key) {
		return num(o, key, 0);
	}

	private static int num(JsonObject o, String key, int fallback) {
		return o.has(key) ? o.get(key).getAsInt() : fallback;
	}

	private static float flo(JsonObject o, String key) {
		return o.has(key) ? o.get(key).getAsFloat() : 0.0f;
	}
}
