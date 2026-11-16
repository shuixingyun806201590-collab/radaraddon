package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.airc.game.AircDry;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AIRC-4: an entity in a ship's chamber is lit by the ship's own light. The game lights it by the world's block it stands
 * in, and under the sea that block is dark water, while the cabin round it is lit by the ship's lamps: the entity stood
 * black in a bright cabin (seen in the user's game). Each of the two lights is the brighter of the world's and the ship's.
 */
@Mixin(value = EntityRenderer.class, priority = 900)
public abstract class MixinEntityRendererAircLight {
	@Inject(method = {"getPackedLightCoords(Lnet/minecraft/world/entity/Entity;F)I", "m_114505_(Lnet/minecraft/world/entity/Entity;F)I"}, at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircLight(Entity entity, float partial, CallbackInfoReturnable<Integer> cir) {
		try {
			Level level = entity.level();
			Vec3 at = entity.getLightProbePosition(partial);
			double[] ship = new double[3];
			if (!AircDry.shipPoint(level, at.x, at.y, at.z, ship)) return;
			BlockPos pos = BlockPos.containing(ship[0], ship[1], ship[2]);
			int now = cir.getReturnValueI();
			int block = Math.max(LightTexture.block(now), level.getBrightness(LightLayer.BLOCK, pos)), sky = Math.max(LightTexture.sky(now), level.getBrightness(LightLayer.SKY, pos));
			cir.setReturnValue(LightTexture.pack(block, sky));
		} catch (Throwable t) {
			AircDry.hookFailed("entity light", t);
		}
	}
}
