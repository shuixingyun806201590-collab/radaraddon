package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.world.phys.Vec3;

/**
 * 远距尾烟按相机距离放大，2000 格外仍能看见烟带。
 */
public final class MissileTrailVis {

	public static final float REF = 80.0f;
	public static final float MAX = 18.0f;

	private MissileTrailVis() {
	}

	public static void scale(TextureSheetParticle particle, ClientLevel level, double x, double y, double z) {
		if (particle == null || level == null) {
			return;
		}
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.gameRenderer == null) {
				return;
			}
			Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
			double dist = cam.distanceTo(new Vec3(x, y, z));
			if (dist <= REF) {
				return;
			}
			float mul = (float) Math.min(MAX, dist / REF);
			particle.scale(mul);
		} catch (Throwable ignored) {
		}
	}
}
