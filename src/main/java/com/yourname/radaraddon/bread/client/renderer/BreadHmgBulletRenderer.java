package com.yourname.radaraddon.bread.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.client.model.ModelBreadHmgBullet;
import com.yourname.radaraddon.bread.entity.BreadHmgBulletEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The original mod's bullet: its own model and texture (textures/entities/zi_dan_shi_ti_.png), drawn as the original
 * renderer draws it (taken from the jar's class file): turned about the model's middle to the way it flies (its motion;
 * its own rotation when it stands still), flipped as entity models are, lit at full block and sky light. Top-level class.
 */
public class BreadHmgBulletRenderer extends EntityRenderer<BreadHmgBulletEntity> {
	private static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/entities/zi_dan_shi_ti_.png");
	/**
	 * The middle of the model after the flip (scale -1 -1 1, down 1.501), in blocks: the boxes span x -1..1, y 22..24,
	 * z -21..12 pixels - the original measures this from the model's cubes at start-up.
	 */
	private static final float CX = 0.0F, CY = -(23.0F / 16.0F - 1.501F), CZ = -4.5F / 16.0F;
	private final ModelBreadHmgBullet<BreadHmgBulletEntity> model;

	public BreadHmgBulletRenderer(EntityRendererProvider.Context context) {
		super(context);
		model = new ModelBreadHmgBullet<>(context.bakeLayer(ModelBreadHmgBullet.LAYER_LOCATION));
	}

	@Override
	public void render(BreadHmgBulletEntity entity, float entityYaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int packedLight) {
		VertexConsumer vb = buffers.getBuffer(RenderType.entityCutout(getTextureLocation(entity)));
		pose.pushPose();
		Vec3 motion = entity.getDeltaMovement();
		float yaw, pitch;
		if (motion.lengthSqr() > 1.0E-7) {
			yaw = (float) (Mth.atan2(motion.x, motion.z) * (180.0 / Math.PI));
			pitch = (float) (Mth.atan2(motion.y, motion.horizontalDistance()) * (180.0 / Math.PI));
		} else {
			yaw = Mth.lerp(partialTicks, entity.yRotO, entity.getYRot());
			pitch = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
		}
		pose.translate(CX, CY, CZ);
		pose.mulPose(Axis.YP.rotationDegrees(180.0F + yaw));
		pose.mulPose(Axis.XP.rotationDegrees(pitch));
		pose.translate(-CX, -CY, -CZ);
		pose.scale(-1.0F, -1.0F, 1.0F);
		pose.translate(0.0F, -1.501F, 0.0F);
		int light = LightTexture.pack(Math.max(15, LightTexture.block(packedLight)), Math.max(15, LightTexture.sky(packedLight)));
		model.renderToBuffer(pose, vb, light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
		pose.popPose();
		super.render(entity, entityYaw, partialTicks, pose, buffers, packedLight);
	}

	@Override
	public ResourceLocation getTextureLocation(BreadHmgBulletEntity entity) {
		return TEXTURE;
	}
}
