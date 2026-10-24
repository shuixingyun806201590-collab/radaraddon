package com.yourname.radaraddon.ai;

import net.minecraft.world.entity.Entity;

import java.util.function.Function;

/** EntityType.loadEntityRecursive callback for AiContraptions: the loaded entity as is. Top-level class (no lambdas). */
final class AiContraptionPlace implements Function<Entity, Entity> {
	static final AiContraptionPlace INSTANCE = new AiContraptionPlace();

	private AiContraptionPlace() {}

	@Override
	public Entity apply(Entity e) {
		return e;
	}
}
