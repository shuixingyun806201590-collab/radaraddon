package com.yourname.radaraddon.client;

import com.yourname.radaraddon.ordnance.OrdinanceBallisticPylonBlock;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 方块状态只有 x/y，缺的绕 Z 滚转在这里转顶点。独立顶层类。
 * 地板：夹爪原生朝 +X，躺平后会顶到格子上方，再下移 4px 对齐格顶碰撞箱。
 */
public final class OrdinancePylonRollModel implements BakedModel {

	/** 4px。只作用于 FACE=FLOOR，墙面/天花板不挪。 */
	private static final float FLOOR_DROP = 4f / 16f;

	private final BakedModel inner;

	public OrdinancePylonRollModel(BakedModel inner) {
		this.inner = inner;
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand) {
		return roll(inner.getQuads(state, query(state, side), rand), state);
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
			ModelData data, @Nullable RenderType type) {
		return roll(inner.getQuads(state, query(state, side), rand, data, type), state);
	}

	private static @Nullable Direction query(@Nullable BlockState state, @Nullable Direction side) {
		int steps = extraZSteps(state);
		if (side == null || steps == 0) {
			return side;
		}
		return rotZ(side, 4 - steps);
	}

	private static List<BakedQuad> roll(List<BakedQuad> src, @Nullable BlockState state) {
		int steps = extraZSteps(state);
		boolean drop = floorDrop(state);
		if ((steps == 0 && !drop) || src == null || src.isEmpty()) {
			return src;
		}
		List<BakedQuad> out = new ArrayList<>(src.size());
		for (BakedQuad q : src) {
			out.add(roll(q, steps, drop));
		}
		return out;
	}

	private static boolean floorDrop(@Nullable BlockState state) {
		return state != null
				&& state.hasProperty(FaceAttachedHorizontalDirectionalBlock.FACE)
				&& state.getValue(FaceAttachedHorizontalDirectionalBlock.FACE) == AttachFace.FLOOR;
	}

	private static int extraZSteps(@Nullable BlockState state) {
		int poseZ = 0;
		if (state != null && state.hasProperty(OrdinanceBallisticPylonBlock.POSE)) {
			poseZ = (state.getValue(OrdinanceBallisticPylonBlock.POSE) >> 4) & 3;
		}
		return (OrdinanceBallisticPylonBlock.bakedZSteps(state) + poseZ) & 3;
	}

	private static BakedQuad roll(BakedQuad q, int steps, boolean drop) {
		int[] v = q.getVertices().clone();
		for (int i = 0; i < 4; i++) {
			int o = i * 8;
			float x = Float.intBitsToFloat(v[o]);
			float y = Float.intBitsToFloat(v[o + 1]);
			float nx = x;
			float ny = y;
			for (int s = 0; s < steps; s++) {
				float rx = 1f - ny;
				float ry = nx;
				nx = rx;
				ny = ry;
			}
			if (drop) {
				ny -= FLOOR_DROP;
			}
			v[o] = Float.floatToRawIntBits(nx);
			v[o + 1] = Float.floatToRawIntBits(ny);
			int packed = v[o + 7];
			float nxx = ((byte) (packed & 0xFF)) / 127.0f;
			float nyy = ((byte) ((packed >> 8) & 0xFF)) / 127.0f;
			float nzz = ((byte) ((packed >> 16) & 0xFF)) / 127.0f;
			float cx = nxx;
			float cy = nyy;
			for (int s = 0; s < steps; s++) {
				float rx = -cy;
				float ry = cx;
				cx = rx;
				cy = ry;
			}
			int px = ((int) (cx * 127.0f)) & 0xFF;
			int py = ((int) (cy * 127.0f)) & 0xFF;
			int pz = ((int) (nzz * 127.0f)) & 0xFF;
			v[o + 7] = px | (py << 8) | (pz << 16) | (packed & 0xFF000000);
		}
		return new BakedQuad(v, q.getTintIndex(), rotZ(q.getDirection(), steps), q.getSprite(), q.isShade());
	}

	/** 绕 Z、右手、X 转向 Y：EAST→UP→WEST→DOWN。 */
	static Direction rotZ(Direction d, int steps) {
		steps &= 3;
		Direction cur = d;
		for (int i = 0; i < steps; i++) {
			cur = switch (cur) {
				case EAST -> Direction.UP;
				case UP -> Direction.WEST;
				case WEST -> Direction.DOWN;
				case DOWN -> Direction.EAST;
				default -> cur;
			};
		}
		return cur;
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
