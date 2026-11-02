package com.yourname.radaraddon.ai.ground.gun;

import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * GV-3: one AI tank's turret under {@link GroundGunRegistry}: its mount, gunnery and (debug / until GV-4) a target —
 * an entity followed by UUID or a fixed world point — plus the auto-fire switch. Top-level class.
 */
public final class GroundGunEntry {
	final ServerLevel level;
	final GroundTurretMount mount;
	final GroundGunnery gunnery;
	@Nullable
	UUID targetEntity;
	@Nullable
	double[] targetPoint;
	boolean autoFire;
	/** Set by GV-4 / GV-5 when they drive the gunnery themselves: the registry then only ticks it. */
	boolean external;
	int deadTicks;

	GroundGunEntry(ServerLevel level, GroundTurretMount mount, GroundGunnery gunnery) {
		this.level = level;
		this.mount = mount;
		this.gunnery = gunnery;
	}

	public GroundGunnery gunnery() {
		return gunnery;
	}

	public long shipId() {
		return mount.shipId();
	}

	public GroundTurretMount mount() {
		return mount;
	}

	public ServerLevel level() {
		return level;
	}
}
