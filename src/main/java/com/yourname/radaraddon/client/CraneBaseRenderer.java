package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.CachedBufferer;
import com.simibubi.create.foundation.render.SuperByteBuffer;
import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.yourname.radaraddon.crane.rig.CraneBaseBlockEntity;
import com.yourname.radaraddon.crane.rig.CraneBaseFaces;
import com.yourname.radaraddon.crane.rig.CraneRigLayout;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * RIG-6 crane base: a Create half shaft in each of the four shaft faces, turning - the bottom one with the base's own
 * speed (it is the base's shaft), the back / left / right ones with the shaft touching them (so you see it is read).
 * Not a KineticBlockEntityRenderer: that one draws nothing while Flywheel instancing is on (KD-1), and this type has no
 * Flywheel instance, so this renderer draws in both cases. Top-level class.
 */
public class CraneBaseRenderer extends SafeBlockEntityRenderer<CraneBaseBlockEntity> {

	public CraneBaseRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	protected void renderSafe(CraneBaseBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light,
			int overlay) {
		Level level = be.getLevel();
		if (level == null) {
			return;
		}
		BlockState state = be.getBlockState();
		VertexConsumer vc = buffer.getBuffer(RenderType.solid());
		for (int k = CraneRigLayout.ROOT; k <= CraneRigLayout.HOIST; k++) {
			Direction face = be.driveFace(k); // GAN-2: a gantry base's table (back / left / right)
			if (face == null) {
				continue;
			}
			Direction.Axis axis = face.getAxis();
			float angle = 0.0F;
			if (k == CraneRigLayout.ROOT) {
				angle = KineticBlockEntityRenderer.getAngleForTe(be, be.getBlockPos(), axis);
			} else {
				KineticBlockEntity shaft = CraneBaseFaces.shaftAt(level, be.getBlockPos(), face);
				if (shaft != null) {
					// as Create's getAngleForTe of that block, with its speed where it meets this face (a gearbox turns
					// its faces differently, as GearboxRenderer does)
					float speed = CraneBaseFaces.axisSpeed(shaft, face);
					float offset = KineticBlockEntityRenderer.getRotationOffsetForPosition(shaft, shaft.getBlockPos(), axis);
					angle = ((AnimationTickHolder.getRenderTime(level) * speed * 3.0F / 10.0F + offset) % 360.0F) / 180.0F
							* (float) Math.PI;
				}
			}
			SuperByteBuffer half = CachedBufferer.partialFacing(AllPartialModels.SHAFT_HALF, state, face);
			KineticBlockEntityRenderer.kineticRotationTransform(half, be, axis, angle, light).renderInto(ms, vc);
		}
	}
}
