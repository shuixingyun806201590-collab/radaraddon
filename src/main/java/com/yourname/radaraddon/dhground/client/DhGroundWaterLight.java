package com.yourname.radaraddon.dhground.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;

/**
 * FAR-MESH water at night (user 11-24, "the night is a lump": the mesh's sea bright blue under a black sky; AIRC: dark as the real
 * water next to it): the light vanilla gives the real water's top face this frame, the light map's texel for full sky light and
 * no block light, read from the game's own light map (so night, rain, thunder, lightning, the brightness option, night vision
 * and darkness, and any mod that changes the light map, are all as the real chunks have them). The water's texels are made for
 * noon (DhGroundPalette.vanillaWater: 0.99 there); the shader multiplies by this over NOON. Not readable (another mapping, a
 * mod replacing the field): from the sky's darkness as LightTexture works it out, without the gamma lift. Render thread.
 * Top-level (project rule).
 */
final class DhGroundWaterLight {
	static final float NOON = 0.99f;
	private static java.lang.reflect.Field pixels;
	private static boolean failed;
	private static final float[] OUT = new float[3];

	private DhGroundWaterLight() {
	}

	/** {r, g, b} 0..1 (the same array each call). */
	static float[] now(Minecraft mc, float partial) {
		try {
			if (!failed && pixels == null) pixels = net.minecraftforge.fml.util.ObfuscationReflectionHelper.findField(LightTexture.class, "f_109871_");
			NativeImage img = failed ? null : (NativeImage) pixels.get(mc.gameRenderer.lightTexture());
			if (img != null) {
				// (LightTexture writes x = block light, y = sky light; ABGR)
				int abgr = img.getPixelRGBA(0, 15);
				OUT[0] = (abgr & 255) / 255f;
				OUT[1] = (abgr >> 8 & 255) / 255f;
				OUT[2] = (abgr >> 16 & 255) / 255f;
				return OUT;
			}
		} catch (Throwable notReadable) {
			if (!failed) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[DhGround] FAR-MESH: the light map is not readable here; the water's light from the sky's darkness instead");
			failed = true;
		}
		float k = mc.level == null ? 1 : mc.level.getSkyDarken(partial) * 0.95f + 0.05f;
		float v = 0.96f * k + 0.03f;
		OUT[0] = OUT[1] = v;
		OUT[2] = Math.min(1, v * 1.05f);
		return OUT;
	}
}
