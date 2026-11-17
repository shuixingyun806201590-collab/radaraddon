package com.yourname.radaraddon.client;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.RenderLayerParent;

/**
 * PC-6 (user 11-14 "穿在胸甲栏"): the T-5 drawn on a player wearing the round pack in the chest slot - the humanoid layer
 * (PC-7: T5PackHumanoidLayer, shared with the paratrooper NPCs) on the player model. Added to both player skins
 * (ParachuteClientSetup). Top-level class.
 */
public final class T5PackLayer extends T5PackHumanoidLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	public T5PackLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent, EntityModelSet models) {
		super(parent, models);
	}
}
