package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.vehicle.wheel.GiantClientIndex;
import com.yourname.radaraddon.vehicle.wheel.GiantGeom;
import com.yourname.radaraddon.vehicle.wheel.GiantKind;
import com.yourname.radaraddon.vehicle.wheel.GiantLayout;
import com.yourname.radaraddon.vehicle.wheel.GiantParts;
import com.yourname.radaraddon.vehicle.wheel.GiantRoadBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackLoop;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * GT-1 巨型履带画面：
 * <ul>
 *   <li>成形（主动轮主块有 {@link GiantLayout}）：主块画整条——各部件（轮子按履带行驶距离转，负重轮 / 悬挂活塞杆按物理减震上下）+ 绕上去的履带板
 *       （环带 {@link TrackLoop#ofCircles}，同 art/track/giant.py）；其他部件看到 {@link GiantClientIndex} 里有自己就不画；</li>
 *   <li>没成形：各部件根格各画各的（静止）。</li>
 * </ul>
 * 坐标：模型 px（x 横向 0..64、y 上、z 沿履带），先移到画面坐标系原点、绕 y 转到履带方向、缩 1/16。
 */
public class GiantTrackRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
	private static final ResourceLocation TEX = new ResourceLocation("radaraddon", "textures/block/giant_track.png");
	private final Map<Long, GiantLoopCache> loops = new HashMap<>();
	private final double[] pt = new double[4], mid = new double[4];

	public GiantTrackRenderer(BlockEntityRendererProvider.Context ctx) {
	}

	@Override
	public void render(T be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
		Level level = be.getLevel();
		if (level == null) return;
		BlockState state = be.getBlockState();
		GiantKind kind = GiantParts.kindOf(state);
		if (kind == null) return;
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEX));
		if (be instanceof GiantSprocketBlockEntity sp) {
			if (!sp.isMaster()) return;
			GiantLayout l = sp.layout();
			if (l != null) {
				drawAssembly(level, sp, l, partial, ps, vc, light, overlay);
				return;
			}
		} else if (GiantClientIndex.drawn(be.getBlockPos())) {
			return;
		}
		BlockPos root = GiantParts.rootOf(be.getBlockPos(), state, kind);
		Direction f = state.getValue(GiantParts.FACING);
		double lift = be instanceof GiantRoadBlockEntity rb ? roadLift(rb) : 0.0;
		ps.pushPose();
		frame(ps, be.getBlockPos(), f, GiantGeom.footMin(root, f, kind, f), GiantGeom.footMin(root, f, kind, GiantGeom.lateralOf(f)), root.getY());
		drawPart(ps, vc, kind, 0, 0, 0.0, lift, light, overlay);
		ps.popPose();
	}

	private void drawAssembly(Level level, GiantSprocketBlockEntity sp, GiantLayout l, float partial, PoseStack ps, VertexConsumer vc, int light, int overlay) {
		double[] lift = new double[l.size()];
		for (int i = 0; i < l.size(); i++) {
			if (l.kinds[i] == GiantKind.ROAD && level.getBlockEntity(l.roots[i]) instanceof GiantRoadBlockEntity rb) lift[i] = roadLift(rb);
		}
		double belt = sp.beltPx(partial);
		ps.pushPose();
		frame(ps, sp.getBlockPos(), l.dir, l.originAlong, l.originLat, l.originY);
		for (int i = 0; i < l.size(); i++) {
			double partLift = lift[i];
			if (l.kinds[i] == GiantKind.SUSP) {   // 悬挂活塞杆跟它下面那只负重轮
				for (int j = 0; j < l.size(); j++) {
					if (l.kinds[j] == GiantKind.ROAD && l.along[j] == l.along[i] && l.y[j] + GiantKind.ROAD.up == l.y[i]) partLift = lift[j];
				}
			}
			drawPart(ps, vc, l.kinds[i], l.along[i], l.y[i], belt, partLift, light, overlay);
		}
		TrackLoop loop = loops.computeIfAbsent(sp.getBlockPos().asLong(), k -> new GiantLoopCache()).get(l, lift);
		GiantMesh pad = GiantMeshes.get(GiantMeshes.PAD);
		if (loop != null && pad != null && loop.length > 1.0) {
			int n = Math.max(4, (int) Math.round(loop.length / GiantGeom.PITCH));
			double pitch = loop.length / n;
			for (int k = 0; k < n; k++) {
				double s = belt + k * pitch;
				loop.point(s, pt);
				loop.point(s + pitch / 2.0, mid);
				// 板的销在环带上、内面往里半个板厚（逆时针环带的左手边 = 里）
				double y = pt[0] + pt[3] * GiantGeom.T / 2.0, z = pt[1] - pt[2] * GiantGeom.T / 2.0;
				ps.pushPose();
				ps.translate(0.0, y, z);
				ps.mulPose(Axis.XP.rotation((float) TrackLoop.linkAngle(mid[2], mid[3])));
				pad.draw(ps.last(), vc, light, overlay);
				ps.popPose();
			}
		}
		ps.popPose();
	}

	/** 负重轮比静载抬高多少 px（物理减震压缩，客户端同步值）。 */
	private static double roadLift(GiantRoadBlockEntity rb) {
		return (rb.compNow() - GiantGeom.STATIC_COMP) * 16.0;
	}

	/** 移到画面坐标系原点（沿 d 的格坐标 along、横向格坐标 lat、高 y）、绕 y 转到 d、缩到 px。 */
	private static void frame(PoseStack ps, BlockPos bePos, Direction d, int along, int lat, int y) {
		Direction l = GiantGeom.lateralOf(d);
		double a = GiantGeom.worldOf(along, d), b = GiantGeom.worldOf(lat, l);
		double wx = d.getAxis() == Direction.Axis.X ? a : b, wz = d.getAxis() == Direction.Axis.Z ? a : b;
		ps.translate(wx - bePos.getX(), y - bePos.getY(), wz - bePos.getZ());
		ps.mulPose(Axis.YP.rotation((float) Math.atan2(d.getStepX(), d.getStepZ())));
		ps.scale(1.0f / 16.0f, 1.0f / 16.0f, 1.0f / 16.0f);
	}

	/** 一件部件（沿履带起点 along、底 y：格，相对画面原点；轮子按履带行驶距离 belt px 转；lift = 负重轮 / 悬挂活塞杆抬高 px）。 */
	private static void drawPart(PoseStack ps, VertexConsumer vc, GiantKind k, int along, int y, double belt, double lift, int light, int overlay) {
		if (k == GiantKind.SUSP) {
			GiantMesh m = GiantMeshes.get(GiantMeshes.SUSP), rod = GiantMeshes.get(GiantMeshes.SUSP_ROD);
			ps.pushPose();
			ps.translate(0.0, y * 16.0, along * 16.0);
			if (m != null) m.draw(ps.last(), vc, light, overlay);
			ps.translate(0.0, lift, 0.0);
			if (rod != null) rod.draw(ps.last(), vc, light, overlay);
			ps.popPose();
			return;
		}
		GiantMesh m = GiantMeshes.get(k == GiantKind.SPROCKET ? GiantMeshes.SPROCKET : k == GiantKind.IDLER ? GiantMeshes.IDLER : GiantMeshes.ROAD);
		if (m == null) return;
		ps.pushPose();
		ps.translate(0.0, (y + k.up / 2.0) * 16.0 + (k == GiantKind.ROAD ? lift : 0.0), (along + k.along / 2.0) * 16.0);
		ps.mulPose(Axis.XP.rotation((float) (-belt / k.rimR())));
		m.draw(ps.last(), vc, light, overlay);
		ps.popPose();
	}

	@Override
	public boolean shouldRenderOffScreen(T be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 256;
	}
}
