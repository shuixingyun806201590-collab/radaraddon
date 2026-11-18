package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * VFX-HIT-2: one camera-relative vertex of a hit effect particle, in the layout its batch was begun with
 * ({@link HitVfxRenderType#entity()}): vanilla PARTICLE (position, uv, colour, light) or, under BSL, NEW_ENTITY (position,
 * colour, uv, overlay, light, normal) with emissive colours. Top-level, static only.
 */
public final class HitVfxVertex {
	private HitVfxVertex() {}

	/** The particle's batch is one of ours and must stay empty this frame (shadow pass). */
	public static boolean skip(ParticleRenderType type) {
		return type instanceof HitVfxRenderType t && t.skip();
	}

	/** The particle's batch takes NEW_ENTITY vertices with emissive colours. */
	public static boolean entity(ParticleRenderType type) {
		return type instanceof HitVfxRenderType t && t.entity();
	}

	public static void put(VertexConsumer b, boolean entity, double x, double y, double z, float u, float v, float r, float g, float bl,
	                       float a, int light) {
		if (!entity) {
			b.vertex(x, y, z).uv(u, v).color(r, g, bl, a).uv2(light).endVertex();
			return;
		}
		b.vertex(x, y, z).color(ch(r), ch(g), ch(bl), Math.max(0, Math.min(255, Math.round(a * 255f)))).uv(u, v)
				.overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0f, 1f, 0f).endVertex();
	}

	private static int ch(float c) {
		return HitVfxRenderType.emissive(Math.max(0, Math.min(255, Math.round(c * 255f))));
	}
}
