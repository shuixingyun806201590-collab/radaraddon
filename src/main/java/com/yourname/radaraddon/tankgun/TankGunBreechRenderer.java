package com.yourname.radaraddon.tankgun;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.render.CachedBufferer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.joml.Quaternionf;
import rbasamoyai.createbigcannons.cannons.big_cannons.breeches.quickfiring_breech.QuickfiringBreechBlockEntity;

/**
 * TKG-1 the tank breech's wedge (user 11-24: a modern breech, "拿个现实的去比较" - M256 / Rh-120): a vertical sliding
 * wedge that drops {@link #DROP} px out of the bottom of the breech ring as the breech opens. CBC's own quick-firing
 * renderer can only slide a wedge sideways or upwards by a fixed 13 px, so this one replaces it for the tank breech.
 * The wedge model is drawn in the block model's space (bore along +y, model -z = down for a level gun) and turned the
 * way the block state turns the ring (x then y, as Minecraft's variant rotation). Top-level class.
 */
public class TankGunBreechRenderer implements BlockEntityRenderer<QuickfiringBreechBlockEntity> {
	public static final float DROP = 8.0F;

	public TankGunBreechRenderer(BlockEntityRendererProvider.Context context) {
	}

	@Override
	public boolean shouldRenderOffScreen(QuickfiringBreechBlockEntity be) {
		return true;
	}

	/** The block state's variant rotation, in degrees {x, y} (blockstates/tank_gun_breech.json). */
	static int[] rotation(Direction facing) {
		return switch (facing) {
			case UP -> new int[] {0, 0};
			case DOWN -> new int[] {180, 0};
			case NORTH -> new int[] {90, 0};
			case SOUTH -> new int[] {90, 180};
			case EAST -> new int[] {90, 90};
			case WEST -> new int[] {90, 270};
		};
	}

	@Override
	public void render(QuickfiringBreechBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
		if (be == null || be.getLevel() == null) return;
		BlockState state = be.getBlockState();
		if (!state.hasProperty(BlockStateProperties.FACING)) return;
		int[] r = rotation(state.getValue(BlockStateProperties.FACING));
		float drop = be.getOpenProgress(partialTicks) * DROP / 16.0F;
		// Minecraft turns a variant by Ry(-y) * Rx(-x) about the block centre; the wedge moves along model -z first
		CachedBufferer.partial(TankGunClient.BREECHBLOCK, state)
				.rotateCentered(new Quaternionf().rotationY((float) Math.toRadians(-r[1])))
				.rotateCentered(new Quaternionf().rotationX((float) Math.toRadians(-r[0])))
				.translate(0, 0, -drop)
				.light(light)
				.renderInto(ms, buffer.getBuffer(RenderType.solid()));
	}
}
