package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.tac.GroundGunPort;

/** GV-4 游戏侧：没有炮塔（被打掉 / 未组装）的单位用的空火控：永远不 ready、不开火。顶层类，单例。 */
public final class GroundTacNoGun implements GroundGunPort {
	public static final GroundTacNoGun INSTANCE = new GroundTacNoGun();

	private GroundTacNoGun() {
	}

	@Override
	public void aimAt(double[] worldPos, double[] velMps, double radius) {
	}

	@Override
	public void hold() {
	}

	@Override
	public boolean ready() {
		return false;
	}

	@Override
	public boolean fire() {
		return false;
	}

	@Override
	public int ammo() {
		return 0;
	}

	@Override
	public double aimError() {
		return 180.0;
	}

	@Override
	public String blockReason() {
		return "no turret";
	}
}
