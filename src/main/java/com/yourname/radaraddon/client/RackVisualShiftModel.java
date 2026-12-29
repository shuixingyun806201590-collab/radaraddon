package com.yourname.radaraddon.client;

import com.yourname.radaraddon.aam.RackVisualShift;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 按 {@link RackVisualShift} 平移挂架烘焙模型。独立顶层类。
 */
public final class RackVisualShiftModel implements BakedModel {

	public static final ModelProperty<Integer> PACKED = new ModelProperty<>();

	private static final ThreadLocal<ArrayDeque<BlockPos>> MESHING = ThreadLocal.withInitial(ArrayDeque::new);

	// Decoration rotation mixins read the upper byte of PACKED. Keep fractional mount data private.
	private static final ModelProperty<Integer> PRECISE = new ModelProperty<>();
	private final BakedModel inner;
	private final boolean precise;

	public static void pushPos(@Nullable BlockPos pos) {
		if (pos != null) {
			MESHING.get().push(pos.immutable());
		}
	}

	public static void popPos() {
		ArrayDeque<BlockPos> s = MESHING.get();
		if (!s.isEmpty()) {
			s.pop();
		}
	}

	public RackVisualShiftModel(BakedModel inner) {
		this(inner, false);
	}

	public RackVisualShiftModel(BakedModel inner, boolean precise) {
		this.inner = inner;
		this.precise = precise;
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData tileData) {
		ModelData innerData = inner.getModelData(level, pos, state, tileData);
		int packed = RackVisualShift.cachedPacked(pos);
		if (packed == 0) {
			return innerData;
		}
		if (innerData == null || innerData == ModelData.EMPTY) {
			return ModelData.builder().with(precise ? PRECISE : PACKED, packed).build();
		}
		return innerData.derive().with(precise ? PRECISE : PACKED, packed).build();
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
		return getQuads(state, side, rand, ModelData.EMPTY, null);
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
			ModelData data, @Nullable RenderType type) {
		int packed = packedOf(data);
		if (packed == 0) {
			ArrayDeque<BlockPos> s = MESHING.get();
			if (!s.isEmpty()) {
				packed = RackVisualShift.cachedPacked(s.peek());
			}
		}
		List<BakedQuad> src = source(state, side, rand, data, type, packed);
		if (packed == 0 || src == null || src.isEmpty()) {
			return src;
		}
		if (!precise) packed &= 0x00ffffff;
		float dx = RackVisualShift.pixelX(packed) / 16.0f;
		float dy = RackVisualShift.pixelY(packed) / 16.0f;
		float dz = RackVisualShift.pixelZ(packed) / 16.0f;
		List<BakedQuad> out = new ArrayList<>(src.size());
		for (BakedQuad q : src) {
			out.add(shift(q, dx, dy, dz));
		}
		return out;
	}

	private List<BakedQuad> source(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
			ModelData data, @Nullable RenderType type, int packed) {
		if (packed == 0) {
			return inner.getQuads(state, side, rand, data, type);
		}
		if (side != null) {
			return List.of();
		}
		List<BakedQuad> all = new ArrayList<>();
		all.addAll(inner.getQuads(state, null, rand, data, type));
		for (Direction d : Direction.values()) {
			all.addAll(inner.getQuads(state, d, rand, data, type));
		}
		return all;
	}

	private int packedOf(@Nullable ModelData data) {
		if (data == null) {
			return 0;
		}
		Integer v = data.get(precise ? PRECISE : PACKED);
		return v == null ? 0 : v;
	}

	private static BakedQuad shift(BakedQuad q, float dx, float dy, float dz) {
		int[] v = q.getVertices().clone();
		for (int i = 0; i < 4; i++) {
			int o = i * 8;
			if (dx != 0f) {
				v[o] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o]) + dx);
			}
			if (dy != 0f) {
				v[o + 1] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 1]) + dy);
			}
			if (dz != 0f) {
				v[o + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(v[o + 2]) + dz);
			}
		}
		return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade());
	}

	@Override
	public boolean useAmbientOcclusion() {
		return inner.useAmbientOcclusion();
	}

	@Override
	public boolean isGui3d() {
		return inner.isGui3d();
	}

	@Override
	public boolean usesBlockLight() {
		return inner.usesBlockLight();
	}

	@Override
	public boolean isCustomRenderer() {
		return inner.isCustomRenderer();
	}

	@Override
	public TextureAtlasSprite getParticleIcon() {
		return inner.getParticleIcon();
	}

	@Override
	public ItemOverrides getOverrides() {
		return inner.getOverrides();
	}

	@Override
	public ItemTransforms getTransforms() {
		return inner.getTransforms();
	}

	@Override
	public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
		return inner.getRenderTypes(state, rand, data);
	}
}
