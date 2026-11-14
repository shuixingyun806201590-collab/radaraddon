package com.yourname.radaraddon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;

import javax.annotation.Nullable;

/** PC-1: the local rider's keys for the parachute they fly: {forward, strafe (left +), jump}. Top-level class. */
public final class ParachuteClientInput {
	private ParachuteClientInput() {}

	@Nullable
	public static double[] read() {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) {
			return null;
		}
		Input in = p.input;
		return new double[] {in.forwardImpulse, in.leftImpulse, in.jumping ? 1.0 : 0.0};
	}
}
