package com.yourname.radaraddon.bread.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.bread.client.model.ModelBreadHmgBullet;
import com.yourname.radaraddon.bread.entity.BreadHmgBulletEntity;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * BREAD-HMG-2 card 3.2: the bread mod's bullet renderer, transform order as in the 2.7.0 jar (javap): nose along the velocity
 * (atan2(x,z), atan2(y,horizontal); entity angles when still), turned about the model centre, YP(180+yaw), XP(pitch),
 * scale(-1,-1,1), translate(0,-1.501,0). Tier B (user 11-23): full bright as a tracer (the original already floors both lights at 15).
 */
public class BreadHmgBulletRenderer extends EntityRenderer<BreadHmgBulletEntity> {
	private static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon", "textures/entities/zi_dan_shi_ti_.png");
	private final ModelBreadHmgBullet<BreadHmgBulletEntity> model;
	private final float pivotX;
	private final float pivotY;
	private final float pivotZ;

	public BreadHmgBulletRenderer(EntityRendererProvider.Context context) {
		super(context);
		ModelPart root = context.bakeLayer(ModelBreadHmgBullet.LAYER_LOCATION);
		model = new ModelBreadHmgBullet<>(root);
		float[] c = modelCentre(root);
		pivotX = c[0];
		pivotY = c[1];
		pivotZ = c[2];
	}

	private static float[] modelCentre(ModelPart root) {
		float[] b = { Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE };
		root.visit(new PoseStack(), (pose, path, index, cube) -> {
			for (int i = 0; i < 8; i++) {
				Vector3f v = new Vector3f((i & 1) == 0 ? cube.minX : cube.maxX, (i & 2) == 0 ? cube.minY : cube.maxY,
						(i & 4) == 0 ? cube.minZ : cube.maxZ).mul(0.0625F);
				pose.pose().transformPosition(v);
				b[0] = Math.min(b[0], v.x());
				b[1] = Math.min(b[1], v.y());
				b[2] = Math.min(b[2], v.z());
				b[3] = Math.max(b[3], v.x());
				b[4] = Math.max(b[4], v.y());
				b[5] = Math.max(b[5], v.z());
			}
		});
		return new float[] { -(b[0] + b[3]) / 2.0F, 1.501F - (b[1] + b[4]) / 2.0F, (b[2] + b[5]) / 2.0F };
	}

	@Override
	public void render(BreadHmgBulletEntity entity, float entityYaw, float partialTicks, PoseStack pose, MultiBufferSource buffers, int light) {
		// Not in the first two ticks: drawn lerped from the muzzle, the 1.25-block round would lie along the barrel (then it is 8+ blocks out).
		if (entity.tickCount < 2) return;
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutout(getTextureLocation(entity)));
		pose.pushPose();
		Vec3 v = entity.getDeltaMovement();
		float yaw;
		float pitch;
		if (v.lengthSqr() > 1.0E-7) {
			yaw = (float) (Mth.atan2(v.x, v.z) * Mth.RAD_TO_DEG);
			pitch = (float) (Mth.atan2(v.y, v.horizontalDistance()) * Mth.RAD_TO_DEG);
		} else {
			yaw = Mth.lerp(partialTicks, entity.yRotO, entity.getYRot());
			pitch = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
		}
		pose.translate(0.0F, pivotY, 0.0F);
		pose.mulPose(Axis.YP.rotationDegrees(180.0F + yaw));
		pose.mulPose(Axis.XP.rotationDegrees(pitch));
		pose.translate(-pivotX, -pivotY, -pivotZ);
		pose.scale(-1.0F, -1.0F, 1.0F);
		pose.translate(0.0F, -1.501F, 0.0F);
		model.setupAnim(entity, 0.0F, 0.0F, entity.tickCount + partialTicks, 0.0F, 0.0F);
		model.renderToBuffer(pose, vc, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
		pose.popPose();
		super.render(entity, entityYaw, partialTicks, pose, buffers, light);
	}

	@Override
	public ResourceLocation getTextureLocation(BreadHmgBulletEntity entity) {
		return TEXTURE;
	}
}
