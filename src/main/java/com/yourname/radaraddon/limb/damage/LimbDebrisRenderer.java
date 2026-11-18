package com.yourname.radaraddon.limb.damage;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** LIMB-4: draws a {@link LimbDebrisEntity}'s blocks, turned as it is. Top-level class (render, AGENTS.md). */
public class LimbDebrisRenderer extends EntityRenderer<LimbDebrisEntity> {
	public LimbDebrisRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0.6F;
	}

	@Override
	public void render(LimbDebrisEntity e, float yaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
		BlockRenderDispatcher blocks = Minecraft.getInstance().getBlockRenderer();
		pose.pushPose();
		pose.translate(0.0, e.halfHeight(), 0.0);   // the position is the box's bottom
		pose.mulPose(e.rotation(partialTicks));
		for (int i = 0; i < e.states().size(); i++) {
			BlockState s = e.states().get(i);
			Vec3 o = e.offsets().get(i);
			pose.pushPose();
			pose.translate(o.x - 0.5, o.y - 0.5, o.z - 0.5);
			blocks.renderSingleBlock(s, pose, buffers, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
		}
		pose.popPose();
		super.render(e, yaw, partialTicks, pose, buffers, light);
	}

	@Override
	public ResourceLocation getTextureLocation(LimbDebrisEntity e) {
		return InventoryMenu.BLOCK_ATLAS;
	}
}
