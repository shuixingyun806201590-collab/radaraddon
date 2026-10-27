package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import com.yourname.radaraddon.vehicle.arrest.ArrestPhase;
import com.yourname.radaraddon.vehicle.arrest.ArrestSheaveBlockEntity;
import com.yourname.radaraddon.vehicle.arrest.ArrestTuning;
import com.yourname.radaraddon.vehicle.arrest.ArrestWireGeom;
import com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import com.yourname.radaraddon.vs2.VsPhysics;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 阻拦索钢索渲染（AG-1）：挂在主滑轮座（阻拦机）上，在钢索自己的船坐标系里画。顶层类。
 * <ul>
 *   <li>就绪：A→B 直线，架在弓形支架上（甲板上方 {@link ArrestTuning#WIRE_HEIGHT}）；</li>
 *   <li>钩住：A→钩尖→B 的 V 字，钩尖锁到被钩飞机尾钩<b>画面上</b>的位置（同一套 VS 渲染变换，服务端 / 客户端插值差多少都不脱节）；
 *       读不到尾钩时用同步的顶点；</li>
 *   <li>收回：V 字顶点按收回速度退回索线；崩断：两端各剩一截耷拉在甲板上。</li>
 * </ul>
 */
public class ArrestSheaveRenderer implements BlockEntityRenderer<ArrestSheaveBlockEntity> {
	private static final double CABLE_HALF = 0.035, SUPPORT_SPACING = 2.5;
	private static final int CABLE_COLOR = 0xFFFFFFFF;

	public ArrestSheaveRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override
	public void render(ArrestSheaveBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		if (!be.hasLevel() || be.getBlockState().getBlock() == net.minecraft.world.level.block.Blocks.AIR) return;
		Level level = be.getLevel();
		if (level == null || !be.validWire()) return;
		BlockPos pos = be.getBlockPos();
		Direction f = be.facing();
		int span = be.span();
		Vec3 a = local(ArrestWireGeom.endA(pos, f), pos), b = local(ArrestWireGeom.endB(pos, f, span), pos);
		Vec3 dir = b.subtract(a).normalize();
		VertexConsumer vc = buffer.getBuffer(RenderType.cutout());
		int lt = LevelRenderer.getLightColor(level, pos.above());
		// 弓形支架：沿索线每 2.5 m 一个"人"字，从甲板顶到钢索高
		double deckDrop = ArrestTuning.WIRE_HEIGHT;
		for (double x = 1.2; x < span - 1.0; x += SUPPORT_SPACING) {
			Vec3 top = a.add(dir.scale(x)), l = top.add(dir.scale(-0.18)).add(0, -deckDrop, 0), r = top.add(dir.scale(0.18)).add(0, -deckDrop, 0);
			ArrestQuads.beam(vc, ms, l, top, 0.03, ArrestQuads.TILE_SUPPORT, lt, CABLE_COLOR);
			ArrestQuads.beam(vc, ms, top, r, 0.03, ArrestQuads.TILE_SUPPORT, lt, CABLE_COLOR);
		}
		ArrestPhase ph = be.phase();
		if (ph == ArrestPhase.PARTED) {
			Vec3 drop = new Vec3(0, -deckDrop + 0.03, 0);
			ArrestQuads.beam(vc, ms, a, a.add(dir.scale(1.4)).add(drop), CABLE_HALF, ArrestQuads.TILE_CABLE, lt, CABLE_COLOR);
			ArrestQuads.beam(vc, ms, b, b.add(dir.scale(-1.4)).add(drop), CABLE_HALF, ArrestQuads.TILE_CABLE, lt, CABLE_COLOR);
			return;
		}
		WheelVec vtx = ph == ArrestPhase.READY ? null : lockedVertex(be, level, pt);
		if (vtx == null && ph != ArrestPhase.READY) vtx = be.syncedVertex(pt);
		if (vtx == null) {
			ArrestQuads.beam(vc, ms, a, b, CABLE_HALF, ArrestQuads.TILE_CABLE, lt, CABLE_COLOR);
			return;
		}
		Vec3 v = local(vtx, pos);
		ArrestQuads.beam(vc, ms, a, v, CABLE_HALF, ArrestQuads.TILE_CABLE, lt, CABLE_COLOR);
		ArrestQuads.beam(vc, ms, v, b, CABLE_HALF, ArrestQuads.TILE_CABLE, lt, CABLE_COLOR);
	}

	/** 钩住时：被钩飞机尾钩画面上的钩尖，换到钢索所在甲板的船坞坐标；读不到返回 null。 */
	@Nullable
	private static WheelVec lockedVertex(ArrestSheaveBlockEntity be, Level level, float pt) {
		ArrestPhase ph = be.phase();
		if (be.hookedHook() == 0L || (ph != ArrestPhase.RUNOUT && ph != ArrestPhase.HOLD && ph != ArrestPhase.SLACK)) return null;
		BlockPos hp = BlockPos.of(be.hookedHook());
		if (!(level.getBlockEntity(hp) instanceof TailhookBlockEntity hook)) return null;
		Object air = VsPhysics.shipAt(level, hp);
		if (air == null) return null;
		WheelVec tip = hook.renderTip(pt);
		Vec3 w = VsPhysics.pointToWorld(air, new Vec3(tip.x, tip.y, tip.z), true);
		if (w == null) return null;
		Object deck = VsPhysics.shipAt(level, be.getBlockPos());
		Vec3 l = deck == null ? w : VsPhysics.pointToLocal(deck, w, true);
		return l == null ? null : new WheelVec(l.x, l.y, l.z);
	}

	private static Vec3 local(WheelVec p, BlockPos pos) {
		return new Vec3(p.x - pos.getX(), p.y - pos.getY(), p.z - pos.getZ());
	}

	@Override
	public boolean shouldRenderOffScreen(ArrestSheaveBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 192;
	}
}
