package com.yourname.radaraddon.ai;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

/** One feud of {@link AiFeud}: two ships of one dimension hostile to each other until a game tick. Top-level class. */
public final class AiFeudPair {
	public final long a, b;
	public final ResourceKey<Level> dimension;
	public final long until;
	/** Fixed world-space midpoint at admission; null when either ship had no usable pose. */
	public final Vec3 center;
	/** TAOV blueprint names when the feud began (AiInfoName); "" for a hull without a TAOV AI network. */
	public final String nameA, nameB;
	/** Consecutive checks either ship was not loaded (AiFeud ticks only). */
	int missing;

	AiFeudPair(long a, long b, ResourceKey<Level> dimension, long until, String nameA, String nameB, Vec3 center) {
		this.a = a;
		this.b = b;
		this.dimension = dimension;
		this.until = until;
		this.center = center;
		this.nameA = nameA == null ? "" : nameA;
		this.nameB = nameB == null ? "" : nameB;
	}

	boolean matches(long x, long y) {
		return x == a && y == b || x == b && y == a;
	}

	long other(long id) {
		return id == a ? b : id == b ? a : 0L;
	}

	String label() {
		return a + (nameA.isEmpty() ? "" : "(" + nameA + ")") + " <-> " + b + (nameB.isEmpty() ? "" : "(" + nameB + ")");
	}
}
