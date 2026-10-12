package com.yourname.radaraddon.client;

import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Create 组装件渲染。独立顶层类，禁止塞进 ClientSetup。阴影关掉：体积太大时会在地上砸出黑斑。 */
public class LoyalWingmanRenderer extends ContraptionEntityRenderer<LoyalWingmanEntity> {

	public LoyalWingmanRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0f;
		this.shadowStrength = 0f;
	}

	@Override
	protected int getBlockLightLevel(LoyalWingmanEntity entity, BlockPos pos) {
		return 15;
	}

	@Override
	protected int getSkyLightLevel(LoyalWingmanEntity entity, BlockPos pos) {
		return 15;
	}

	@Override
	public boolean shouldRender(LoyalWingmanEntity entity, Frustum frustum, double x, double y, double z) {
		if (entity.getContraption() == null) return false;
		AABB box = entity.getBoundingBox().inflate(8.0);
		return frustum.isVisible(box) || super.shouldRender(entity, frustum, x, y, z);
	}
}
