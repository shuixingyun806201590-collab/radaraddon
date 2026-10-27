package com.yourname.radaraddon.ai.ship.core;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Where the ship AI cores are (SH-2): block entities report in on load and out on removal / unload; {@link #bow} finds a ship's core (the
 * hull a core sits on is looked up the first time it is asked, VsPhysics.shipAt, then kept) and returns its FACING as the ship-local bow.
 * Server thread. Top-level class; ShipCoreSpot is its top-level record type.
 */
public final class ShipCores {
	private static final List<ShipCoreSpot> SPOTS = new ArrayList<>();

	private ShipCores() {
	}

	static void loaded(Level level, BlockPos pos) {
		for (ShipCoreSpot s : SPOTS) if (s.level == level && s.pos.equals(pos)) return;
		SPOTS.add(new ShipCoreSpot(level, pos.immutable()));
	}

	static void removed(Level level, BlockPos pos) {
		for (Iterator<ShipCoreSpot> it = SPOTS.iterator(); it.hasNext(); ) {
			ShipCoreSpot s = it.next();
			if (s.level == level && s.pos.equals(pos)) it.remove();
		}
	}

	/** The ship-local bow {x, y, z} of ship {@code sid}'s core in this level (its FACING), or null when it carries none. */
	public static double[] bow(Level level, long sid) {
		if (sid <= 0) return null;
		for (ShipCoreSpot s : SPOTS) {
			if (s.level != level) continue;
			if (s.shipId == 0) s.shipId = VsPhysics.shipId(VsPhysics.shipAt(level, s.pos));
			if (s.shipId != sid) continue;
			BlockState st = level.getBlockState(s.pos);
			if (!(st.getBlock() instanceof ShipCoreBlock)) continue;
			Direction d = st.getValue(HorizontalDirectionalBlock.FACING);
			return new double[]{d.getStepX(), d.getStepY(), d.getStepZ()};
		}
		return null;
	}

	public static void clear() {
		SPOTS.clear();
	}
}
