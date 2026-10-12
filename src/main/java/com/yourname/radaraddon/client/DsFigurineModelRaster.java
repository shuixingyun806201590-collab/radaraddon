package com.yourname.radaraddon.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.yourname.radaraddon.deadlystrike.DsFigurineBlockEntity;
import com.yourname.radaraddon.deadlystrike.DsFigurineShape;
import com.yourname.radaraddon.deadlystrike.DsNdjson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

/**
 * 把已经加载的方块模型面写进手办网格。没有面，或只是一整格而碰撞更细时，退回碰撞盒。
 */
public final class DsFigurineModelRaster {

	private static final RandomSource RAND = RandomSource.create(1L);
	private static final int QUAD_CAP = 512;
	private static final BlockPos ZERO = BlockPos.ZERO;
	/** 没有方块状态文件。和「文件里没有旋转」分开。 */
	private static final JsonObject NO_VARIANT = new JsonObject();
	private static final HashMap<Block, JsonObject> VARIANTS = new HashMap<>();
	/** 方块模型的顶点是否已经带上朝向。 */
	private static final HashMap<BlockState, Boolean> FACING_BAKED = new HashMap<>();

	private DsFigurineModelRaster() {
	}

	/** @return {@code [模型格, 退回格, 写出的面]} */
	public static int[] fill(BufferBuilder buf, HashSet<Long> shadow, DsFigurineBlockEntity be,
			float pix, float ox, float oz) {
		int model = 0;
		int fall = 0;
		int faces = 0;
		int items = 0;
		int n = Math.min(be.count, be.xs == null ? 0 : be.xs.length);
		BlockState[] pal = be.palette == null ? new BlockState[0] : be.palette;
		HashMap<BlockState, Integer> colors = new HashMap<>();
		HashMap<TextureAtlasSprite, Integer> sprites = new HashMap<>();
		int[] scratch = new int[DsFigurineShape.MAX_BOX];
		List<BakedQuad> quads = new ArrayList<>();
		List<BakedQuad> richer = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		for (int i = 0; i < n; i++) {
			int shellAt = be.shell != null && i < be.shell.length ? be.shell[i] : -1;
			int matAt = be.mat != null && i < be.mat.length ? be.mat[i] : shellAt;
			BlockState shell = at(pal, shellAt);
			BlockState mat = at(pal, matAt);
			if (shell == null || shell.isAir()) {
				continue;
			}
			if (mat == null || mat.isAir()) {
				mat = shell;
			}
			int rgb = color(mc, colors, mat);
			int r = (rgb >> 16) & 255;
			int g = (rgb >> 8) & 255;
			int b = rgb & 255;
			float rx = be.xs[i];
			float ry = be.ys[i];
			float rz = be.zs[i];
			if (camo(shell.getBlock()) && mat.getBlock() != shell.getBlock()) {
				if (!partial(shell, scratch)) {
					quads.clear();
					try {
						if (mc.getBlockRenderer() != null) {
							gather(mc.getBlockRenderer().getBlockModel(mat), mat, quads);
						}
					} catch (Throwable ignored) {
						quads.clear();
					}
					if (usable(quads)) {
						int wrote = facesOf(buf, shadow, quads, rx, ry, rz, pix, ox, oz, r, g, b, true, sprites, false);
						if (wrote > 0) {
							faces += wrote;
							model++;
							continue;
						}
					}
				}
				faces += boxes(buf, shadow, shell, scratch, rx, ry, rz, pix, ox, oz, r, g, b);
				model++;
				continue;
			}
			quads.clear();
			richer.clear();
			boolean got = false;
			boolean fromItem = false;
			try {
				if (mc.getBlockRenderer() != null) {
					gather(mc.getBlockRenderer().getBlockModel(shell), shell, quads);
					got = usable(quads);
				}
			} catch (Throwable ignored) {
				quads.clear();
				got = false;
			}
			boolean bakedFacing = got && !plainCube(quads) && facingBaked(mc, shell, quads);
			try {
				fromItem = preferInventory(mc, shell, quads, richer, bakedFacing);
				if (fromItem) {
					quads.clear();
					quads.addAll(richer);
					got = true;
					items++;
				} else if (got && !bakedFacing) {
					int[] spin = variantSpin(mc, shell);
					if (spin != null && (spin[0] != 0 || spin[1] != 0)) {
						List<BakedQuad> turned = spinQuads(quads, spin[0], spin[1]);
						quads.clear();
						quads.addAll(turned);
					}
				}
			} catch (Throwable ignored) {
				fromItem = false;
			}
			boolean partial = partial(shell, scratch);
			boolean perQuad = shell.equals(mat);
			if (!got || (!fromItem && plainCube(quads) && partial)) {
				faces += boxes(buf, shadow, shell, scratch, rx, ry, rz, pix, ox, oz, r, g, b);
				fall++;
				continue;
			}
			int wrote = facesOf(buf, shadow, quads, rx, ry, rz, pix, ox, oz, r, g, b, perQuad, sprites, fromItem);
			if (wrote <= 0) {
				faces += boxes(buf, shadow, shell, scratch, rx, ry, rz, pix, ox, oz, r, g, b);
				fall++;
				continue;
			}
			faces += wrote;
			model++;
		}
		// #region agent log
		DsNdjson.log("K", "DsFigurineModelRaster.fill", "faces",
				"{\"model\":" + model + ",\"fall\":" + fall + ",\"quads\":" + faces + ",\"item\":" + items + "}");
		// #endregion
		return new int[]{model, fall, faces};
	}

	private static BlockState at(BlockState[] pal, int index) {
		if (index < 0 || index >= pal.length) {
			return null;
		}
		return pal[index];
	}

	private static void gather(BakedModel model, BlockState state, List<BakedQuad> out) {
		if (model == null) {
			return;
		}
		HashSet<Integer> seen = new HashSet<>();
		collect(model, state, null, out, seen);
		collect(model, state, RenderType.solid(), out, seen);
		collect(model, state, RenderType.cutout(), out, seen);
		collect(model, state, RenderType.cutoutMipped(), out, seen);
		collect(model, state, RenderType.translucent(), out, seen);
		if (out.size() > QUAD_CAP) {
			out.subList(QUAD_CAP, out.size()).clear();
		}
	}

	private static void collect(BakedModel model, BlockState state, RenderType layer, List<BakedQuad> out, HashSet<Integer> seen) {
		RAND.setSeed(1L);
		add(out, model.getQuads(state, null, RAND, ModelData.EMPTY, layer), seen);
		for (Direction dir : Direction.values()) {
			if (out.size() >= QUAD_CAP) {
				return;
			}
			RAND.setSeed(1L);
			add(out, model.getQuads(state, dir, RAND, ModelData.EMPTY, layer), seen);
		}
	}

	/**
	 * 方块模型只有底座时，改用更完整的物品模型。
	 * 伪装方块的外形已经带朝向，不用物品模型。
	 * 机械零件的物品模型是未旋转的那一版，转角跟方块状态文件里的 x/y 走。
	 */
	private static boolean preferInventory(Minecraft mc, BlockState state, List<BakedQuad> blockQuads, List<BakedQuad> into,
			boolean bakedFacing) {
		if (camo(state == null ? null : state.getBlock())) {
			return false;
		}
		boolean stub = !usable(blockQuads) || plainCube(blockQuads);
		if (!stub && bakedFacing) {
			return false;
		}
		BakedModel inv = inventoryOf(mc, state, stub);
		if (inv == null) {
			return false;
		}
		gather(inv, state, into);
		if (!usable(into)) {
			into.clear();
			return false;
		}
		if (!stub && into.size() < blockQuads.size() + 8) {
			into.clear();
			return false;
		}
		int[] spin = variantSpin(mc, state);
		List<BakedQuad> turned = spin == null ? align(into, state) : spinQuads(into, spin[0], spin[1]);
		into.clear();
		into.addAll(turned);
		return true;
	}

	private static BakedModel inventoryOf(Minecraft mc, BlockState state, boolean allowFlat) {
		try {
			if (mc.getModelManager() == null || state == null) {
				return null;
			}
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
			if (id == null) {
				return null;
			}
			BakedModel model = mc.getModelManager().getModel(new ModelResourceLocation(id, "inventory"));
			if (model == null || model == mc.getModelManager().getMissingModel()) {
				return null;
			}
			if (!allowFlat && !model.isGui3d()) {
				return null;
			}
			return model;
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static boolean camo(Block block) {
		if (block == null) {
			return false;
		}
		try {
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
			if (id == null) {
				return false;
			}
			String ns = id.getNamespace();
			String path = id.getPath();
			return "copycats".equals(ns) || "copyfoxies".equals(ns) || "copycat".equals(ns)
					|| path.contains("copycat") || path.contains("copyfox") || path.contains("copy_fox");
		} catch (Throwable ignored) {
			return false;
		}
	}

	/** 换一个朝向，顶点变了就说明烘焙时已经转过。 */
	private static boolean facingBaked(Minecraft mc, BlockState state, List<BakedQuad> have) {
		if (state == null) {
			return false;
		}
		Boolean cached = FACING_BAKED.get(state);
		if (cached != null) {
			return cached;
		}
		boolean yes = false;
		try {
			BlockState other = sibling(state);
			if (other != null && mc.getBlockRenderer() != null) {
				List<BakedQuad> alt = new ArrayList<>();
				gather(mc.getBlockRenderer().getBlockModel(other), other, alt);
				yes = usable(alt) && poseHash(have) != poseHash(alt);
			}
		} catch (Throwable ignored) {
			yes = true;
		}
		FACING_BAKED.put(state, yes);
		return yes;
	}

	private static BlockState sibling(BlockState state) {
		String[] names = {"facing", "horizontal_facing", "axis", "rotation"};
		for (int n = 0; n < names.length; n++) {
			for (Property<?> property : state.getProperties()) {
				if (property != null && names[n].equals(property.getName())) {
					BlockState next = cycle(state, property);
					if (next != null) {
						return next;
					}
				}
			}
		}
		return null;
	}

	private static <T extends Comparable<T>> BlockState cycle(BlockState state, Property<T> property) {
		T cur = state.getValue(property);
		for (T value : property.getPossibleValues()) {
			if (value != null && !value.equals(cur)) {
				try {
					return state.setValue(property, value);
				} catch (Throwable ignored) {
					return null;
				}
			}
		}
		return null;
	}

	private static int poseHash(List<BakedQuad> quads) {
		int h = quads == null ? 0 : quads.size();
		int n = quads == null ? 0 : Math.min(quads.size(), 24);
		for (int q = 0; q < n; q++) {
			int[] v = quads.get(q).getVertices();
			if (v == null) {
				continue;
			}
			int verts = Math.min(4, v.length / 8);
			for (int i = 0; i < verts; i++) {
				h = h * 31 + Math.round(Float.intBitsToFloat(v[i * 8]) * 32f);
				h = h * 31 + Math.round(Float.intBitsToFloat(v[i * 8 + 1]) * 32f);
				h = h * 31 + Math.round(Float.intBitsToFloat(v[i * 8 + 2]) * 32f);
			}
		}
		return h;
	}

	/** @return {@code {x, y}}，没有方块状态文件时返回 null */
	private static int[] variantSpin(Minecraft mc, BlockState state) {
		JsonObject variants = variantsOf(mc, state == null ? null : state.getBlock());
		if (variants == null) {
			return null;
		}
		JsonElement chosen = matchVariant(variants, state);
		if (chosen == null || chosen.isJsonNull()) {
			return new int[]{0, 0};
		}
		if (chosen.isJsonArray()) {
			if (chosen.getAsJsonArray().isEmpty()) {
				return new int[]{0, 0};
			}
			chosen = chosen.getAsJsonArray().get(0);
		}
		if (!chosen.isJsonObject()) {
			return new int[]{0, 0};
		}
		JsonObject obj = chosen.getAsJsonObject();
		int x = obj.has("x") ? quarter(obj.get("x").getAsInt()) : 0;
		int y = obj.has("y") ? quarter(obj.get("y").getAsInt()) : 0;
		return new int[]{x, y};
	}

	private static JsonObject variantsOf(Minecraft mc, Block block) {
		if (block == null) {
			return null;
		}
		JsonObject cached = VARIANTS.get(block);
		if (cached != null) {
			return cached == NO_VARIANT ? null : cached;
		}
		JsonObject parsed = readVariants(mc, block);
		VARIANTS.put(block, parsed == null ? NO_VARIANT : parsed);
		return parsed;
	}

	private static JsonObject readVariants(Minecraft mc, Block block) {
		try {
			if (mc.getResourceManager() == null) {
				return null;
			}
			ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
			if (id == null) {
				return null;
			}
			ResourceLocation file = new ResourceLocation(id.getNamespace(), "blockstates/" + id.getPath() + ".json");
			Optional<Resource> resource = mc.getResourceManager().getResource(file);
			if (resource.isEmpty()) {
				return null;
			}
			String text;
			try (InputStream in = resource.get().open()) {
				text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
			JsonElement root = JsonParser.parseString(text);
			if (root == null || !root.isJsonObject() || !root.getAsJsonObject().has("variants")) {
				return null;
			}
			JsonElement variants = root.getAsJsonObject().get("variants");
			return variants != null && variants.isJsonObject() ? variants.getAsJsonObject() : null;
		} catch (Throwable ignored) {
			return null;
		}
	}

	private static JsonElement matchVariant(JsonObject variants, BlockState state) {
		JsonElement only = null;
		if (variants.size() == 1) {
			only = variants.entrySet().iterator().next().getValue();
			String key = variants.entrySet().iterator().next().getKey();
			if (key == null || key.isEmpty() || (state != null && exact(state, key))) {
				return only;
			}
		}
		if (state == null) {
			return null;
		}
		for (java.util.Map.Entry<String, JsonElement> entry : variants.entrySet()) {
			String key = entry.getKey();
			if (key != null && !key.isEmpty() && exact(state, key)) {
				return entry.getValue();
			}
		}
		return null;
	}

	private static boolean exact(BlockState state, String key) {
		String[] parts = key.split(",");
		if (parts.length != state.getProperties().size()) {
			return false;
		}
		for (int i = 0; i < parts.length; i++) {
			String part = parts[i];
			int eq = part.indexOf('=');
			if (eq <= 0) {
				return false;
			}
			String name = part.substring(0, eq);
			String value = part.substring(eq + 1);
			Property<?> property = null;
			for (Property<?> candidate : state.getProperties()) {
				if (name.equals(candidate.getName())) {
					property = candidate;
					break;
				}
			}
			if (property == null || !value.equals(nameOf(state, property))) {
				return false;
			}
		}
		return true;
	}

	private static <T extends Comparable<T>> String nameOf(BlockState state, Property<T> property) {
		return property.getName(state.getValue(property));
	}

	private static int quarter(int deg) {
		int wrapped = deg % 360;
		if (wrapped < 0) {
			wrapped += 360;
		}
		if (wrapped == 90 || wrapped == 180 || wrapped == 270) {
			return wrapped;
		}
		return 0;
	}

	private static List<BakedQuad> align(List<BakedQuad> quads, BlockState state) {
		Direction facing = enumProp(state, "facing", Direction.class);
		Direction.Axis axis = enumProp(state, "axis", Direction.Axis.class);
		int xDeg = 0;
		int yDeg = 0;
		if (facing != null && facing.getAxis().isHorizontal()) {
			if (facing == Direction.EAST) {
				yDeg = 90;
			} else if (facing == Direction.SOUTH) {
				yDeg = 180;
			} else if (facing == Direction.WEST) {
				yDeg = 270;
			}
		} else if (facing == Direction.UP) {
			xDeg = 270;
		} else if (facing == Direction.DOWN) {
			xDeg = 90;
		} else if (axis == Direction.Axis.X) {
			xDeg = 90;
			yDeg = 90;
		} else if (axis == Direction.Axis.Z) {
			xDeg = 90;
			yDeg = 180;
		}
		return spinQuads(quads, xDeg, yDeg);
	}

	private static List<BakedQuad> spinQuads(List<BakedQuad> quads, int xDeg, int yDeg) {
		if (xDeg == 0 && yDeg == 0) {
			return quads;
		}
		List<BakedQuad> out = new ArrayList<>(quads.size());
		for (int i = 0; i < quads.size(); i++) {
			BakedQuad quad = quads.get(i);
			int[] src = quad.getVertices();
			if (src == null) {
				continue;
			}
			int[] v = src.clone();
			if (xDeg != 0) {
				spinX(v, xDeg);
			}
			if (yDeg != 0) {
				spinY(v, yDeg);
			}
			out.add(new BakedQuad(v, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade()));
		}
		return out;
	}

	private static <T extends Enum<T>> T enumProp(BlockState state, String name, Class<T> type) {
		if (state == null) {
			return null;
		}
		for (Property<?> property : state.getProperties()) {
			if (property == null || !name.equals(property.getName()) || property.getValueClass() != type) {
				continue;
			}
			try {
				@SuppressWarnings("unchecked")
				Property<T> cast = (Property<T>) property;
				return state.getValue(cast);
			} catch (Throwable ignored) {
				return null;
			}
		}
		return null;
	}

	private static void spinY(int[] v, int deg) {
		for (int i = 0; i < 4; i++) {
			int o = i * 8;
			if (o + 2 >= v.length) {
				return;
			}
			float x = Float.intBitsToFloat(v[o]) - 0.5f;
			float z = Float.intBitsToFloat(v[o + 2]) - 0.5f;
			float nx = x;
			float nz = z;
			if (deg == 90) {
				nx = -z;
				nz = x;
			} else if (deg == 180) {
				nx = -x;
				nz = -z;
			} else if (deg == 270) {
				nx = z;
				nz = -x;
			}
			v[o] = Float.floatToRawIntBits(nx + 0.5f);
			v[o + 2] = Float.floatToRawIntBits(nz + 0.5f);
		}
	}

	private static void spinX(int[] v, int deg) {
		for (int i = 0; i < 4; i++) {
			int o = i * 8;
			if (o + 2 >= v.length) {
				return;
			}
			float y = Float.intBitsToFloat(v[o + 1]) - 0.5f;
			float z = Float.intBitsToFloat(v[o + 2]) - 0.5f;
			float ny = y;
			float nz = z;
			if (deg == 90) {
				ny = z;
				nz = -y;
			} else if (deg == 270) {
				ny = -z;
				nz = y;
			} else if (deg == 180) {
				ny = -y;
				nz = -z;
			}
			v[o + 1] = Float.floatToRawIntBits(ny + 0.5f);
			v[o + 2] = Float.floatToRawIntBits(nz + 0.5f);
		}
	}

	private static void add(List<BakedQuad> out, List<BakedQuad> part, HashSet<Integer> seen) {
		if (part == null || part.isEmpty()) {
			return;
		}
		for (int i = 0; i < part.size() && out.size() < QUAD_CAP; i++) {
			BakedQuad quad = part.get(i);
			if (quad == null || missing(quad)) {
				continue;
			}
			int key = quadKey(quad);
			if (!seen.add(key)) {
				continue;
			}
			out.add(quad);
		}
	}

	private static int quadKey(BakedQuad quad) {
		int[] v = quad.getVertices();
		if (v == null) {
			return 0;
		}
		int h = 1;
		int n = Math.min(4, v.length / 8);
		for (int i = 0; i < n; i++) {
			int x = Math.round(Float.intBitsToFloat(v[i * 8]) * 32f);
			int y = Math.round(Float.intBitsToFloat(v[i * 8 + 1]) * 32f);
			int z = Math.round(Float.intBitsToFloat(v[i * 8 + 2]) * 32f);
			h = h * 31 + x + y * 17 + z * 131;
		}
		return h;
	}

	private static boolean usable(List<BakedQuad> quads) {
		if (quads == null || quads.isEmpty()) {
			return false;
		}
		for (int i = 0; i < quads.size(); i++) {
			if (!missing(quads.get(i))) {
				return true;
			}
		}
		return false;
	}

	private static boolean missing(BakedQuad quad) {
		if (quad == null || quad.getSprite() == null) {
			return true;
		}
		try {
			ResourceLocation name = quad.getSprite().contents().name();
			return name != null && "missingno".equals(name.getPath());
		} catch (Throwable ignored) {
			return true;
		}
	}

	private static boolean plainCube(List<BakedQuad> quads) {
		if (quads == null || quads.isEmpty() || quads.size() > 6) {
			return false;
		}
		float minX = 99f;
		float minY = 99f;
		float minZ = 99f;
		float maxX = -99f;
		float maxY = -99f;
		float maxZ = -99f;
		for (int q = 0; q < quads.size(); q++) {
			int[] v = quads.get(q).getVertices();
			if (v == null || v.length < 32) {
				return false;
			}
			for (int i = 0; i < 4; i++) {
				float x = Float.intBitsToFloat(v[i * 8]);
				float y = Float.intBitsToFloat(v[i * 8 + 1]);
				float z = Float.intBitsToFloat(v[i * 8 + 2]);
				if (x < -0.02f || x > 1.02f || y < -0.02f || y > 1.02f || z < -0.02f || z > 1.02f) {
					return false;
				}
				if (inside(x) || inside(y) || inside(z)) {
					return false;
				}
				minX = Math.min(minX, x);
				minY = Math.min(minY, y);
				minZ = Math.min(minZ, z);
				maxX = Math.max(maxX, x);
				maxY = Math.max(maxY, y);
				maxZ = Math.max(maxZ, z);
			}
		}
		return minX < 0.08f && maxX > 0.92f && minY < 0.08f && maxY > 0.92f && minZ < 0.08f && maxZ > 0.92f;
	}

	private static boolean inside(float v) {
		return v > 0.08f && v < 0.92f;
	}

	private static boolean partial(BlockState state, int[] scratch) {
		int n = DsFigurineShape.boxes(state, ZERO, scratch);
		return n != 1 || scratch[0] != DsFigurineShape.FULL;
	}

	private static int facesOf(BufferBuilder buf, HashSet<Long> shadow, List<BakedQuad> quads,
			float rx, float ry, float rz, float pix, float ox, float oz, int r, int g, int b,
			boolean perQuad, HashMap<TextureAtlasSprite, Integer> sprites, boolean geometric) {
		int wrote = 0;
		int limit = Math.min(quads.size(), QUAD_CAP);
		for (int q = 0; q < limit && wrote < QUAD_CAP; q++) {
			BakedQuad quad = quads.get(q);
			if (missing(quad)) {
				continue;
			}
			int[] v = quad.getVertices();
			if (v == null || v.length < 32) {
				continue;
			}
			float x1 = Float.intBitsToFloat(v[0]);
			float y1 = Float.intBitsToFloat(v[1]);
			float z1 = Float.intBitsToFloat(v[2]);
			float x2 = Float.intBitsToFloat(v[8]);
			float y2 = Float.intBitsToFloat(v[9]);
			float z2 = Float.intBitsToFloat(v[10]);
			float x3 = Float.intBitsToFloat(v[16]);
			float y3 = Float.intBitsToFloat(v[17]);
			float z3 = Float.intBitsToFloat(v[18]);
			float x4 = Float.intBitsToFloat(v[24]);
			float y4 = Float.intBitsToFloat(v[25]);
			float z4 = Float.intBitsToFloat(v[26]);
			if (!finite(x1, y1, z1) || !finite(x2, y2, z2) || !finite(x3, y3, z3) || !finite(x4, y4, z4)) {
				continue;
			}
			int cr = r;
			int cg = g;
			int cb = b;
			if (perQuad) {
				int tint = spriteColor(sprites, quad.getSprite(), (r << 16) | (g << 8) | b);
				cr = (tint >> 16) & 255;
				cg = (tint >> 8) & 255;
				cb = tint & 255;
			}
			float mul = shadeOf(geometric ? null : quad.getDirection(), x1, y1, z1, x2, y2, z2, x3, y3, z3);
			int sr = DsFigurineMeshes.shade(cr, mul);
			int sg = DsFigurineMeshes.shade(cg, mul);
			int sb = DsFigurineMeshes.shade(cb, mul);
			int holes = openLattice(buf, v, quad.getSprite(), rx, ry, rz, pix, ox, oz, sr, sg, sb);
			if (holes >= 0) {
				wrote += holes;
				if (holes > 0) {
					float minX = Math.min(Math.min(x1, x2), Math.min(x3, x4));
					float maxX = Math.max(Math.max(x1, x2), Math.max(x3, x4));
					float minZ = Math.min(Math.min(z1, z2), Math.min(z3, z4));
					float maxZ = Math.max(Math.max(z1, z2), Math.max(z3, z4));
					DsFigurineMeshes.coverShadow(shadow, rx + minX, rz + minZ, rx + maxX, rz + maxZ);
				}
				continue;
			}
			DsFigurineMeshes.quad(buf,
					world(rx, x1, ox, pix), worldY(ry, y1, pix), world(rz, z1, oz, pix),
					world(rx, x2, ox, pix), worldY(ry, y2, pix), world(rz, z2, oz, pix),
					world(rx, x3, ox, pix), worldY(ry, y3, pix), world(rz, z3, oz, pix),
					world(rx, x4, ox, pix), worldY(ry, y4, pix), world(rz, z4, oz, pix),
					sr, sg, sb);
			float minX = Math.min(Math.min(x1, x2), Math.min(x3, x4));
			float maxX = Math.max(Math.max(x1, x2), Math.max(x3, x4));
			float minZ = Math.min(Math.min(z1, z2), Math.min(z3, z4));
			float maxZ = Math.max(Math.max(z1, z2), Math.max(z3, z4));
			DsFigurineMeshes.coverShadow(shadow, rx + minX, rz + minZ, rx + maxX, rz + maxZ);
			wrote++;
		}
		return wrote;
	}

	/** 大面上贴图有镂空时，按贴图透明度拆开。细杆不动。返回 -1 表示整面照画。 */
	private static int openLattice(BufferBuilder buf, int[] v, TextureAtlasSprite sprite,
			float rx, float ry, float rz, float pix, float ox, float oz, int sr, int sg, int sb) {
		if (sprite == null || v == null || v.length < 32) {
			return -1;
		}
		int w;
		int h;
		try {
			if (sprite.contents() == null) {
				return -1;
			}
			w = sprite.contents().width();
			h = sprite.contents().height();
		} catch (Throwable ignored) {
			return -1;
		}
		if (w < 8 || h < 8) {
			return -1;
		}
		float u0 = sprite.getU0();
		float v0 = sprite.getV0();
		float du = sprite.getU1() - u0;
		float dv = sprite.getV1() - v0;
		if (Math.abs(du) < 1.0e-6f || Math.abs(dv) < 1.0e-6f) {
			return -1;
		}
		float[] xs = new float[4];
		float[] ys = new float[4];
		float[] zs = new float[4];
		float[] us = new float[4];
		float[] vs = new float[4];
		float minX = 99f;
		float minY = 99f;
		float minZ = 99f;
		float maxX = -99f;
		float maxY = -99f;
		float maxZ = -99f;
		for (int i = 0; i < 4; i++) {
			xs[i] = Float.intBitsToFloat(v[i * 8]);
			ys[i] = Float.intBitsToFloat(v[i * 8 + 1]);
			zs[i] = Float.intBitsToFloat(v[i * 8 + 2]);
			us[i] = Float.intBitsToFloat(v[i * 8 + 4]);
			vs[i] = Float.intBitsToFloat(v[i * 8 + 5]);
			minX = Math.min(minX, xs[i]);
			minY = Math.min(minY, ys[i]);
			minZ = Math.min(minZ, zs[i]);
			maxX = Math.max(maxX, xs[i]);
			maxY = Math.max(maxY, ys[i]);
			maxZ = Math.max(maxZ, zs[i]);
		}
		int broad = 0;
		if (maxX - minX > 0.45f) {
			broad++;
		}
		if (maxY - minY > 0.45f) {
			broad++;
		}
		if (maxZ - minZ > 0.45f) {
			broad++;
		}
		if (broad < 2) {
			return -1;
		}
		final int n = 8;
		long mask = 0L;
		int opaque = 0;
		try {
			for (int j = 0; j < n; j++) {
				for (int i = 0; i < n; i++) {
					float s = (i + 0.5f) / n;
					float t = (j + 0.5f) / n;
					int px = Math.round((lerp(s, t, us) - u0) / du * (w - 1));
					int py = Math.round((lerp(s, t, vs) - v0) / dv * (h - 1));
					if (px < 0) {
						px = 0;
					} else if (px >= w) {
						px = w - 1;
					}
					if (py < 0) {
						py = 0;
					} else if (py >= h) {
						py = h - 1;
					}
					int a = (sprite.getPixelRGBA(0, px, py) >>> 24) & 255;
					if (a >= 16) {
						mask |= 1L << (j * n + i);
						opaque++;
					}
				}
			}
		} catch (Throwable ignored) {
			return -1;
		}
		if (opaque == 0) {
			return 0;
		}
		if (opaque >= 58) {
			return -1;
		}
		int wrote = 0;
		for (int j = 0; j < n; j++) {
			for (int i = 0; i < n; i++) {
				if ((mask & (1L << (j * n + i))) == 0L) {
					continue;
				}
				float s0 = i / (float) n;
				float s1 = (i + 1) / (float) n;
				float t0 = j / (float) n;
				float t1 = (j + 1) / (float) n;
				DsFigurineMeshes.quad(buf,
						world(rx, lerp(s0, t0, xs), ox, pix), worldY(ry, lerp(s0, t0, ys), pix), world(rz, lerp(s0, t0, zs), oz, pix),
						world(rx, lerp(s1, t0, xs), ox, pix), worldY(ry, lerp(s1, t0, ys), pix), world(rz, lerp(s1, t0, zs), oz, pix),
						world(rx, lerp(s1, t1, xs), ox, pix), worldY(ry, lerp(s1, t1, ys), pix), world(rz, lerp(s1, t1, zs), oz, pix),
						world(rx, lerp(s0, t1, xs), ox, pix), worldY(ry, lerp(s0, t1, ys), pix), world(rz, lerp(s0, t1, zs), oz, pix),
						sr, sg, sb);
				wrote++;
			}
		}
		return wrote;
	}

	private static float lerp(float s, float t, float[] p) {
		float a = p[0] + (p[1] - p[0]) * s;
		float b = p[3] + (p[2] - p[3]) * s;
		return a + (b - a) * t;
	}

	private static float shadeOf(Direction dir, float x1, float y1, float z1, float x2, float y2, float z2,
			float x3, float y3, float z3) {
		if (dir == Direction.DOWN) {
			return 0.50f;
		}
		if (dir == Direction.UP) {
			return 1.0f;
		}
		if (dir == Direction.NORTH || dir == Direction.SOUTH) {
			return 0.80f;
		}
		if (dir == Direction.EAST || dir == Direction.WEST) {
			return 0.60f;
		}
		float ax = x2 - x1;
		float ay = y2 - y1;
		float az = z2 - z1;
		float bx = x3 - x1;
		float by = y3 - y1;
		float bz = z3 - z1;
		float nx = ay * bz - az * by;
		float ny = az * bx - ax * bz;
		float nz = ax * by - ay * bx;
		if (ny < -0.5f) {
			return 0.50f;
		}
		if (ny > 0.5f) {
			return 1.0f;
		}
		if (Math.abs(nz) >= Math.abs(nx)) {
			return 0.80f;
		}
		return 0.60f;
	}

	private static int boxes(BufferBuilder buf, HashSet<Long> shadow, BlockState state, int[] scratch,
			float rx, float ry, float rz, float pix, float ox, float oz, int r, int g, int b) {
		int n = DsFigurineShape.boxes(state, ZERO, scratch);
		if (n < 1) {
			return 0;
		}
		float unit = 1.0f / DsFigurineShape.UNIT;
		int faces = 0;
		for (int i = 0; i < n; i++) {
			int e = scratch[i];
			float x0 = rx + DsFigurineShape.ox(e) * unit;
			float y0 = ry + DsFigurineShape.oy(e) * unit;
			float z0 = rz + DsFigurineShape.oz(e) * unit;
			float sx = DsFigurineShape.sx(e) * unit;
			float sy = DsFigurineShape.sy(e) * unit;
			float sz = DsFigurineShape.sz(e) * unit;
			DsFigurineMeshes.box(buf, (x0 - ox) * pix, y0 * pix, (z0 - oz) * pix, sx * pix, sy * pix, sz * pix, r, g, b);
			DsFigurineMeshes.coverShadow(shadow, x0, z0, x0 + sx, z0 + sz);
			faces += 6;
		}
		return faces;
	}

	private static int color(Minecraft mc, HashMap<BlockState, Integer> cache, BlockState state) {
		Integer have = cache.get(state);
		if (have != null) {
			return have;
		}
		int rgb = sample(mc, state);
		if (rgb == 0) {
			rgb = mapColor(state);
		}
		rgb = stretchGray(rgb);
		cache.put(state, rgb);
		return rgb;
	}

	private static int spriteColor(HashMap<TextureAtlasSprite, Integer> cache, TextureAtlasSprite sprite, int fallback) {
		if (sprite == null) {
			return fallback;
		}
		Integer have = cache.get(sprite);
		if (have != null) {
			return have;
		}
		int rgb = averageSprite(sprite);
		if (rgb == 0) {
			rgb = fallback;
		} else {
			rgb = stretchGray(rgb);
		}
		cache.put(sprite, rgb);
		return rgb;
	}

	private static int averageSprite(TextureAtlasSprite sprite) {
		try {
			if (sprite.contents() == null) {
				return 0;
			}
			ResourceLocation name = sprite.contents().name();
			if (name != null && "missingno".equals(name.getPath())) {
				return 0;
			}
			int w = sprite.contents().width();
			int h = sprite.contents().height();
			if (w <= 0 || h <= 0) {
				return 0;
			}
			int step = Math.max(1, Math.min(w, h) / 16);
			long r = 0;
			long g = 0;
			long b = 0;
			long n = 0;
			for (int y = 0; y < h; y += step) {
				for (int x = 0; x < w; x += step) {
					int abgr = sprite.getPixelRGBA(0, x, y);
					int a = (abgr >>> 24) & 255;
					if (a < 16) {
						continue;
					}
					r += abgr & 255;
					g += (abgr >>> 8) & 255;
					b += (abgr >>> 16) & 255;
					n++;
				}
			}
			if (n <= 0) {
				return 0;
			}
			return (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
		} catch (Throwable ignored) {
			return 0;
		}
	}

	private static int sample(Minecraft mc, BlockState state) {
		try {
			if (mc.getBlockRenderer() == null) {
				return 0;
			}
			BakedModel model = mc.getBlockRenderer().getBlockModel(state);
			if (model == null) {
				return 0;
			}
			TextureAtlasSprite sprite = model.getParticleIcon();
			if (sprite == null || sprite.contents() == null) {
				return 0;
			}
			ResourceLocation name = sprite.contents().name();
			if (name != null && "missingno".equals(name.getPath())) {
				return 0;
			}
			int w = sprite.contents().width();
			int h = sprite.contents().height();
			if (w <= 0 || h <= 0) {
				return 0;
			}
			int step = Math.max(1, Math.min(w, h) / 16);
			long r = 0;
			long g = 0;
			long b = 0;
			long n = 0;
			for (int y = 0; y < h; y += step) {
				for (int x = 0; x < w; x += step) {
					int abgr = sprite.getPixelRGBA(0, x, y);
					int a = (abgr >>> 24) & 255;
					if (a < 16) {
						continue;
					}
					r += abgr & 255;
					g += (abgr >>> 8) & 255;
					b += (abgr >>> 16) & 255;
					n++;
				}
			}
			if (n <= 0) {
				return 0;
			}
			return (int) ((r / n) << 16 | (g / n) << 8 | (b / n));
		} catch (Throwable ignored) {
			return 0;
		}
	}

	private static int mapColor(BlockState state) {
		try {
			int col = state.getMapColor(EmptyBlockGetter.INSTANCE, ZERO).col & 0xFFFFFF;
			return col == 0 ? 0x8E8E8E : col;
		} catch (Throwable ignored) {
			return 0x8E8E8E;
		}
	}

	/** 只把浅灰往两边拉开。深色金属保持原色。 */
	static int stretchGray(int rgb) {
		int r = (rgb >> 16) & 255;
		int g = (rgb >> 8) & 255;
		int b = rgb & 255;
		int max = Math.max(r, Math.max(g, b));
		int min = Math.min(r, Math.min(g, b));
		if (max < 1) {
			return 0x8E8E8E;
		}
		if ((max - min) / (float) max > 0.22f) {
			return (r << 16) | (g << 8) | b;
		}
		float y = 0.299f * r + 0.587f * g + 0.114f * b;
		if (y < 96f || y > 205f) {
			return (r << 16) | (g << 8) | b;
		}
		float y2 = 150f + (y - 150f) * 2.2f;
		if (y2 < 28f) {
			y2 = 28f;
		}
		if (y2 > 242f) {
			y2 = 242f;
		}
		if (y < 1f) {
			return (r << 16) | (g << 8) | b;
		}
		float scale = y2 / y;
		r = clamp((int) (r * scale + 0.5f));
		g = clamp((int) (g * scale + 0.5f));
		b = clamp((int) (b * scale + 0.5f));
		return (r << 16) | (g << 8) | b;
	}

	private static int clamp(int v) {
		if (v < 0) {
			return 0;
		}
		return v > 255 ? 255 : v;
	}

	private static boolean finite(float x, float y, float z) {
		return Float.isFinite(x) && Float.isFinite(y) && Float.isFinite(z);
	}

	private static float world(float cell, float local, float center, float pix) {
		return (cell + local - center) * pix;
	}

	private static float worldY(float cell, float local, float pix) {
		return (cell + local) * pix;
	}
}
