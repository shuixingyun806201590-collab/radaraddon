package com.yourname.radaraddon.limb;

import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/**
 * LB-2 (user 11-18: legs put back into blocks partway lost their outer parts; assembling again did not bring them back),
 * server: an assembled leg's part entities stand where their pose puts them, which on a VS ship is shipyard space. VS
 * keeps only the ship chunks that hold blocks loaded, and an assembled leg's blocks are in its part entities, not in the
 * world - a part out over a ship chunk with no blocks of its own was saved into a chunk nothing loads again, and the base
 * never found it. While a leg is assembled its base holds a short ticket on every chunk a part stands in (renewed every
 * {@link #EVERY} ticks; it lapses {@link #LIFE} ticks after the base stops ticking), so those chunks load and unload with
 * the base. Level 33 (FULL): the chunk's entities are loaded and can be looked up; nothing around it loads. Top-level class.
 */
public final class LimbPartChunks {
	/** Renewal period and ticket life (ticks). */
	public static final int EVERY = 5, LIFE = 100;
	public static final TicketType<BlockPos> TICKET = TicketType.create("radaraddon_limb_part", Comparator.<BlockPos>naturalOrder(), LIFE);

	private LimbPartChunks() {}

	/** World block of part {@code i}'s anchor in pose {@code pose} (base-relative, LimbKinematics#solve) of the base at {@code base}. */
	public static BlockPos anchor(BlockPos base, double[] p) {
		return BlockPos.containing(base.getX() + p[0], base.getY() + p[1], base.getZ() + p[2]);
	}

	/** Holds the chunk of every part anchor in {@code pose} (and its rest anchor) loaded for the next {@link #LIFE} ticks. */
	public static void keep(ServerLevel level, BlockPos base, double[][] pose, double[][] rest) {
		long own = ChunkPos.asLong(base);
		for (double[][] set : new double[][][] {pose, rest}) {
			if (set == null) {
				continue;
			}
			for (double[] p : set) {
				ChunkPos c = new ChunkPos(anchor(base, p));
				if (c.toLong() != own) {
					level.getChunkSource().addRegionTicket(TICKET, c, 0, base.immutable());
				}
			}
		}
	}

	/** Whether the entities of the chunk holding {@code pos} are loaded (a part there that cannot be found is gone). */
	public static boolean entitiesLoaded(ServerLevel level, BlockPos pos) {
		return level.areEntitiesLoaded(ChunkPos.asLong(pos));
	}
}
