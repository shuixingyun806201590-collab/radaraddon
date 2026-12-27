package com.yourname.radaraddon.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.GiantDamage;
import com.yourname.radaraddon.vehicle.wheel.GiantKind;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Run on the mapped Forge compile classpath from the project root. No Minecraft launch or GL calls. */
public final class GiantBoxChecks implements VertexConsumer {
	private static final int LIGHT = 0x00a000f0, OVERLAY = 0x00090004;
	private static final int WIDTH = 8;
	private final float[] values = new float[840 * 4 * WIDTH];
	private int at, shade;

	@Override public VertexConsumer vertex(double x, double y, double z) {
		values[at++] = (float) x;
		values[at++] = (float) y;
		values[at++] = (float) z;
		return this;
	}
	@Override public VertexConsumer color(int r, int g, int b, int alpha) {
		check(r == shade && g == shade && b == shade && alpha == 255);
		return this;
	}
	@Override public VertexConsumer uv(float u, float v) {
		values[at++] = u;
		values[at++] = v;
		return this;
	}
	@Override public VertexConsumer overlayCoords(int u, int v) {
		check((u | v << 16) == OVERLAY);
		return this;
	}
	@Override public VertexConsumer uv2(int u, int v) {
		check((u | v << 16) == LIGHT);
		return this;
	}
	@Override public VertexConsumer normal(float x, float y, float z) {
		values[at++] = x;
		values[at++] = y;
		values[at++] = z;
		return this;
	}
	@Override public void endVertex() { check(at % WIDTH == 0); }
	@Override public void defaultColor(int r, int g, int b, int a) { throw new AssertionError(); }
	@Override public void unsetDefaultColor() { throw new AssertionError(); }

	private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

	private static boolean same(float[] a, int i, float[] b, int j) {
		for (int k = 0; k < 4 * WIDTH; k++)
			if (!(Math.abs(a[i+k] - b[j+k]) < 1e-5f)) return false;
		return true;
	}

	private Vector3f point(int index) {
		return new Vector3f(values[index], values[index+1], values[index+2]);
	}

	// Use the two actual triangles after transforms as an independent visibility oracle.
	private void verify(GiantBoxChecks fast, Matrix4f view) {
		Vector3f eye = new Matrix4f(view).invert().getTranslation(new Vector3f());
		int j = 0;
		for (int i = 0; i < at; i += 4 * WIDTH) {
			if (j < fast.at && same(values, i, fast.values, j)) {
				j += 4 * WIDTH;
			} else {
				Vector3f a = point(i);
				for (int k = 1; k <= 2; k++) {
					Vector3f n = point(i + WIDTH*k).sub(a).cross(point(i + WIDTH*(k+1)).sub(a));
					check(n.dot(new Vector3f(eye).sub(a)) < 0);
				}
			}
		}
		check(fast.at == j && j > 0 && j < at);
	}

	// Count each authored root once, including both belts. Read the actual rest loop
	// so that a blueprint or wheel geometry change cannot leave a stale byte budget.
	private static int[] counts() throws Exception {
		var blueprint = NbtIo.readCompressed(
				Path.of("src/main/resources/data/radaraddon/ground_blueprints/n1000.nbt").toFile());
		var palette = blueprint.getList("palette", Tag.TAG_COMPOUND);
		var blocks = blueprint.getList("blocks", Tag.TAG_COMPOUND);
		var rows = new java.util.TreeMap<Integer, java.util.TreeMap<Integer, double[]>>();
		int[] counts = new int[6];
		for (int i = 0; i < blocks.size(); i++) {
			var b = blocks.getCompound(i);
			var state = palette.getCompound(b.getInt("state"));
			var properties = state.getCompound("Properties");
			String name = state.getString("Name");
			if (!name.startsWith("radaraddon:track_giant_") || !"0".equals(properties.getString("part"))) continue;
			check("east".equals(properties.getString("facing")));
			GiantKind k = switch (name) {
				case "radaraddon:track_giant_road" -> { counts[0]++; yield GiantKind.ROAD; }
				case "radaraddon:track_giant_suspension" -> { counts[1]++; counts[2]++; yield GiantKind.SUSP; }
				case "radaraddon:track_giant_sprocket" -> { counts[4]++; yield GiantKind.SPROCKET; }
				case "radaraddon:track_giant_idler" -> { counts[5]++; yield GiantKind.IDLER; }
				default -> throw new AssertionError(name);
			};
			if (k == GiantKind.SUSP) continue;
			var pos = b.getList("pos", Tag.TAG_INT);
			rows.computeIfAbsent(pos.getInt(2), key -> new java.util.TreeMap<>()).put(pos.getInt(0),
					new double[]{16 * pos.getInt(0) + 8 * k.along, 16 * pos.getInt(1) + 8 * k.up, k.beltR()});
		}
		check(rows.size() == 2);
		for (var row : rows.values()) {
			double[] z = new double[row.size()], y = new double[row.size()], r = new double[row.size()];
			int index = 0;
			for (var center : row.values()) {
				z[index] = center[0];
				y[index] = center[1];
				r[index++] = center[2];
			}
			counts[3] += GiantDamage.plateCount(TrackLoop.ofCircles(z, y, r).length);
		}
		return counts;
	}

	public static void main(String[] args) throws Exception {
		String[] names = {"road", "susp", "susp_rod", "pad", "sprocket", "idler"};
		int[] counts = counts();
		final int views = 80;
		int[] totals = new int[views];
		int original = 0;
		var full = new GiantBoxChecks();
		var fast = new GiantBoxChecks();
		var projection = new Matrix4f().perspective(1, 1.7f, .05f, 512);
		var identity = new Matrix4f();
		for (int p = 0; p < names.length; p++) {
			Path file = Path.of("src/main/resources/assets/radaraddon/giant_track", names[p] + ".json");
			var mesh = GiantMesh.parse(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
			original += mesh.quads * counts[p];
			var boxes = GiantBoxMesh.of(mesh);
			check(boxes != null);
			var pose = new PoseStack().last();
			for (int s = 0; s < views; s++) {
				full.at = fast.at = 0;
				full.shade = fast.shade = s == 0 ? 255 : 90 + s % 166;
				Matrix4f view = new Matrix4f().translation(0, 0, -10 - s * 2).rotateXYZ(.11f*s, .33f*s, .5f*s);
				Matrix4f model = pose.pose().identity().translate(.3f, -.1f, 0).rotateYXZ(.75f*s, .9f*s, .41f*s)
						.scale(1f/16, 1f/16, s % 2 == 0 ? 1f/16 : 1f/22);
				Matrix3f rotation = model.normal(pose.normal());
				mesh.draw(pose, full, LIGHT, OVERLAY, full.shade);
				check(boxes.draw(model, rotation, view, projection, fast, LIGHT, OVERLAY, fast.shade));
				full.verify(fast, view);
				totals[s] += fast.at / WIDTH / 4 * counts[p];
			}
			fast.at = 0;
			for (Matrix4f bad : new Matrix4f[]{identity, new Matrix4f().ortho(-1,1,-1,1,.1f,80),
					new Matrix4f(projection).m02(.1f), new Matrix4f().perspective(1,1,20,512)}) {
				check(!boxes.draw(identity, new Matrix3f(), new Matrix4f().translation(0,0,-12), bad,
						fast, LIGHT, OVERLAY, 255));
			}
			var outside = new Matrix4f().translation(0,0,-100);
			check(!boxes.draw(identity, new Matrix3f(), identity, projection, fast, LIGHT, OVERLAY, 255));
			check(!boxes.draw(new Matrix4f().scale(-1,1,1), new Matrix3f(), outside, projection,
					fast, LIGHT, OVERLAY, 255));
			check(!boxes.draw(new Matrix4f().scale(0), new Matrix3f(), outside, projection,
					fast, LIGHT, OVERLAY, 255));
			check(fast.at == 0);
			// Open or rewound external geometry must fail closed-box validation.
			mesh.pos[0] += .1f;
			check(GiantBoxMesh.of(mesh) == null);
		}
		check(original == 35064);
		int max = java.util.Arrays.stream(totals).max().orElseThrow();
		double average = java.util.Arrays.stream(totals).average().orElseThrow();
		check(max * 4 * 36 < (4 << 20));
		System.out.printf("PASS %d views x 6 meshes, n1000 quads %d -> %.1f (max %d), %.1f -> %.1f KiB%n",
				views, original, average, max, original * 144.0 / 1024, average * 144.0 / 1024);
	}
}
