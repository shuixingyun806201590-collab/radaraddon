package com.yourname.radaraddon.deadlystrike.v2;

import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlock;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockCodec;
import com.yourname.radaraddon.deadlystrike.v2.blocks.DsBlockProgram;
import java.util.ArrayList;
import java.util.List;

/**
 * Built-in capability programs. The text is the same as {@code data/radaraddon/ai_v2/blocks}.
 * Loaded once, not on each tick. A jar resource overrides the copy kept here.
 */
public final class DsBuiltinBlocks {
	public static final class Builtin {
		public final String file;
		public final String moduleId;
		public final String executor;
		public final boolean required;
		public final List<String> resources;
		public final String text;
		public final int nodeCount;

		Builtin(String file, String moduleId, String executor, boolean required, List<String> resources, String text) {
			this.file = file;
			this.moduleId = moduleId;
			this.executor = executor;
			this.required = required;
			this.resources = List.copyOf(resources);
			this.text = text;
			this.nodeCount = count(DsBlockCodec.decode(text));
		}
	}

	private static final Builtin[] EMBEDDED = {
			b("bombing_run.blk", "radaraddon:bombing_run", "BOMBING_RUN", true, List.of("LOCOMOTION"),
					"B1\n[(on_ground_target#br_s1 priority=40) (if_else#br_b1 :cond (release_point#br_c1) :then [(bomb#br_a1)] :else [(fly_to_target#br_a2 target=GROUND)])]\n"),
			b("gun_attack.blk", "radaraddon:gun_attack", "GUN_ATTACK", false, List.of("LOCOMOTION", "WEAPON:NOSE_GUN"),
					"B1\n[(on_air_target#ga_s1 priority=60) (if_else#ga_lock :cond (and#ga_locka :a (bomb_commit#ga_bc) :b (not#ga_ns :a (hard_safety#ga_hs))) :then [(if#ga_only :cond (and#ga_ready :a (nose_on_target#ga_nose) :b (gun_ready#ga_gun)) :then [(nose_gun#ga_a1)])] :else [(if_else#ga_b1 :cond (and#ga_c1 :a (nose_on_target#ga_c2) :b (gun_ready#ga_c3)) :then [(nose_gun#ga_a3)] :else [(fly_to_target#ga_a2 target=AIR)])])]\n"),
			b("countermeasure.blk", "radaraddon:countermeasure", "COUNTERMEASURE", false, List.of("COUNTERMEASURE:CHAFF"),
					"B1\n[(on_threat#cm_s1 priority=90) (flare#cm_a1) (defend#cm_a2) (wait#cm_w1 sec=2)]\n"),
			b("tail_gun.blk", "radaraddon:tail_gun", "TAIL_GUN", false, List.of("WEAPON:TAIL_GUN"),
					"B1\n[(on_air_target#tg_s1 priority=45) (tail_gun#tg_a1)]\n"),
			b("fox2.blk", "radaraddon:fox2", "AAM_CLOSE", false, List.of("LOCOMOTION", "WEAPON:AAM_CLOSE"),
					"B1\n[(on_tick#fx_fly priority=70) (fly_to_target#fx_a2 target=AIR)]\n[(on_air_target#fx_s1 priority=55) (aam_close#fx_a1)]\n"),
			b("aam_far.blk", "radaraddon:aam_far", "AAM_FAR", false, List.of("LOCOMOTION", "WEAPON:AAM_FAR"),
					"B1\n[(on_tick#far_fly priority=70) (fly_to_target#far_a2 target=AIR)]\n[(on_air_target#far_s1 priority=55) (aam_far#far_a1)]\n"),
			b("bvr.blk", "radaraddon:bvr", "AAM_FAR", false, List.of("LOCOMOTION", "WEAPON:AAM_FAR"),
					"B1\n[(on_tick#bvr_fly priority=70) (fly_to_target#bvr_a2 target=AIR)]\n[(on_air_target#bvr_s1 priority=50) (aam_far#bvr_a1)]\n"),
			b("agm.blk", "radaraddon:agm", "AGM_FIRE", false, List.of("LOCOMOTION", "WEAPON:AGM"),
					"B1\n[(on_tick#agm_fly priority=70) (fly_to_target#agm_a2 target=GROUND)]\n[(on_ground_target#agm_s1 priority=55) (agm#agm_a1)]\n"),
			b("heli_gun.blk", "radaraddon:heli_gun", "HELI_GUN", false, List.of("LOCOMOTION", "WEAPON:HELI_GUN"),
					"B1\n[(on_air_target#hg_s1 priority=60) (if_else#hg_b0 :cond (nose_on_target#hg_c0) :then [(heli_gun#hg_a1 target=AIR)] :else [(fly_to_target#hg_a2 target=AIR)])]\n")
	};

	private static volatile List<Builtin> loaded;

	private DsBuiltinBlocks() {
	}

	public static List<Builtin> all() {
		List<Builtin> have = loaded;
		if (have == null) {
			have = readClasspath();
			loaded = have;
		}
		return have;
	}

	private static List<Builtin> readClasspath() {
		List<Builtin> next = new ArrayList<>();
		for (Builtin b : EMBEDDED) {
			String text = b.text;
			try (java.io.InputStream in = DsBuiltinBlocks.class.getResourceAsStream("/data/radaraddon/ai_v2/blocks/" + b.file)) {
				if (in != null) {
					String read = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
					if (read.startsWith("B1")) text = read;
				}
			} catch (java.io.IOException ignored) {
			}
			next.add(b(b.file, b.moduleId, b.executor, b.required, b.resources, text));
		}
		return List.copyOf(next);
	}

	public static String textForModule(String moduleId) {
		if (moduleId == null) return "";
		for (Builtin b : all()) {
			if (b.moduleId.equals(moduleId)) return b.text;
		}
		return "";
	}

	/** Server start / reload. Missing files keep the copy compiled into the class. */
	public static void reload(java.nio.file.Path dir) {
		if (dir == null) {
			loaded = List.of(EMBEDDED);
			return;
		}
		List<Builtin> next = new ArrayList<>();
		for (Builtin b : EMBEDDED) {
			java.nio.file.Path file = dir.resolve(b.file);
			String text = b.text;
			try {
				if (java.nio.file.Files.isRegularFile(file)) {
					String read = java.nio.file.Files.readString(file);
					if (read.startsWith("B1")) text = read.endsWith("\n") ? read : read + "\n";
				}
			} catch (java.io.IOException ignored) {
			}
			next.add(b(b.file, b.moduleId, b.executor, b.required, b.resources, text));
		}
		loaded = List.copyOf(next);
	}

	private static Builtin b(String file, String id, String executor, boolean required, List<String> resources, String text) {
		return new Builtin(file, id, executor, required, resources, text.endsWith("\n") ? text : text + "\n");
	}

	private static int count(DsBlockProgram program) {
		if (program == null) return 0;
		int n = 0;
		for (List<DsBlock> stack : program.stacks) n += count(stack);
		return n;
	}

	private static int count(List<DsBlock> blocks) {
		if (blocks == null) return 0;
		int n = 0;
		for (DsBlock block : blocks) {
			if (block == null) continue;
			n++;
			n += count(new ArrayList<>(block.conditions.values()));
			for (List<DsBlock> body : block.bodies.values()) n += count(body);
		}
		return n;
	}
}
