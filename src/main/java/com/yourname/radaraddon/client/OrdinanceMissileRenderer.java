package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yourname.radaraddon.ordnance.OrdinanceKind;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;

/**
 * 按发射时的段顺序沿局部 +Y 叠方块模型，再把 +Y 转到速度方向。
 */
public class OrdinanceMissileRenderer extends EntityRenderer<OrdinanceMissileEntity> {

	private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "textures/block/iron_block.png");

	public OrdinanceMissileRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		this.shadowRadius = 0.0F;
	}

	@Override
	public ResourceLocation getTextureLocation(OrdinanceMissileEntity entity) {
		return WHITE;
	}

	@Override
	public void render(OrdinanceMissileEntity entity, float entityYaw, float partialTicks,
			PoseStack pose, MultiBufferSource buffers, int packedLight) {
		byte[] layout = entity.layout();
		int n = layout == null ? 0 : layout.length;
		if (n <= 0) {
			super.render(entity, entityYaw, partialTicks, pose, buffers, packedLight);
			return;
		}

		float yaw = Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
		float pitch = Mth.rotLerp(partialTicks, entity.xRotO, entity.getXRot());

		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(yaw));
		pose.mulPose(Axis.XP.rotationDegrees(-pitch + 90.0F));
		pose.translate(-0.5, -n * 0.5, -0.5);

		BlockRenderDispatcher dispatcher = Minecraft.getInstance().getBlockRenderer();
		for (int i = 0; i < n; i++) {
			OrdinanceKind kind = OrdinanceKind.fromCode(layout[i]);
			BlockState state = kind.visualState(entity.legacyAt(i));
			dispatcher.renderSingleBlock(state, pose, buffers, packedLight, OverlayTexture.NO_OVERLAY,
					ModelData.EMPTY, null);
			pose.translate(0.0, 1.0, 0.0);
		}
		pose.popPose();
		super.render(entity, entityYaw, partialTicks, pose, buffers, packedLight);
	}

	@Override
	public boolean shouldRender(OrdinanceMissileEntity entity, net.minecraft.client.renderer.culling.Frustum frustum,
			double camX, double camY, double camZ) {
		double dx = entity.getX() - camX, dy = entity.getY() - camY, dz = entity.getZ() - camZ;
		if (!entity.shouldRenderAtSqrDistance(dx * dx + dy * dy + dz * dz)) return false;
		byte[] layout = entity.layout();
		double radius = (layout == null ? 0 : layout.length) * 0.5 + 1.0;
		// The entity's small collision box and noCulling flag do not describe its long model.
		// Cover every orientation plus the whole interpolation sweep from the previous tick.
		return frustum.isVisible(entity.getBoundingBox().inflate(radius)
				.expandTowards(entity.xo - entity.getX(), entity.yo - entity.getY(), entity.zo - entity.getZ()));
	}
}
