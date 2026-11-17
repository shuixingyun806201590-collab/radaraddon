package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.parachute.ParachutePacks;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;

/**
 * PC-7 (PL-021): the T-5 on any humanoid wearing the round pack in the chest slot (T5PackModel), following his body and
 * legs - a player (T5PackLayer) or a paratrooper NPC (his renderer adds {@code new T5PackHumanoidLayer<>(this,
 * ctx.getModelSet())}). Under an open canopy the pack's cover and the stowed line are gone (the static line took them);
 * hooked up, the stowed line is off his shoulder (StaticLineCableRenderer draws it to the cable). Top-level class.
 */
public class T5PackHumanoidLayer<T extends LivingEntity, M extends HumanoidModel<T>> extends RenderLayer<T, M> {

	private final T5PackModel model;

	public T5PackHumanoidLayer(RenderLayerParent<T, M> parent, EntityModelSet models) {
		super(parent);
		model = new T5PackModel(models.bakeLayer(T5PackModel.LAYER));
	}

	@Override
	public void render(PoseStack ms, MultiBufferSource buffers, int light, T e, float limbSwing, float limbSwingAmount,
			float pt, float age, float headYaw, float headPitch) {
		if (e.isInvisible() || !ParachutePacks.worn(e)) {
			return;
		}
		boolean open = e.getVehicle() instanceof ParachuteEntity chute && chute.state() == ParachuteEntity.FLYING
				&& chute.kind() == ParachuteEntity.ROUND;
		model.pose(getParentModel(), open, StaticLineClient.hooked(e.getUUID()));
		model.render(ms, buffers.getBuffer(RenderType.entityCutoutNoCull(T5PackModel.TEX)), light, OverlayTexture.NO_OVERLAY);
	}
}
