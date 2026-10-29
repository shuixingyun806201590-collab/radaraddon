package com.yourname.radaraddon.ai.ship;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

import java.util.function.Predicate;

/** ShipAttackLog's entity filter (a top-level class, no lambda on the tick path): live projectiles only. */
public final class ShipIncomingFilter implements Predicate<Entity> {
	@Override
	public boolean test(Entity e) {
		return e instanceof Projectile && e.isAlive();
	}
}
