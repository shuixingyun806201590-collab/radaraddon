package com.yourname.radaraddon.dh;

import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;

/** PL-024 A: hears what a command of Distant Horizons answers (its "pregen status" has no other way out). */
public final class DhCommandEar implements CommandSource {
	public final StringBuilder heard = new StringBuilder();

	@Override
	public void sendSystemMessage(Component message) {
		if (heard.length() < 2000) heard.append(message.getString()).append(' ');
	}

	@Override
	public boolean acceptsSuccess() {
		return true;
	}

	@Override
	public boolean acceptsFailure() {
		return true;
	}

	@Override
	public boolean shouldInformAdmins() {
		return false;
	}
}
