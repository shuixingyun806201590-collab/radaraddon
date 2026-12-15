package com.yourname.radaraddon.limb;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/**
 * LIMB-1 / LIMB-2 what an assembly / putting back did: on success the part table (one part entity per moving segment, in
 * order), each hinge ({k0, a0, b0, n}, LimbChain#hinges) and the foot cell ({k, a, b}, LIMB-3 {@link LimbLeg#footCell});
 * always what to tell the player. Top-level class (server tick data).
 */
public final class LimbAssembly {
	@Nullable
	public final List<UUID> parts;
	public final int[][] hinges;
	@Nullable
	public final int[] foot;
	public final Component message;
	/** LIMB-8b: the super glue taken off with the parts: {segment, minX, minY, minZ, maxX, maxY, maxZ} relative to the base. */
	public final List<double[]> glue;
	/** LIMB-10: a claw on the tip cell (the limb is a tentacle; for a segment put back: the last segment's tip). */
	public final boolean claw;
    boolean lance;
    LimbAssembly withLance(boolean value) { lance=value; return this; }

	LimbAssembly(@Nullable List<UUID> parts, int[][] hinges, @Nullable int[] foot, Component message) {
		this(parts, hinges, foot, message, List.of());
	}

	LimbAssembly(@Nullable List<UUID> parts, int[][] hinges, @Nullable int[] foot, Component message, List<double[]> glue) {
		this(parts, hinges, foot, message, glue, false);
	}

	LimbAssembly(@Nullable List<UUID> parts, int[][] hinges, @Nullable int[] foot, Component message, List<double[]> glue, boolean claw) {
		this.claw = claw;
		this.glue = glue;
		this.parts = parts;
		this.hinges = hinges;
		this.foot = foot;
		this.message = message;
	}

	public boolean ok() {
		return parts != null;
	}

	static LimbAssembly failed(Component message) {
		return new LimbAssembly(null, new int[0][], null, message);
	}
}
