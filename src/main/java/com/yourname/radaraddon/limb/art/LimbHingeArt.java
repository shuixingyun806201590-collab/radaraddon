package com.yourname.radaraddon.limb.art;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yourname.radaraddon.RadarAddonMod;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

/**
 * LIMB-4 (client): the approved hinge as the game reads it - assets/radaraddon/limb/hinge_art.json (written from the preview
 * by tools/ai/limb/hinge_art_export.mjs): per kind, its {@link LimbHingePose} and each body's quads ({@link LimbHingeMesh}).
 * Loaded with the models (the geometry loader reloads it on every resource reload). Top-level class.
 */
public final class LimbHingeArt {
	public static final ResourceLocation FILE = new ResourceLocation("radaraddon", "limb/hinge_art.json");
	private static volatile Map<String, LimbHingeArt> kinds = Map.of();
	/** Fixed blocks' quads (no joint; preview frame, as a body at rest): the leg's base (user 11-18). */
	private static volatile Map<String, List<LimbHingeQuad>> fixed = Map.of();

	public final LimbHingePose pose;
	/** Quads per body (LimbHingePose index); null for a body this kind has not. */
	public final List<List<LimbHingeQuad>> bodies;

	private LimbHingeArt(LimbHingePose pose, List<List<LimbHingeQuad>> bodies) {
		this.pose = pose;
		this.bodies = bodies;
	}

	/** The kind ({@code "std"}), or null when the file did not load. */
	public static LimbHingeArt get(String kind) {
		return kinds.get(kind);
	}

	/** A fixed block's quads ({@code "base"}), or null. */
	public static List<LimbHingeQuad> fixedPart(String name) {
		return fixed.get(name);
	}

	/** LIMB-IK2 perf: bumped on every reload (the atlas is re-stitched with the models) - LimbHingeBaked bakes again. */
	private static volatile int generation;

	/** The reload count (LimbHingeBaked's cache key). */
	public static int generation() {
		return generation;
	}

	/** Reads the file again (client, the resource manager's thread). A broken file leaves the old one and logs why. */
	public static void reload() {
		generation++;
		try {
			Resource r = Minecraft.getInstance().getResourceManager().getResource(FILE).orElse(null);
			if (r == null) {
				RadarAddonMod.LOGGER.error("[LIMB-4] {} missing: the hinges draw nothing", FILE);
				return;
			}
			JsonObject root;
			try (Reader in = r.openAsReader()) {
				root = JsonParser.parseReader(in).getAsJsonObject();
			}
			Map<String, LimbHingeArt> out = new HashMap<>();
			for (Map.Entry<String, JsonElement> k : root.getAsJsonObject("kinds").entrySet()) {
				out.put(k.getKey(), parse(k.getValue().getAsJsonObject()));
			}
			Map<String, List<LimbHingeQuad>> still = new HashMap<>();
			if (root.has("fixed")) {
				for (Map.Entry<String, JsonElement> k : root.getAsJsonObject("fixed").entrySet()) {
					still.put(k.getKey(), quads(k.getValue().getAsJsonArray()));
				}
			}
			kinds = Map.copyOf(out);
			fixed = Map.copyOf(still);
		} catch (Exception e) {
			RadarAddonMod.LOGGER.error("[LIMB-4] {} did not load", FILE, e);
		}
	}

	static LimbHingeArt parse(JsonObject k) {
		JsonObject c = k.getAsJsonObject("cfg");
		double[][] ya = new double[0][], yb = new double[0][];
		if (k.has("yawCyl")) {
			JsonArray y = k.getAsJsonArray("yawCyl");
			ya = new double[y.size()][];
			yb = new double[y.size()][];
			for (int i = 0; i < y.size(); i++) {
				ya[i] = nums(y.get(i).getAsJsonObject().getAsJsonArray("A"));
				yb[i] = nums(y.get(i).getAsJsonObject().getAsJsonArray("B"));
			}
		}
		LimbHingePose pose = new LimbHingePose(nums(c.getAsJsonArray("F")), c.get("rM").getAsDouble(), c.get("phi0").getAsDouble(),
				c.get("rod").getAsDouble(), ya, yb, k.has("yawRodLen") ? k.get("yawRodLen").getAsDouble() : 0.0,
				c.has("flip") && c.get("flip").getAsBoolean());
		List<List<LimbHingeQuad>> b = new ArrayList<>();
		for (int i = 0; i < LimbHingePose.COUNT; i++) {
			b.add(null);
		}
		b.set(LimbHingePose.P, quads(k.getAsJsonArray("parent")));
		b.set(LimbHingePose.F, quads(k.getAsJsonArray("fork")));
		b.set(LimbHingePose.L, quads(k.getAsJsonArray("link")));
		b.set(LimbHingePose.LEVER, quads(k.getAsJsonArray("lever")));
		b.set(LimbHingePose.BARREL_L, quads(k.getAsJsonObject("barrel").getAsJsonArray("-1")));
		b.set(LimbHingePose.BARREL_R, quads(k.getAsJsonObject("barrel").getAsJsonArray("1")));
		b.set(LimbHingePose.ROD_L, quads(k.getAsJsonObject("rod").getAsJsonArray("-1")));
		b.set(LimbHingePose.ROD_R, quads(k.getAsJsonObject("rod").getAsJsonArray("1")));
		if (k.has("yawBarrel")) {
			List<LimbHingeQuad> yb0 = quads(k.getAsJsonArray("yawBarrel")), yr0 = quads(k.getAsJsonArray("yawRod"));
			b.set(LimbHingePose.YB0, yb0);
			b.set(LimbHingePose.YB1, yb0);
			b.set(LimbHingePose.YR0, yr0);
			b.set(LimbHingePose.YR1, yr0);
		}
		return new LimbHingeArt(pose, List.copyOf(b.stream().map(l -> l == null ? List.<LimbHingeQuad>of() : l).toList()));
	}

	static List<LimbHingeQuad> quads(JsonArray els) {
		List<LimbHingeBox> boxes = new ArrayList<>();
		for (JsonElement el : els) {
			JsonObject e = el.getAsJsonObject();
			char axis = '0';
			double a = 0.0;
			double[] o = {8, 8, 8};
			if (e.has("r")) {
				JsonObject r = e.getAsJsonObject("r");
				axis = r.get("axis").getAsString().charAt(0);
				a = r.get("a").getAsDouble();
				o = nums(r.getAsJsonArray("o"));
			}
			boxes.add(new LimbHingeBox(nums(e.getAsJsonArray("f")), nums(e.getAsJsonArray("t")), axis, a, o, e.get("m").getAsString(),
					e.has("flat") && e.get("flat").getAsBoolean(), e.get("n").getAsString()));
		}
		return LimbHingeMesh.quads(boxes);
	}

	private static double[] nums(JsonArray a) {
		double[] v = new double[a.size()];
		for (int i = 0; i < v.length; i++) {
			v[i] = a.get(i).getAsDouble();
		}
		return v;
	}
}
