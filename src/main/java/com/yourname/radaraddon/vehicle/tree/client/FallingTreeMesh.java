package com.yourname.radaraddon.vehicle.tree.client;

import com.yourname.radaraddon.vehicle.tree.FallingTreeEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.ChunkRenderTypeSet;
import net.minecraftforge.client.RenderTypeHelper;
import net.minecraftforge.client.model.data.ModelData;

/**
 * TC-1 倒下的树的客户端网格（顶层类）：第一次画时从快照建一次，缓存在实体上（{@link FallingTreeEntity#clientMesh}）。
 * <ul>
 *   <li>每格方块照原版方块模型取面（渲染类型按 Forge 的"移动方块"类型，与原版下落方块同一路：光影包照常处理）；</li>
 *   <li>剔除：四面八方都被快照里的格包住的格整格不画（树冠内部）；某面贴着快照里的不透明整格（树干之间）的那面不画；</li>
 *   <li>颜色：要染色的面（树叶）按原来那格的生物群系颜色算一次。</li>
 * </ul>
 * 每帧（{@link FallingTreeRenderer}）只做"整棵树转一个角度 + 每格平移 + 批量提交"，不再碰方块模型。一棵大橡树约 1–2 千个面。
 */
public final class FallingTreeMesh {
	/** 统计：建网格累计耗时 ns、次数（性能排查）。 */
	public static long buildNanos, builds;
	public final FallingTreeMeshLayer[] layers;
	/** 面总数（统计）。 */
	public final int quadCount;
	/** 最高一格的相对高度（光照插值）。 */
	public final int topRelY;

	private FallingTreeMesh(FallingTreeMeshLayer[] layers, int quadCount, int topRelY) {
		this.layers = layers;
		this.quadCount = quadCount;
		this.topRelY = topRelY;
	}

	/** 取缓存，没有就建。 */
	public static FallingTreeMesh of(FallingTreeEntity e) {
		if (e.clientMesh instanceof FallingTreeMesh m) return m;
		long t0 = System.nanoTime();
		FallingTreeMesh m = build(e);
		buildNanos += System.nanoTime() - t0;
		builds++;
		e.clientMesh = m;
		return m;
	}

	private static long key(int x, int y, int z) {
		return ((long) (x + 512) << 20) | ((long) (y + 512) << 10) | (z + 512);
	}

	static FallingTreeMesh build(FallingTreeEntity e) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		int n = e.cellCount();
		Map<Long, Integer> at = new HashMap<>(n * 2);
		int top = 0;
		for (int i = 0; i < n; i++) {
			at.put(key(e.relX(i), e.relY(i), e.relZ(i)), i);
			top = Math.max(top, e.relY(i));
		}
		Map<RenderType, List<Object[]>> byType = new LinkedHashMap<>();
		RandomSource rand = RandomSource.create();
		BlockPos o = e.origin();
		int quads = 0;
		for (int i = 0; i < n; i++) {
			BlockState st = e.state(i);
			if (st.getRenderShape() != RenderShape.MODEL) continue;
			int x = e.relX(i), y = e.relY(i), z = e.relZ(i);
			boolean buried = true;
			for (Direction d : Direction.values()) {
				if (!at.containsKey(key(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()))) {
					buried = false;
					break;
				}
			}
			if (buried) continue;
			BlockPos was = o.offset(x, y, z);
			long seed = st.getSeed(was);
			BakedModel model = mc.getBlockRenderer().getBlockModel(st);
			rand.setSeed(seed);
			ChunkRenderTypeSet types = model.getRenderTypes(st, rand, ModelData.EMPTY);
			for (RenderType rt : types) {
				RenderType moving = RenderTypeHelper.getMovingBlockRenderType(rt);
				List<Object[]> list = byType.computeIfAbsent(moving, k -> new ArrayList<>());
				for (int f = 0; f <= 6; f++) {
					Direction side = f < 6 ? Direction.values()[f] : null;
					if (side != null) {
						Integer nb = at.get(key(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ()));
						if (nb != null && e.state(nb).isSolidRender(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) continue;
					}
					rand.setSeed(seed);
					for (BakedQuad q : model.getQuads(st, side, rand, ModelData.EMPTY, rt)) {
						float r = 1f, g = 1f, b = 1f;
						if (q.isTinted() && level != null) {
							int c = mc.getBlockColors().getColor(st, level, was, q.getTintIndex());
							if (c != -1) {
								r = (c >> 16 & 255) / 255f;
								g = (c >> 8 & 255) / 255f;
								b = (c & 255) / 255f;
							}
						}
						float shade = level != null ? level.getShade(q.getDirection(), q.isShade()) : 1f;
						list.add(new Object[]{q, i, new float[]{r, g, b, shade}});
						quads++;
					}
				}
			}
		}
		List<FallingTreeMeshLayer> layers = new ArrayList<>();
		for (Map.Entry<RenderType, List<Object[]>> en : byType.entrySet()) {
			List<Object[]> l = en.getValue();
			if (l.isEmpty()) continue;
			BakedQuad[] qs = new BakedQuad[l.size()];
			int[] cell = new int[l.size()];
			float[] col = new float[l.size() * 4];
			for (int k = 0; k < l.size(); k++) {
				Object[] a = l.get(k);
				qs[k] = (BakedQuad) a[0];
				cell[k] = (Integer) a[1];
				System.arraycopy((float[]) a[2], 0, col, k * 4, 4);
			}
			layers.add(new FallingTreeMeshLayer(en.getKey(), qs, cell, col));
		}
		return new FallingTreeMesh(layers.toArray(new FallingTreeMeshLayer[0]), quads, top);
	}
}
