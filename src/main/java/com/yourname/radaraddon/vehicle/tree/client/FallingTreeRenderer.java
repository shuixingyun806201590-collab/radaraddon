package com.yourname.radaraddon.vehicle.tree.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.vehicle.tree.FallingTreeEntity;
import com.yourname.radaraddon.vehicle.tree.TreeFallSim;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.model.data.ModelData;
import org.joml.Vector3f;

/**
 * TC-1 倒下的树（顶层类，客户端）：整棵树一个实体、一份缓存网格（{@link FallingTreeMesh}），每帧绕支点转当前角度、整批提交
 * （每种渲染类型取一次缓冲，按格平移后逐面写顶点；不建实体、不逐格调方块渲染器）。光照：沿树高取三处（树根 / 中段 / 树梢转到当前位置）
 * 的世界光照，按格高度选最近一处。另画砸地甩出的碎片（{@link FallingTreeDebris}）。
 */
public class FallingTreeRenderer extends EntityRenderer<FallingTreeEntity> {
	/** 统计（台架 / 性能排查）：累计渲染耗时 ns、调用次数、提交面数。 */
	public static long statNanos, statCalls, statQuads;

	public FallingTreeRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		this.shadowRadius = 0f;
	}

	@Override
	public void render(FallingTreeEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int packedLight) {
		if (e.cellCount() == 0) return;
		long t0 = System.nanoTime();
		FallingTreeMesh mesh = FallingTreeMesh.of(e);
		TreeFallSim sim = e.sim();
		double th = e.renderTheta(partial);
		BlockPos o = e.origin();
		// 三处光照：树根、中段、树梢（转到当前角度）
		int[] lights = new int[3];
		double[] p = new double[3];
		int topCell = 0;
		for (int i = 0; i < e.cellCount(); i++) if (e.relY(i) > e.relY(topCell)) topCell = i;
		sim.at(topCell, th, p);
		for (int k = 0; k < 3; k++) {
			double f = k / 2.0;
			double x = o.getX() + e.pivotX() + (p[0] - e.pivotX()) * f, y = o.getY() + e.pivotY() + 0.5 + (p[1] - e.pivotY()) * f;
			double z = o.getZ() + e.pivotZ() + (p[2] - e.pivotZ()) * f;
			lights[k] = LevelRenderer.getLightColor(e.level(), BlockPos.containing(x, y, z));
		}
		int top = Math.max(1, mesh.topRelY);
		pose.pushPose();
		// 实体位置 = 支点；绕 (dz, 0, −dx) 转 θ（把竖直转向倒向）
		pose.mulPose(Axis.of(new Vector3f((float) e.dirZ(), 0f, (float) -e.dirX())).rotation((float) th));
		float[] bright = new float[4];
		int[] lit = new int[4];
		for (FallingTreeMeshLayer layer : mesh.layers) {
			VertexConsumer vc = buffers.getBuffer(layer.type);
			int cur = -1;
			for (int k = 0; k < layer.quads.length; k++) {
				int c = layer.cell[k];
				if (c != cur) {
					if (cur >= 0) pose.popPose();
					pose.pushPose();
					pose.translate(e.relX(c) - e.pivotX(), e.relY(c) - e.pivotY(), e.relZ(c) - e.pivotZ());
					cur = c;
					int li = Mth.clamp((int) Math.round(2.0 * e.relY(c) / top), 0, 2);
					java.util.Arrays.fill(lit, lights[li]);
				}
				float s = layer.color[k * 4 + 3];
				java.util.Arrays.fill(bright, s);
				vc.putBulkData(pose.last(), layer.quads[k], bright, layer.color[k * 4], layer.color[k * 4 + 1], layer.color[k * 4 + 2], lit,
						OverlayTexture.NO_OVERLAY, false);
			}
			if (cur >= 0) pose.popPose();
		}
		pose.popPose();
		// 碎片（世界坐标，相对实体位置画）
		for (FallingTreeDebris d : FallingTreeFx.debris(e)) {
			double x = Mth.lerp(partial, d.px, d.x) - e.getX(), y = Mth.lerp(partial, d.py, d.y) - e.getY(), z = Mth.lerp(partial, d.pz, d.z) - e.getZ();
			float shrink = d.life < 10 ? Math.max(0f, (d.life - partial) / 10f) : 1f;
			float sc = d.scale * shrink;
			if (sc <= 0.01f) continue;
			pose.pushPose();
			pose.translate(x, y, z);
			pose.mulPose(Axis.of(new Vector3f(d.ax, d.ay, d.az)).rotationDegrees(Mth.lerp(partial, d.prevAngle, d.angle)));
			pose.scale(sc, sc, sc);
			pose.translate(-0.5, -0.5, -0.5);
			int light = LevelRenderer.getLightColor(e.level(), BlockPos.containing(Mth.lerp(partial, d.px, d.x), Mth.lerp(partial, d.py, d.y) + 0.3,
					Mth.lerp(partial, d.pz, d.z)));
			Minecraft.getInstance().getBlockRenderer().renderSingleBlock(d.state, pose, buffers, light, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
			pose.popPose();
		}
		statNanos += System.nanoTime() - t0;
		statCalls++;
		statQuads += mesh.quadCount;
	}

	@Override
	public ResourceLocation getTextureLocation(FallingTreeEntity e) {
		return TextureAtlas.LOCATION_BLOCKS;
	}
}
