package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.tac.GroundGunPort;

/**
 * GV-4 游戏侧：战术层 → GV-3 火控（{@link GroundGunnery}）。建单位时调 {@code GroundGunRegistry.external(船号, true)}，注册表只 tick 不再自己瞄；
 * 火控本身仍由 {@code GroundGunRegistry} 在服务端 tick 末尾 tick。顶层类。
 */
public final class GroundTacGun implements GroundGunPort {
	public final GroundGunnery gunnery;

	public GroundTacGun(GroundGunnery gunnery) {
		this.gunnery = gunnery;
	}

	@Override
	public void aimAt(double[] worldPos, double[] velMps, double radius) {
		gunnery.aimAt(worldPos, velMps, radius);
	}

	@Override
	public void hold() {
		gunnery.hold();
	}

	@Override
	public boolean ready() {
		return gunnery.ready();
	}

	@Override
	public boolean fire() {
		return gunnery.fire();
	}

	@Override
	public int ammo() {
		return gunnery.ammo();
	}

	@Override
	public double aimError() {
		return gunnery.aimError();
	}

	@Override
	public String blockReason() {
		return gunnery.blockReason();
	}

	@Override
	public double[] muzzleWorld() {
		return gunnery.muzzle();
	}

	@Override
	public boolean limited() {
		return gunnery.limited();
	}

	@Override
	public double heading() {
		return gunnery.gunHeading();
	}
}
