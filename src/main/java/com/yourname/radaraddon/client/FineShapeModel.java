package com.yourname.radaraddon.client;

import com.yourname.radaraddon.art.FineShapeBlockEntity;
import com.yourname.radaraddon.art.FineShapeParts;
import com.yourname.radaraddon.art.FineShapeSnapshot;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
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
import net.minecraftforge.client.model.IDynamicBakedModel;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.client.model.pipeline.QuadBakingVertexConsumer;

/**
 * VART-1 精细伪装块的模型（客户端）：从方块实体取 {@link FineShapeSnapshot}，用材质方块各朝向的贴图把零件的每个面烘焙成面片
 * （三角面重复末点）；贴图坐标按面主法向的平面投影（1 px = 1 贴图像素）。按快照缓存。没有数据（物品栏、未同步）时退回
 * 方块自己的基础模型。所有面都不按邻居剔除（形状不一定贴格面）。顶层类。
 */
public final class FineShapeModel implements IDynamicBakedModel {
	public static final ModelProperty<FineShapeSnapshot> DATA = new ModelProperty<>();
	private static final Map<FineShapeSnapshot, List<BakedQuad>> CACHE = new ConcurrentHashMap<>();
	private static final int CACHE_MAX = 8192;

	private final BakedModel base;

	public FineShapeModel(BakedModel base) {
		this.base = base;
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
		if (level != null && level.getBlockEntity(pos) instanceof FineShapeBlockEntity be) {
			return data.derive().with(DATA, be.snapshot()).build();
		}
		return data;
	}

	@Override
	public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource rand, ModelData data, RenderType renderType) {
		FineShapeSnapshot snap = data.get(DATA);
		if (snap == null) {
			return base.getQuads(state, side, rand, data, renderType);
		}
		if (side != null) {
			return List.of();
		}
		if (renderType != null && !materialTypes(snap, rand).contains(renderType)) {
			return List.of();
		}
		List<BakedQuad> q = CACHE.get(snap);
		if (q == null) {
			if (CACHE.size() > CACHE_MAX) {
				CACHE.clear();
			}
			q = bake(snap);
			CACHE.put(snap, q);
		}
		return q;
	}

	/** 资源重载时清缓存（贴图集换了，旧面片的贴图失效）。 */
	public static void clearCache() {
		CACHE.clear();
	}

	private static ChunkRenderTypeSet materialTypes(FineShapeSnapshot snap, RandomSource rand) {
		BakedModel m = Minecraft.getInstance().getBlockRenderer().getBlockModel(snap.material());
		return m.getRenderTypes(snap.material(), rand, ModelData.EMPTY);
	}

	@Override
	public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
		FineShapeSnapshot snap = data.get(DATA);
		return snap == null ? base.getRenderTypes(state, rand, data) : materialTypes(snap, rand);
	}

	private static List<BakedQuad> bake(FineShapeSnapshot snap) {
		BakedModel mm = Minecraft.getInstance().getBlockRenderer().getBlockModel(snap.material());
		Map<Direction, TextureAtlasSprite> sprites = new EnumMap<>(Direction.class);
		RandomSource r = RandomSource.create(42L);
		for (Direction d : Direction.values()) {
			List<BakedQuad> qs = mm.getQuads(snap.material(), d, r, ModelData.EMPTY, null);
			if (qs.isEmpty()) {
				for (BakedQuad bq : mm.getQuads(snap.material(), null, r, ModelData.EMPTY, null)) {
					if (bq.getDirection() == d) {
						qs = List.of(bq);
						break;
					}
				}
			}
			sprites.put(d, qs.isEmpty() ? mm.getParticleIcon(ModelData.EMPTY) : qs.get(0).getSprite());
		}
		int[] parts = snap.parts();
		int n = FineShapeParts.count(parts);
		List<BakedQuad> out = new ArrayList<>(n * 6);
		for (int i = 0; i < n; i++) {
			for (double[][] face : FineShapeParts.faces(parts, i)) {
				out.add(quad(face, sprites));
			}
		}
		return List.copyOf(out);
	}

	private static BakedQuad quad(double[][] face, Map<Direction, TextureAtlasSprite> sprites) {
		double[] n = FineShapeParts.normal(face);
		Direction dir = Direction.getNearest((float) n[0], (float) n[1], (float) n[2]);
		TextureAtlasSprite sprite = sprites.get(dir);
		QuadBakingVertexConsumer.Buffered qb = new QuadBakingVertexConsumer.Buffered();
		qb.setSprite(sprite);
		qb.setDirection(dir);
		qb.setTintIndex(-1);
		qb.setShade(true);
		for (int k = 0; k < 4; k++) {
			double[] p = face[Math.min(k, face.length - 1)];
			float u;
			float v;
			switch (dir.getAxis()) {
				case X -> {
					u = (float) (p[2] * 16);
					v = (float) (16 - p[1] * 16);
				}
				case Z -> {
					u = (float) (p[0] * 16);
					v = (float) (16 - p[1] * 16);
				}
				default -> {
					u = (float) (p[0] * 16);
					v = (float) (p[2] * 16);
				}
			}
			qb.vertex(p[0], p[1], p[2]);
			qb.color(255, 255, 255, 255);
			qb.uv(sprite.getU(u), sprite.getV(v));
			qb.uv2(0, 0);
			qb.normal((float) n[0], (float) n[1], (float) n[2]);
			qb.endVertex();
		}
		return qb.getQuad();
	}

	@Override
	public boolean useAmbientOcclusion() {
		return true;
	}

	@Override
	public boolean isGui3d() {
		return base.isGui3d();
	}

	@Override
	public boolean usesBlockLight() {
		return base.usesBlockLight();
	}

	@Override
	public boolean isCustomRenderer() {
		return false;
	}

	@Override
	public TextureAtlasSprite getParticleIcon() {
		return base.getParticleIcon();
	}

	@Override
	public TextureAtlasSprite getParticleIcon(ModelData data) {
		FineShapeSnapshot snap = data.get(DATA);
		if (snap == null) {
			return base.getParticleIcon();
		}
		return Minecraft.getInstance().getBlockRenderer().getBlockModel(snap.material()).getParticleIcon(ModelData.EMPTY);
	}

	@Override
	public ItemOverrides getOverrides() {
		return base.getOverrides();
	}

	@Override
	public ItemTransforms getTransforms() {
		return base.getTransforms();
	}
}
