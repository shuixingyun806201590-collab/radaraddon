package com.yourname.radaraddon.limb;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/**
 * LIMB-1 what an assembly / putting back did: on success the part table (one part entity per moving segment, in order)
 * and each joint's distance from the base; always what to tell the player. Top-level class (server tick data).
 */
public final class LimbAssembly {
	@Nullable
	public final List<UUID> parts;
	public final int[] joints;
	public final Component message;

	LimbAssembly(@Nullable List<UUID> parts, int[] joints, Component message) {
		this.parts = parts;
		this.joints = joints;
		this.message = message;
	}

	public boolean ok() {
		return parts != null;
	}

	static LimbAssembly failed(Component message) {
		return new LimbAssembly(null, new int[0], message);
	}
}
