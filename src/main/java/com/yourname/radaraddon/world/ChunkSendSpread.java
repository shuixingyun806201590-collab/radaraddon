package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.commons.lang3.mutable.MutableObject;

import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * VSPEED-3: chunks that come into the view of a fast player are sent a few a tick, not all at once.
 * <p>
 * Vanilla (1.20.1) sends every chunk that comes into a player's view the moment it does, with no limit. A player that is
 * too fast for new chunks to be made (VSPEED-2, {@link RiderChunkGate#tooFast}) and is placed coarsely
 * ({@link FastPlayerPlace}) moves its view on by several chunks at a time; flying into land that is loaded already (a base,
 * many ships), hundreds of chunks with all their block entities reach the client in a second or two, and it builds them all
 * at once (PL-025 problem 1: single-digit frames near bases, not over the wild).
 * <p>
 * So for such a player, and for {@link ChunkSendOwed#AFTER} after it slows down, a chunk that comes into its view and is
 * ready to be sent is not sent there and then but owed ({@link ChunkSendQueue}); each tick the nearest `sendPerTick` owed
 * are sent, through vanilla's own updateChunkTracking (the same packet, the same Forge watch event). Never held back: the
 * chunks within NEAR of the player's own; one not ready (vanilla would not send it either; it goes out when it is ready,
 * by vanilla, and is then no longer owed); one far outside any view (a ship's chunks in the shipyard). An owed chunk that
 * leaves the view is just no longer owed: it was never sent, so nothing is taken back (no forget packet, no unwatch event).
 * Whether a chunk is seen at all is vanilla's to say, as before; only when it is sent changes.
 * <p>
 * Server thread only; ChunkMap's two methods are woven at their heads (MixinChunkMapSendSpread). Vanilla's
 * updateChunkTracking is called back by reflection, by either of its names.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ChunkSendSpread {
	/** Chunks (the larger axis) about the player's own that are always sent at once; past FAR, not a view's (shipyard). */
	public static final int NEAR = 2, FAR = 40;
	private static final Map<ServerPlayer, ChunkSendOwed> OWED = new IdentityHashMap<>();
	private static boolean passing, broken;
	private static Method track;
	private static long deferred, sentLater, wentOtherWay, leftView, dropped, full, mostOwed, mostInTick, lastTick;
	private static final long[] TAKE = new long[256];

	private ChunkSendSpread() {
	}

	private static boolean on() {
		return !broken && VsAheadConfig.spreadSends() && RiderChunkGate.onServerThread();
	}

	/** Vanilla is about to send chunk (cx, cz) to a player that has just come to see it. True: owed instead, vanilla is to do nothing. */
	public static boolean defer(ServerPlayer player, int cx, int cz) {
		if (passing || !on() || player.isSpectator()) return false;
		long now = System.nanoTime(), tick = RiderChunkGate.ticks();
		ChunkSendOwed owed = OWED.get(player);
		boolean fast = RiderChunkGate.tooFast(player);
		if (owed == null) {
			if (!fast) return false;
			OWED.put(player, owed = new ChunkSendOwed());
		}
		if (!owed.spread(fast, now, tick)) return false;
		SectionPos at = player.getLastSectionPos();
		int far = Math.max(Math.abs(cx - at.x()), Math.abs(cz - at.z()));
		if (far <= NEAR || far > FAR) return false;
		ServerLevel level = player.serverLevel();
		if (owed.world != level) {
			owed.queue.clear();
			owed.world = level;
		}
		// (not ready: vanilla sends nothing now either, and sends it itself when it is; see playerLoadedChunk)
		if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
		if (!owed.queue.offer(ChunkSendQueue.key(cx, cz))) {
			full++;
			return false;
		}
		deferred++;
		mostOwed = Math.max(mostOwed, owed.queue.size());
		return true;
	}

	/** Vanilla is about to take chunk (cx, cz) away from a player's view. True: it was owed, never sent; nothing is to be taken back. */
	public static boolean forget(ServerPlayer player, int cx, int cz) {
		if (passing || OWED.isEmpty() || !RiderChunkGate.onServerThread()) return false;
		ChunkSendOwed owed = OWED.get(player);
		if (owed == null || !owed.queue.remove(ChunkSendQueue.key(cx, cz))) return false;
		leftView++;
		return true;
	}

	/** Vanilla sends a chunk to a player by another way (it has just become ready): no longer owed. */
	public static void sent(ServerPlayer player, ChunkPos pos) {
		if (passing || OWED.isEmpty() || !RiderChunkGate.onServerThread()) return;
		ChunkSendOwed owed = OWED.get(player);
		if (owed != null && owed.queue.remove(pos.toLong())) wentOtherWay++;
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END || OWED.isEmpty()) return;
		long now = System.nanoTime(), tick = RiderChunkGate.ticks();
		int per = VsAheadConfig.sendPerTick(), inTick = 0;
		boolean off = !VsAheadConfig.spreadSends() || broken;
		for (Iterator<Map.Entry<ServerPlayer, ChunkSendOwed>> it = OWED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<ServerPlayer, ChunkSendOwed> en = it.next();
			ServerPlayer p = en.getKey();
			ChunkSendOwed owed = en.getValue();
			if (p.hasDisconnected() || p.isRemoved() || owed.world != null && owed.world != p.serverLevel()) {
				// (gone, or in another world: what was owed there is not its to see any more; vanilla took it out of that view)
				dropped += owed.queue.size();
				it.remove();
				continue;
			}
			// (switched off meanwhile: everything owed goes now, as vanilla would have sent it)
			int n = owed.queue.take(p.getLastSectionPos().x(), p.getLastSectionPos().z(), off ? TAKE.length : Math.min(per, TAKE.length), TAKE);
			ChunkMap map = p.serverLevel().getChunkSource().chunkMap;
			for (int i = 0; i < n; i++) {
				if (!send(map, p, new ChunkPos(ChunkSendQueue.x(TAKE[i]), ChunkSendQueue.z(TAKE[i])))) {
					// (could not call vanilla: from here on vanilla's own way; what is owed is sent at once)
					break;
				}
				sentLater++;
				inTick++;
			}
			if (owed.idle(now, tick)) it.remove();
		}
		mostInTick = Math.max(mostInTick, inTick);
		lastTick = inTick;
	}

	private static boolean send(ChunkMap map, ServerPlayer p, ChunkPos pos) {
		try {
			if (track == null) track = method();
			passing = true;
			track.invoke(map, p, pos, new MutableObject<>(), false, true);
			return true;
		} catch (ReflectiveOperationException | RuntimeException ex) {
			broken = true;
			RadarAddonMod.LOGGER.error("[ChunkSendSpread] vanilla's updateChunkTracking could not be called; chunks are sent vanilla's way from now on (owed ones at once)", ex);
			return false;
		} finally {
			passing = false;
		}
	}

	private static Method method() throws NoSuchMethodException {
		for (String name : new String[] {"updateChunkTracking", "m_183754_"}) {
			try {
				Method m = ChunkMap.class.getDeclaredMethod(name, ServerPlayer.class, ChunkPos.class, MutableObject.class, boolean.class, boolean.class);
				m.setAccessible(true);
				return m;
			} catch (NoSuchMethodException tryNext) {
				// the other name
			}
		}
		throw new NoSuchMethodException("ChunkMap.updateChunkTracking");
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		OWED.clear();
		passing = broken = false;
		deferred = sentLater = wentOtherWay = leftView = dropped = full = mostOwed = mostInTick = lastTick = 0;
	}

	/** For /radar_vsahead and the bench. */
	public static String status() {
		int owed = 0;
		for (ChunkSendOwed o : OWED.values()) owed += o.queue.size();
		return "chunks sent a few a tick to fast players: owed now " + owed + " (players " + OWED.size() + "); held back " + deferred + ", sent later " + sentLater
			+ ", sent by vanilla once ready " + wentOtherWay + ", left the view unsent " + leftView + ", dropped " + dropped + ", sent at once (full) " + full
			+ "; most owed " + mostOwed + ", most sent in a tick " + mostInTick + ", last tick " + lastTick + (broken ? "; OFF: see the log" : "");
	}
}
