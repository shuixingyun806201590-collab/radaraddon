package com.yourname.radaraddon.client;

import com.jozufozu.flywheel.backend.Backend;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.yourname.radaraddon.cannon.naval.NavalRecoilAnim;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.screw_breech.ScrewBreechBlockEntity;

/**
 * 舰炮螺闩：轴用 Create 半轴，锁用 radaraddon:block/naval_screw_lock。顶层类。
 */
public class NavalScrewBreechRenderer extends KineticBlockEntityRenderer {

	public NavalScrewBreechRenderer(BlockEntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected void renderSafe(KineticBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
			int light, int overlay) {
		super.renderSafe(be, partialTicks, ms, buffer, light, overlay);
		if (Backend.canUseInstancing(be.getLevel())) {
			return;
		}
		if (!(be instanceof ScrewBreechBlockEntity breech)) {
			return;
		}
		BlockState state = be.getBlockState();
		Direction facing = state.getValue(BlockStateProperties.FACING);
		// NG-D3：开闩先转（断隔螺纹解锁）再沿轴退出；关闩倒放。只动渲染，不改模型文件。
		float offset = breech.getRenderedBlockOffset(AnimationTickHolder.getPartialTicks());
		float nudge = (float) NavalRecoilAnim.breechWithdraw(offset);
		float angle = (float) NavalRecoilAnim.breechAngle(offset)
				* (facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0f : -1.0f);
		Vector3f axis = facing.step();
		Vector3f shift = new Vector3f(axis).mul(nudge);
		Quaternionf rot = Axis.of(axis).rotationDegrees(angle);
		ms.pushPose();
		CachedBufferer.partialFacing(RadarPartialModels.NAVAL_SCREW_LOCK, state, facing)
				.translate(shift.x, shift.y, shift.z)
				.rotateCentered(rot)
				.light(light)
				.renderInto(ms, buffer.getBuffer(RenderType.solid()));
		ms.popPose();
	}

	@Override
	protected SuperByteBuffer getRotatedModel(KineticBlockEntity be, BlockState state) {
		return CachedBufferer.partialFacing(AllPartialModels.SHAFT_HALF, state,
				state.getValue(BlockStateProperties.FACING));
	}
}
