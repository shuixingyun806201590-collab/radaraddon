package com.yourname.radaraddon.world;

import net.minecraft.core.SectionPos;

/** VSPEED-2, {@link FastPlayerPlace}: the chunk a world's distance manager has a too-fast player in, when it is not the player's own. */
public final class FastPlayerPlaced {
	public final Object manager;
	public final SectionPos section;
	public final int x, z;

	public FastPlayerPlaced(Object manager, SectionPos section) {
		this.manager = manager;
		this.section = section;
		this.x = section.x();
		this.z = section.z();
	}
}
