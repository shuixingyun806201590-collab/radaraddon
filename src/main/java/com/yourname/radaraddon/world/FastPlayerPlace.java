package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * VSPEED-2, many fast players at once: where a world's distance manager has a player that is too fast for chunks to be made
 * about it ({@link ChunkDemand}).
 * <p>
 * Vanilla tells the manager of every chunk border a player crosses: the player is taken out of the one chunk and put into
 * the next, and the manager works its "how far is the nearest player" out again for everything within 32 chunks of both,
 * whatever the view distance is (65 x 65 chunks, each asked about its eight neighbours). At walking pace that is nothing.
 * At 200 m/s it is a dozen times a second for each player, and with twelve such players it was most of what the server's
 * thread did: 23 of 40 samples of that thread, outside any tick's own work, 5 to 10 ticks a second where six such players
 * ran at 20 (11-18, container). Nothing is gained by it: the player tickets it leads to are held back while the player is
 * that fast, or are for chunks that are saved, and those come a fraction of a second sooner or later either way.
 * <p>
 * So such a player is told to the manager not chunk by chunk but when it has come more than REACH chunks from where the
 * manager has it, and is then put REACH chunks further on the way it goes: the manager's place for it is never more than
 * REACH chunks off, before or behind, and moves a fifth as often. When the player is no longer that fast it is put where
 * it is, in the same tick ({@link #settle}). Vanilla always takes a player out of where it believes it to be; that is
 * turned into where it really was put, here, every time, or the manager would look for it in a chunk it is not in.
 * <p>
 * Server thread only. Other mods that watch the two calls from inside them (C2ME's no-tick view distance does) see what
 * the manager sees: a call that is left out does not reach them, one that is made with another place has that place.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FastPlayerPlace {
	/** Chunks the manager's place for a too-fast player may be off, either way. */
	public static final int REACH = 2;
	/** Chunks: further than this from where the manager has it in one go is a journey, not flight; the player is put where it is. */
	private static final int JUMP = 12;
	private static final Map<ServerPlayer, FastPlayerPlaced> PLACED = new IdentityHashMap<>();
	private static ServerPlayer moving;
	private static boolean skipAdd, relocate, pass, broken;
	private static int fromX, fromZ;
	private static long left, moved, settled;

	private FastPlayerPlace() {
	}

	/** Vanilla is about to follow a player's move (ChunkMap.move); always paired with {@link #moveEnd}. */
	public static void moveBegin(ServerPlayer player) {
		if (!RiderChunkGate.onServerThread()) return;
		moving = player;
		skipAdd = relocate = false;
	}

	/** A tick begins: never inside a move. (A move that threw between its two halves must not leave the next call taken for the second.) */
	public static void tickStart() {
		moving = null;
		skipAdd = relocate = false;
	}

	public static void moveEnd() {
		if (!RiderChunkGate.onServerThread()) return;
		moving = null;
		skipAdd = relocate = false;
	}

	/** Where the vanilla distance graph currently counts this player, including a coarsened fast placement. */
	static SectionPos center(Object manager, ServerPlayer player) {
		FastPlayerPlaced has = PLACED.get(player);
		if (has == null || has.manager != manager) return player.getLastSectionPos();
		return has.section;
	}

	/**
	 * Has this manager the player somewhere else than vanilla believes? (This mod's own guard against a player taken out of a
	 * chunk that holds nobody, MixinDistanceManagerNullPlayerSet, asks: it is woven into the same call and must not call the
	 * taking-out off before it is turned to where the player really is.)
	 */
	public static boolean placed(Object manager, ServerPlayer player) {
		FastPlayerPlaced has = PLACED.get(player);
		return has != null && has.manager == manager;
	}

	/** The manager is asked to take a player out of the chunk `at`. True: leave it be, it is seen to here. */
	public static boolean remove(Object manager, SectionPos at, ServerPlayer player) {
		if (pass || !RiderChunkGate.onServerThread()) return false;
		FastPlayerPlaced has = PLACED.get(player);
		if (has != null && has.manager != manager) has = null;
		// (once something went wrong nobody new is placed, but whoever still is must be taken out of where it was put)
		if (moving == player && !broken && !player.isSpectator() && VsAheadConfig.coarsePlace() && RiderChunkGate.tooFast(player)) {
			// (vanilla has already set the player's own "last section" to where it is now)
			SectionPos real = player.getLastSectionPos();
			int cx = has != null ? has.x : at.x(), cz = has != null ? has.z : at.z();
			int far = Math.max(Math.abs(real.x() - cx), Math.abs(real.z() - cz));
			if (far <= REACH) {
				if (has == null) PLACED.put(player, new FastPlayerPlaced(manager, at));
				skipAdd = true;
				left++;
				return true;
			}
			if (far <= JUMP) {
				relocate = true;
				fromX = cx;
				fromZ = cz;
			}
		}
		if (has == null) return false;
		PLACED.remove(player);
		if (has.x == at.x() && has.z == at.z()) return false;
		call(manager, has.section, player, false);
		return true;
	}

	/** The manager is asked to put a player into the chunk `at`. True: leave it be, it is seen to here. */
	public static boolean add(Object manager, SectionPos at, ServerPlayer player) {
		if (pass || moving != player || !RiderChunkGate.onServerThread()) return false;
		if (skipAdd) {
			skipAdd = false;
			return true;
		}
		if (!relocate) return false;
		relocate = false;
		int dx = at.x() - fromX, dz = at.z() - fromZ, far = Math.max(Math.abs(dx), Math.abs(dz));
		if (far == 0) return false;
		int lx = Math.round((float) dx * REACH / far), lz = Math.round((float) dz * REACH / far);
		if (lx == 0 && lz == 0) return false;
		SectionPos to = SectionPos.of(at.x() + lx, at.y(), at.z() + lz);
		PLACED.put(player, new FastPlayerPlaced(manager, to));
		moved++;
		call(manager, to, player, true);
		return true;
	}

	/**
	 * Once a tick, a world's manager: whoever is not too fast any more (or is switched off, or has become a spectator) is put
	 * where it is. (A player that slows down and stays in its chunk is not told to the manager again by vanilla.)
	 */
	public static void settle(Object manager) {
		if (PLACED.isEmpty() || pass || !RiderChunkGate.onServerThread()) return;
		List<ServerPlayer> back = null;
		boolean on = VsAheadConfig.coarsePlace() && !broken;
		for (Map.Entry<ServerPlayer, FastPlayerPlaced> e : PLACED.entrySet()) {
			if (e.getValue().manager != manager) continue;
			ServerPlayer p = e.getKey();
			if (on && !p.isSpectator() && RiderChunkGate.tooFast(p)) continue;
			if (back == null) back = new ArrayList<>();
			back.add(p);
		}
		if (back == null) return;
		for (ServerPlayer p : back) {
			FastPlayerPlaced has = PLACED.remove(p);
			SectionPos real = p.getLastSectionPos();
			if (has.x == real.x() && has.z == real.z()) continue;
			call(manager, has.section, p, false);
			call(manager, real, p, true);
			settled++;
		}
	}

	private static void call(Object manager, SectionPos at, ServerPlayer player, boolean add) {
		pass = true;
		try {
			if (add) ((DistanceManager) manager).addPlayer(at, player);
			else ((DistanceManager) manager).removePlayer(at, player);
		} catch (RuntimeException e) {
			// (not to be: the manager did not have the player where it was put. From here on vanilla's own way, chunk by chunk.)
			broken = true;
			RadarAddonMod.LOGGER.error("[FastPlayerPlace] the distance manager did not have a fast player where it was put; fast players are told to it chunk by chunk for the rest of this run", e);
		} finally {
			pass = false;
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		PLACED.clear();
		moving = null;
		skipAdd = relocate = pass = broken = false;
		left = moved = settled = 0;
	}

	/** For /radar_vsahead and the bench. */
	public static String status() {
		return "fast players placed by the " + (2 * REACH + 1) + " chunks now " + PLACED.size() + " (border crossings not told " + left + ", told " + moved + ", put back where they are " + settled + ")" + (broken ? "; OFF: see the log" : "");
	}
}
