package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.yourname.radaraddon.vehicle.arrest.TailhookBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.WheelVec;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 尾钩钩臂渲染（AG-1）：在飞机自己的船坐标系里画。顶层类。
 * <p>
 * 方块模型只是铰座（安装板 + 耳片 + 铰销）。partial {@code block/tailhook_root}（套在铰销上的铰接眼）画在铰点，
 * {@code block/tailhook_arm}（1 m 一段，臂轴沿模型 +Z、过 (8, 8) px）画臂长那么多段，{@code block/tailhook_head} 画在臂端
 * （钩头最低点 = 钩尖，与物理 {@link com.yourname.radaraddon.vehicle.arrest.TailhookGeom#tip} 同一点）。
 * 姿态：平移到铰点 → 绕 Y 转到"朝后" → 绕 X 转臂角（同步的物理臂角，插值）。
 */
public class TailhookRenderer implements BlockEntityRenderer<TailhookBlockEntity> {

	public TailhookRenderer(BlockEntityRendererProvider.Context ctx) {}

	@Override
	public void render(TailhookBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		if (!be.hasLevel() || be.getBlockState().getBlock() == net.minecraft.world.level.block.Blocks.AIR) return;
		if (be.getLevel() == null) return;
		BlockPos pos = be.getBlockPos();
		BlockState state = be.getBlockState();
		WheelVec pv = be.pivotShip(), aft = be.aftShip();
		int lt = LevelRenderer.getLightColor(be.getLevel(), pos);   // 铰座不遮光，取本格（机腹下）的光照
		VertexConsumer vc = buffer.getBuffer(RenderType.cutout());
		ms.pushPose();
		ms.translate(pv.x - pos.getX(), pv.y - pos.getY(), pv.z - pos.getZ());
		ms.mulPose(Axis.YP.rotation((float) Math.atan2(aft.x, aft.z)));   // 模型 +Z → 朝后
		ms.mulPose(Axis.XP.rotation((float) be.renderTheta(pt)));           // 臂角：+Z 向下甩
		ms.pushPose();
		ms.translate(-0.5, -0.5, 0);
		CachedBufferer.partial(RadarPartialModels.TAILHOOK_ROOT, state).light(lt).renderInto(ms, vc);
		ms.popPose();
		for (int i = 0; i < be.armLen(); i++) {
			ms.pushPose();
			ms.translate(-0.5, -0.5, i);
			CachedBufferer.partial(RadarPartialModels.TAILHOOK_ARM, state).light(lt).renderInto(ms, vc);
			ms.popPose();
		}
		ms.pushPose();
		ms.translate(-0.5, -0.5, be.armLen());
		CachedBufferer.partial(RadarPartialModels.TAILHOOK_HEAD, state).light(lt).renderInto(ms, vc);
		ms.popPose();
		ms.popPose();
	}

	@Override
	public boolean shouldRenderOffScreen(TailhookBlockEntity be) {
		return true;
	}
}
