package com.yourname.radaraddon.bread.client.renderer;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import com.yourname.radaraddon.bread.client.model.Model单兵反坦克火箭弹实体;

/**
 * Bread 2.7.0 Portableantitankrockettanshe{,2}Renderer: nose along the velocity, model turned about its own box
 * centre. Both rockets share the model and texture, so one renderer class serves both entity types.
 */
public class PortableantitankrockettansheRenderer<T extends AbstractArrow> extends EntityRenderer<T> {
	private static final ResourceLocation TEXTURE = new ResourceLocation("radaraddon:textures/entities/dan_bing_fan_tan_ke_huo_jian_dan_.png");
	private final Model单兵反坦克火箭弹实体<T> model;
	private final float pivotX;
	private final float pivotY;
	private final float pivotZ;

	public PortableantitankrockettansheRenderer(EntityRendererProvider.Context context) {
		super(context);
		ModelPart root = context.bakeLayer(Model单兵反坦克火箭弹实体.LAYER_LOCATION);
		this.model = new Model单兵反坦克火箭弹实体<>(root);
		float[] c = modelCentre(root);
		this.pivotX = c[0];
		this.pivotY = c[1];
		this.pivotZ = c[2];
	}

	private static float[] modelCentre(ModelPart root) {
		float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		root.visit(new PoseStack(), (pose, path, index, cube) -> {
			for (int corner = 0; corner < 8; corner++) {
				Vector3f v = new Vector3f((corner & 1) == 0 ? cube.minX : cube.maxX, (corner & 2) == 0 ? cube.minY : cube.maxY,
						(corner & 4) == 0 ? cube.minZ : cube.maxZ).mul(0.0625F);
				pose.pose().transformPosition(v);
				box[0] = Math.min(box[0], v.x());
				box[1] = Math.min(box[1], v.y());
				box[2] = Math.min(box[2], v.z());
				box[3] = Math.max(box[3], v.x());
				box[4] = Math.max(box[4], v.y());
				box[5] = Math.max(box[5], v.z());
			}
		});
		return new float[] {-(box[0] + box[3]) / 2.0F, 1.501F - (box[1] + box[4]) / 2.0F, (box[2] + box[5]) / 2.0F};
	}

	@Override
	public void render(T entity, float entityYaw, float partialTicks, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		VertexConsumer vb = buffer.getBuffer(RenderType.entityCutout(getTextureLocation(entity)));
		poseStack.pushPose();
		Vec3 motion = entity.getDeltaMovement();
		float yaw;
		float pitch;
		if (motion.lengthSqr() > 1.0e-7) {
			yaw = (float) (Mth.atan2(motion.x, motion.z) * 180.0F / (float) Math.PI);
			pitch = (float) (Mth.atan2(motion.y, motion.horizontalDistance()) * 180.0F / (float) Math.PI);
		} else {
			yaw = Mth.lerp(partialTicks, entity.yRotO, entity.getYRot());
			pitch = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
		}
		poseStack.translate(0.0F, pivotY, 0.0F);
		poseStack.mulPose(Axis.YP.rotationDegrees(180.0F + yaw));
		poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
		poseStack.translate(-pivotX, -pivotY, -pivotZ);
		poseStack.scale(-1.0F, -1.0F, 1.0F);
		poseStack.translate(0.0F, -1.501F, 0.0F);
		model.setupAnim(entity, 0.0F, 0.0F, entity.tickCount + partialTicks, 0.0F, 0.0F);
		model.renderToBuffer(poseStack, vb, packedLight, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
		poseStack.popPose();
		super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
	}

	@Override
	public ResourceLocation getTextureLocation(T entity) {
		return TEXTURE;
	}
}
