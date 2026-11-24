package com.yourname.radaraddon.bread.rpg;

import net.minecraftforge.client.settings.IKeyConflictContext;

/** Key context for the RPG reload binding: active only with an empty RPG in the main hand, conflicts with nothing. */
public final class EmptyRpgHeld implements IKeyConflictContext {
	@Override
	public boolean isActive() {
		return BreadRpgKeys.emptyRpgInHand();
	}

	@Override
	public boolean conflicts(IKeyConflictContext other) {
		return false;
	}
}
