package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.crane.TelescopicBoomBlock;
import com.yourname.radaraddon.crane.TelescopicBoomBlockEntity;
import com.yourname.radaraddon.crane.TelescopicBoomMath;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * A loose (not assembled) telescopic boom section shows its share of the inner section inside its open lattice, and a
 * loose luff hinge its boom foot (PL-011, user 11-03). Inside a structure the primary TEL draws the whole inner section sliding instead, so here the
 * block entity must be the one the real level holds at its position - a structure's copy is not, and draws nothing.
 * Top-level class.
 */
public class TelescopicBoomBlockRenderer implements BlockEntityRenderer<TelescopicBoomBlockEntity> {

	public TelescopicBoomBlockRenderer(BlockEntityRendererProvider.Context context) {}

	@Override
	public void render(TelescopicBoomBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffers,
			int light, int overlay) {
		if (be.getLevel() == null || be.isRemoved() || be.getLevel().getBlockEntity(be.getBlockPos()) != be) {
			return;
		}
		BlockState state = be.getBlockState();
		Direction facing = TelescopicBoomBlock.facingOf(state);
		float[] cell;
		if (facing != null) {
			// one cell spanning this block: from its back face (-1) to its front face (0)
			cell = new float[] {-1.0F, 0.0F, TelescopicBoomMath.SLEEVE_HALF, 0.0F};
		} else if ((facing = com.yourname.radaraddon.crane.BoomLuffHingeBlock.facingOf(state)) != null) {
			// a loose luff hinge shows its boom foot level (inside a structure the TEL draws it turning with the boom)
			cell = TelescopicBoomRenderer.FOOT_CELL;
		} else {
			return;
		}
		Vec3 face = new Vec3(0.5, 0.5, 0.5).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(0.5));
		Matrix4f m = ms.last().pose();
		VertexConsumer panel = buffers.getBuffer(RenderType.entityCutoutNoCull(TelescopicBoomRenderer.LATTICE));
		TelescopicBoomRenderer.panels(panel, m, v -> v, face, facing, cell, light);
		VertexConsumer chord = buffers.getBuffer(RenderType.entityCutoutNoCull(TelescopicBoomRenderer.CHORD));
		TelescopicBoomRenderer.chords(chord, m, v -> v, face, facing, cell, light);
	}
}
