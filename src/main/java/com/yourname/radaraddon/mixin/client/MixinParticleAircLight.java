package com.yourname.radaraddon.mixin.client;

import com.yourname.radaraddon.airc.game.AircDry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * AIRC-4: a particle in a ship's chamber is lit by the ship's own light, as an entity there is: the world's block it flies
 * in is dark water under the sea, and it was black in a lit cabin (seen in the user's game). Each of the two lights is the
 * brighter of the world's and the ship's. Particles that give their own light are not touched (they never ask here).
 */
@Mixin(value = Particle.class, priority = 900)
public abstract class MixinParticleAircLight {
	@Inject(method = {"getLightColor(F)I", "m_6355_(F)I"}, at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private void radaraddon$aircLight(float partial, CallbackInfoReturnable<Integer> cir) {
		try {
			ClientLevel level = Minecraft.getInstance().level;
			if (level == null) return;
			AABB box = ((Particle) (Object) this).getBoundingBox();
			double[] ship = new double[3];
			if (!AircDry.shipPoint(level, 0.5 * (box.minX + box.maxX), 0.5 * (box.minY + box.maxY), 0.5 * (box.minZ + box.maxZ), ship)) return;
			BlockPos pos = BlockPos.containing(ship[0], ship[1], ship[2]);
			int now = cir.getReturnValueI();
			cir.setReturnValue(LightTexture.pack(Math.max(LightTexture.block(now), level.getBrightness(LightLayer.BLOCK, pos)), Math.max(LightTexture.sky(now), level.getBrightness(LightLayer.SKY, pos))));
		} catch (Throwable t) {
			AircDry.hookFailed("particle light", t);
		}
	}
}
