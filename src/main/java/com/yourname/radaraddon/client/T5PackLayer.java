package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.parachute.ParachuteEntity;
import com.yourname.radaraddon.parachute.ParachutePacks;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * PC-6 (user 11-14 "穿在胸甲栏"): the T-5 drawn on a player wearing the round pack in the chest slot (T5PackModel),
 * following his body and legs. Under an open canopy the pack's cover and the stowed line are gone (the static line took
 * them); hooked up, the stowed line is off his shoulder (StaticLineCableRenderer draws it to the cable). Added to both
 * player skins (ParachuteClientSetup). Top-level class.
 */
public final class T5PackLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	private final T5PackModel model;

	public T5PackLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, EntityModelSet models) {
		super(parent);
		model = new T5PackModel(models.bakeLayer(T5PackModel.LAYER));
	}

	@Override
	public void render(PoseStack ms, MultiBufferSource buffers, int light, AbstractClientPlayer p, float limbSwing, float limbSwingAmount,
			float pt, float age, float headYaw, float headPitch) {
		if (p.isInvisible() || !ParachutePacks.worn(p)) {
			return;
		}
		boolean open = p.getVehicle() instanceof ParachuteEntity chute && chute.state() == ParachuteEntity.FLYING
				&& chute.kind() == ParachuteEntity.ROUND;
		model.pose(getParentModel(), open, StaticLineClient.hooked(p.getUUID()));
		model.render(ms, buffers.getBuffer(RenderType.entityCutoutNoCull(T5PackModel.TEX)), light, OverlayTexture.NO_OVERLAY);
	}
}
