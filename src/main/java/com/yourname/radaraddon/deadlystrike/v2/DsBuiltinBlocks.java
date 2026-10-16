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
					"B1\n[(on_air_target#hg_s1 priority=60) (if_else#hg_b0 :cond (nose_on_target#hg_c0) :then [(heli_gun#hg_a1 target=AIR)] :else [(fly_to_target#hg_a2 target=AIR)])]\n"),
			b("sead_weasel.blk", "radaraddon:sead_weasel", "SEAD", false, List.of("LOCOMOTION", "WEAPON:ARM"),
					"B1\n[(on_threat#w_s1 priority=90) (flare#w_a1) (defend#w_a2) (wait#w_w1 sec=2)]\n[(on_tick#w_s2 priority=65) (if_else#w_b1 :cond (rwr_fcr#w_c1) :then [(if_else#w_b2 :cond (and#w_c2 :a (rwr_in_cone#w_c3 deg=30) :b (range_lt#w_c4 dist=2000)) :then [(arm#w_a3) (set_var#w_v1 var=shots value=1) (wait#w_w2 sec=25)] :else [(face_rwr#w_a4)])] :else [(if_else#w_b3 :cond (rwr_search#w_c5) :then [(if#w_b4 :cond (rwr_in_cone#w_c6 deg=30) :then [(arm#w_a5) (wait#w_w3 sec=25)])] :else [(if_else#w_b5 :cond (var_gt#w_c7 var=shots value=0) :then [(open_window#w_a6 sec=40) (loiter#w_a7)] :else [(loiter#w_a8)])])])]\n[(on_tick#w_s3 priority=30) (if#w_b6 :cond (var_gt#w_c8 var=shots value=3) :then [(rtb#w_a9)])]\n"),
			b("sead_striker.blk", "radaraddon:sead_striker", "SEAD_STRIKE", false, List.of("LOCOMOTION", "WEAPON:PGM"),
					"B1\n[(on_threat#k_s1 priority=90) (flare#k_a1) (defend#k_a2) (wait#k_w1 sec=2)]\n[(on_ground_target#k_s2 priority=60) (if_else#k_b1 :cond (or#k_c1 :a (in_salvo_window#k_c2) :b (not#k_c3 :a (rwr_fcr#k_c4))) :then [(if_else#k_b2 :cond (range_lt#k_c5 dist=1500) :then [(pgm#k_a3 guide=GPS) (set_var#k_v1 var=dropped value=1)] :else [(fly_to_target#k_a4 target=GROUND)])] :else [(loiter#k_a5)])]\n[(on_tick#k_s3 priority=70) (if#k_b3 :cond (var_gt#k_c6 var=dropped value=0) :then [(separate#k_a6) (rtb#k_a7)])]\n"),
			b("torpedo_fan.blk", "radaraddon:torpedo_fan", "TORPEDO", false, List.of("LOCOMOTION", "WEAPON:TORPEDO"),
					"B1\n[(on_threat#t_s1 priority=90) (flare#t_a1) (defend#t_a2) (wait#t_w1 sec=2)]\n[(on_ground_target#t_s2 priority=60) (if_else#t_b1 :cond (range_gt#t_c1 dist=1500) :then [(fly_to_target#t_a3 target=GROUND)] :else [(if_else#t_b2 :cond (alt_gt#t_c2 alt=45) :then [(dive#t_a4 sec=2)] :else [(if_else#t_b3 :cond (and#t_c3 :a (fan_bearing_ok#t_c4) :b (and#t_c5 :a (torpedo_envelope#t_c6) :b (range_lt#t_c7 dist=600))) :then [(torpedo#t_a5) (set_var#t_v1 var=dropped value=1)] :else [(face#t_a6 target=GROUND)])])])]\n[(on_tick#t_s3 priority=70) (if#t_b4 :cond (var_gt#t_c8 var=dropped value=0) :then [(turn#t_a7 dir=LEFT deg=120) (climb#t_a8 sec=3) (rtb#t_a9)])]\n"),
			b("minelayer_air.blk", "radaraddon:minelayer_air", "MINE", false, List.of("LOCOMOTION", "WEAPON:MINE"),
					"B1\n[(on_threat#m_s1 priority=90) (flare#m_a1) (defend#m_a2) (wait#m_w1 sec=2)]\n[(on_tick#m_s2 priority=50) (if_else#m_b1 :cond (on_mine_line#m_c1 line=1) :then [(if_else#m_b2 :cond (alt_gt#m_c2 alt=40) :then [(dive#m_a3 sec=2)] :else [(mine_drop#m_a4 line=1 spacing=24)])] :else [(fly_to_line#m_a5 line=1)])]\n[(on_tick#m_s3 priority=60) (if#m_b3 :cond (mines_empty#m_c3) :then [(climb#m_a6 sec=3) (rtb#m_a7)])]\n"),
			b("xgetl.blk", "radaraddon:xgetl", "XGETL", false, List.of("WEAPON:AGM"),
					"B1\n[(on_threat#x_s1 priority=90) (flare#x_a1) (defend#x_a2) (wait#x_w1 sec=2)]\n[(on_ground_target#x_s2 priority=55) (if_else#x_near :cond (range_lt#x_c1 dist=300) :then [(if#x_smoke :cond (range_gt#x_c2 dist=100) :then [(flare#x_a3) (defend#x_a4)])] :else [(if#x_win :cond (and#x_c3 :a (range_gt#x_c4 dist=300) :b (range_lt#x_c5 dist=2000)) :then [(if_else#x_fire :cond (in_salvo_window#x_c6) :then [(agm#x_a5)] :else [(wait_salvo#x_a6 sec=1) (open_window#x_a7 sec=3)])])])] \n")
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
