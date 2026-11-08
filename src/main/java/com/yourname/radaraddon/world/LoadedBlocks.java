package com.yourname.radaraddon.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import javax.annotation.Nullable;

/**
 * PERF-4: reads that never load a chunk. On a {@link ServerLevel} everything goes through {@code getChunkNow} (a FULL chunk
 * already in memory, no ticket) and reads the {@link LevelChunk} itself. {@code Level.hasChunk} / {@code isLoaded} /
 * {@code hasChunkAt} only check the ticket level: a chunk that is still loading passes them, and the {@code getBlockState} /
 * {@code getHeight} after them then parks the server thread in {@code ServerChunkCache.getChunkBlocking} behind a vanilla
 * UNKNOWN ticket (spark k4o903l3G9 / FbogwVWBFr; census 11-08: 52k UNKNOWN tickets a minute).
 * <p>
 * Client levels never load on a read and fake levels (ponder, schematic) have no chunk map, so they keep their plain reads; so do
 * calls off the server thread, where getChunkNow always answers null.
 * Same rule as {@link ExistingBlockEntities} / CampaignChunks / SensorTickGate; this is only the block-state, height and
 * redstone form of it. Top-level, static, no allocation.
 */
public final class LoadedBlocks {
	/** {@link #height} when the column is not loaded. */
	public static final int NOT_LOADED = Integer.MIN_VALUE;

	private LoadedBlocks() {}

	/**
	 * The server level when {@code level} is one and this is its server thread; else null. getChunkNow answers null on any other
	 * thread (a CC computer thread, a worker), so there the old reads stay (they hand the load to the server thread as before).
	 */
	@Nullable
	private static ServerLevel onServerThread(@Nullable Object level) {
		if (!(level instanceof ServerLevel sl)) return null;
		MinecraftServer server = sl.getServer();
		return server == null || server.isSameThread() ? sl : null;
	}

	/** The FULL chunk at chunk x, z, or null. Server: getChunkNow. Elsewhere: the level's own chunk lookup without loading. */
	@Nullable
	public static LevelChunk chunk(@Nullable Level level, int cx, int cz) {
		if (level == null) return null;
		ServerLevel sl = onServerThread(level);
		if (sl != null) return sl.getChunkSource().getChunkNow(cx, cz);
		return level.hasChunk(cx, cz) ? level.getChunk(cx, cz) : null;
	}

	/** Drop-in for {@code level.hasChunk(cx, cz)} as a guard before reads: on a server only a FULL chunk in memory counts. */
	public static boolean chunkLoaded(@Nullable LevelReader level, int cx, int cz) {
		if (level == null) return false;
		ServerLevel sl = onServerThread(level);
		if (sl != null) return sl.getChunkSource().getChunkNow(cx, cz) != null;
		return level.hasChunk(cx, cz);
	}

	/** Drop-in for {@code level.hasChunkAt(pos)} (no build-height check, as vanilla). */
	public static boolean chunkLoadedAt(@Nullable LevelReader level, @Nullable BlockPos pos) {
		return pos != null && chunkLoaded(level, pos.getX() >> 4, pos.getZ() >> 4);
	}

	/** Drop-in for {@code level.isLoaded(pos)}: inside the build height and {@link #chunkLoaded}. */
	public static boolean loaded(@Nullable LevelReader level, @Nullable BlockPos pos) {
		return level != null && pos != null && !level.isOutsideBuildHeight(pos) && chunkLoaded(level, pos.getX() >> 4, pos.getZ() >> 4);
	}

	/**
	 * The block state, or null when its chunk is not loaded. Equals {@code getBlockState} for a loaded chunk (VOID_AIR outside the
	 * build height). A getter that is not a server level (client, fake level, test world) is read directly, as before.
	 */
	@Nullable
	public static BlockState state(@Nullable BlockGetter getter, BlockPos pos) {
		if (getter == null || pos == null) return null;
		ServerLevel sl = onServerThread(getter);
		if (sl == null) return getter.getBlockState(pos);
		if (sl.isOutsideBuildHeight(pos)) return Blocks.VOID_AIR.defaultBlockState();
		LevelChunk c = sl.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return c == null ? null : c.getBlockState(pos);
	}

	/**
	 * {@code level.getHeight(type, x, z)} for a loaded column, {@link #NOT_LOADED} otherwise (never the build floor that vanilla
	 * answers for an absent chunk). Outside the +-30M world it is sea level + 1, as vanilla.
	 */
	public static int height(@Nullable Level level, Heightmap.Types type, int x, int z) {
		if (level == null) return NOT_LOADED;
		if (x < -30_000_000 || z < -30_000_000 || x >= 30_000_000 || z >= 30_000_000) return level.getSeaLevel() + 1;
		ServerLevel sl = onServerThread(level);
		if (sl == null) return level.hasChunk(x >> 4, z >> 4) ? level.getHeight(type, x, z) : NOT_LOADED;
		LevelChunk c = sl.getChunkSource().getChunkNow(x >> 4, z >> 4);
		return c == null ? NOT_LOADED : c.getHeight(type, x & 15, z & 15) + 1;
	}

	/**
	 * {@code level.getSignal(pos, side)} when {@code pos} and its four horizontal neighbours are in loaded chunks (vanilla reads
	 * them for weak power), else 0: redstone in a chunk that is not there is off.
	 */
	public static int signal(@Nullable Level level, BlockPos pos, Direction side) {
		if (level == null || pos == null) return 0;
		int x = pos.getX(), z = pos.getZ();
		int cx = x >> 4, cz = z >> 4;
		if (!chunkLoaded(level, cx, cz)) return 0;
		if (((x - 1) >> 4) != cx && !chunkLoaded(level, (x - 1) >> 4, cz)) return 0;
		if (((x + 1) >> 4) != cx && !chunkLoaded(level, (x + 1) >> 4, cz)) return 0;
		if (((z - 1) >> 4) != cz && !chunkLoaded(level, cx, (z - 1) >> 4)) return 0;
		if (((z + 1) >> 4) != cz && !chunkLoaded(level, cx, (z + 1) >> 4)) return 0;
		return level.getSignal(pos, side);
	}
}
