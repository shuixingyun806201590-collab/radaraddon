package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.rappel.RappelAnchorBlockEntity;
import com.yourname.radaraddon.rappel.RappelMath;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * RP-1: a rappel anchor's rope, the crane's square steel rope (CraneRigDraw.cable, crane_cable texture) from under the
 * anchor straight down in the world for the length its block entity worked out this tick. On a ship the pose stack is
 * the ship's (VS renders its block entities in it), so "down" is the world's down turned into the ship
 * (render transform); where the rope leaves the ship's chunks it takes the anchor's own light (CraneRigDraw.fallbackLight,
 * put back after). Top-level class.
 */
public final class RappelAnchorRenderer implements BlockEntityRenderer<RappelAnchorBlockEntity> {

	public RappelAnchorRenderer(BlockEntityRendererProvider.Context ctx) {
	}

	@Override
	public void render(RappelAnchorBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffers, int light, int overlay) {
		double len = be.length();
		Level level = be.getLevel();
		if (len <= 0.0 || level == null) {
			return;
		}
		BlockPos pos = be.getBlockPos();
		Vec3 down = new Vec3(0.0, -1.0, 0.0);
		Object ship = VsPhysics.shipAt(level, pos);
		if (ship != null) {
			Vec3 d = VsPhysics.directionToLocal(ship, down, true);
			if (d != null && d.lengthSqr() > 1.0E-9) {
				down = d.normalize();
			}
		}
		Vec3 origin = Vec3.atLowerCornerOf(pos);
		Vec3 a = origin.add(0.5, -RappelMath.START_DOWN, 0.5), b = a.add(down.scale(len));
		int was = CraneRigDraw.fallbackLight;
		CraneRigDraw.fallbackLight = light;
		try {
			CraneRigDraw.cable(buffers.getBuffer(RenderType.entityCutoutNoCull(CraneCableRenderer.CABLE)), ms.last().pose(),
					ms.last().normal(), level, a, b, origin, CraneCableRenderer.SOCKET_A);
		} finally {
			CraneRigDraw.fallbackLight = was;
		}
	}

	@Override
	public boolean shouldRenderOffScreen(RappelAnchorBlockEntity be) {
		return true;
	}

	@Override
	public int getViewDistance() {
		return 128;
	}
}
