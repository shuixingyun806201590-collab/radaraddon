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
	private static Method track, loaded;
	private static java.lang.reflect.Field view;
	private static long deferred, sentLater, wentOtherWay, leftView, dropped, full, mostOwed, mostInTick, lastTick;
	private static final long[] TAKE = new long[256];

	private ChunkSendSpread() {
	}

	private static boolean on() {
		return !broken && (VsAheadConfig.spreadSends() || VsAheadConfig.adaptiveFlightRadius()) && !otherMod() && RiderChunkGate.onServerThread();
	}

    static boolean available() {
        if (!broken && track == null) {
            try {
                track = method();
                loaded = find(ChunkMap.class, new String[]{"playerLoadedChunk", "m_183760_"}, ServerPlayer.class,
                        MutableObject.class, net.minecraft.world.level.chunk.LevelChunk.class);
            }
            catch (NoSuchMethodException ex) {
                broken = true;
                RadarAddonMod.LOGGER.error("[ChunkSendSpread] vanilla tracking unavailable; adaptive terrain radius disabled", ex);
            }
        }
        return !broken;
    }
    static int owed(ServerPlayer p) { ChunkSendOwed o = OWED.get(p); return o == null ? 0 : o.queue.size(); }
    static void removeOwed(ServerPlayer p, long key) { ChunkSendOwed o = OWED.get(p); if (o != null) o.queue.remove(key); }
    static void enqueue(ServerPlayer p, long key) {
        if (otherMod()) {
            // Hand the request directly to the existing external pacer. Do not stack our OWED queue behind it.
            send(p.serverLevel().getChunkSource().chunkMap, p, new ChunkPos(key));
            return;
        }
        int x = ChunkSendQueue.x(key), z = ChunkSendQueue.z(key);
        if (Math.max(Math.abs(x - p.getLastSectionPos().x()), Math.abs(z - p.getLastSectionPos().z())) <= NEAR
                && ticking(p.serverLevel().getChunkSource().chunkMap, x, z)) {
            send(p.serverLevel().getChunkSource().chunkMap, p, new ChunkPos(key));
            return;
        }
        ChunkSendOwed o = OWED.computeIfAbsent(p, k -> new ChunkSendOwed());
        if (o.world != p.serverLevel()) { o.queue.clear(); o.world = p.serverLevel(); }
        o.queue.offer(key);
    }

	/**
	 * Mods that pace chunk sending themselves (VsAheadConfig yieldToMods, mod ids; the user's "Chunk Sending": id to be had from
	 * its jar, not guessed): with one of them loaded this stands aside wholly, two pacers would stack.
	 */
	private static String other;

	static boolean otherMod() {
		if (other == null) {
			other = "";
			for (String id : VsAheadConfig.yieldToMods()) {
				if (net.minecraftforge.fml.ModList.get() != null && net.minecraftforge.fml.ModList.get().isLoaded(id.trim())) {
					other = id.trim();
					RadarAddonMod.LOGGER.info("[ChunkSendSpread] {} is installed and paces chunk sending itself: chunks to fast players are left to it", other);
					break;
				}
			}
		}
		return !other.isEmpty();
	}

    static String pacerMod() { otherMod(); return other; }

	/** Vanilla (`map`) is about to send chunk (cx, cz) to a player that has just come to see it. True: owed instead, vanilla is to do nothing. */
	public static boolean defer(ChunkMap map, ServerPlayer player, int cx, int cz) {
		if (passing || !on() || player.isSpectator()) return false;
		// (AIRC review: this hook runs before vanilla's own "same world" test; only a player of this map's world)
		ServerLevel level = player.serverLevel();
		if (level.getChunkSource().chunkMap != map) return false;
		// (vanilla must be callable before anything is owed: else nothing is ever held back)
		if (track == null) {
			try {
				track = method();
			} catch (NoSuchMethodException e) {
				broken = true;
				RadarAddonMod.LOGGER.error("[ChunkSendSpread] vanilla's updateChunkTracking not found; chunks are sent vanilla's way", e);
				return false;
			}
		}
		long now = System.nanoTime(), tick = RiderChunkGate.ticks();
		ChunkSendOwed owed = OWED.get(player);
		boolean adaptive = FlightChunkRadius.manages(player);
        if (!adaptive && !VsAheadConfig.spreadSends()) return false;
        boolean fast = adaptive || RiderChunkGate.tooFast(player);
		if (owed == null) {
			if (!fast) return false;
			OWED.put(player, owed = new ChunkSendOwed());
		}
		if (!owed.spread(fast, now, tick)) return false;
		SectionPos at = player.getLastSectionPos();
		int far = Math.max(Math.abs(cx - at.x()), Math.abs(cz - at.z()));
		if (far <= NEAR || far > FAR) return false;
		if (owed.world != level) {
			owed.queue.clear();
			owed.world = level;
		}
		// (not ready, ticking, as vanilla wants it: vanilla sends nothing now either, and sends it itself when it is; see playerLoadedChunk)
		if (!ticking(map, cx, cz)) return false;
		if (!owed.queue.offer(ChunkSendQueue.key(cx, cz))) {
			full++;
			return false;
		}
		deferred++;
		mostOwed = Math.max(mostOwed, owed.queue.size());
		return true;
	}

	/** Vanilla is about to take chunk (cx, cz) away from a player's view. True: it was owed, never sent; nothing is to be taken back. */
	public static boolean forget(ChunkMap map, ServerPlayer player, int cx, int cz) {
		if (passing || OWED.isEmpty() || !RiderChunkGate.onServerThread()) return false;
		if (player.serverLevel().getChunkSource().chunkMap != map) return false;
		ChunkSendOwed owed = OWED.get(player);
		if (owed == null || !owed.queue.remove(ChunkSendQueue.key(cx, cz))) return false;
		leftView++;
		return true;
	}

	/** Vanilla sends a chunk to a player by another way (it has just become ready): no longer owed. */
	public static void sent(ServerPlayer player, ChunkPos pos) {
		if (passing || FlightChunkRadius.manages(player) || OWED.isEmpty() || !RiderChunkGate.onServerThread()) return;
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
			// (vanilla cannot be called: nothing more is tried; owed chunks go when they leave the view and come into it again)
			if (broken) continue;
			// (switched off meanwhile: everything owed goes now, as vanilla would have sent it)
			int n = FlightChunkRadius.take(p, owed.queue, off && !FlightChunkRadius.manages(p) ? TAKE.length : Math.min(per, TAKE.length), TAKE);
			ChunkMap map = p.serverLevel().getChunkSource().chunkMap;
			SectionPos at = p.getLastSectionPos();
			int range = viewDistance(map);
			for (int i = 0; i < n; i++) {
				int cx = ChunkSendQueue.x(TAKE[i]), cz = ChunkSendQueue.z(TAKE[i]);
				// (AIRC review 11-23: checked again before it goes; out of the view by now is just no longer owed)
				if ((range > 0 && !ChunkMap.isChunkInRange(cx, cz, at.x(), at.z(), range)) || !FlightChunkRadius.allows(p, cx, cz)) {
					leftView++;
					continue;
				}
				if (!send(map, p, new ChunkPos(cx, cz))) {
					// (could not call vanilla: what was taken out is owed again, not lost; from here on vanilla's own way)
					for (int j = i; j < n; j++) owed.queue.offer(TAKE[j]);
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
        if (FlightChunkRadius.manages(p)) {
            // A previously delivered outer chunk can be FULL without block ticking (simulation distance < view).
            // updateChunkTracking only uses getTickingChunk; restoring through it alone leaves that chunk owed forever.
            // Reuse the native packet/watch/entity path with this already resident FULL chunk; never request terrain.
            var chunk = p.serverLevel().getChunkSource().getChunkNow(pos.x, pos.z);
            if (chunk != null) {
                try {
                    if (loaded == null) loaded = find(ChunkMap.class, new String[]{"playerLoadedChunk", "m_183760_"}, ServerPlayer.class,
                            MutableObject.class, net.minecraft.world.level.chunk.LevelChunk.class);
                    passing = true;
                    loaded.invoke(map, p, new MutableObject<>(), chunk);
                    return true;
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    broken = true;
                    RadarAddonMod.LOGGER.error("[ChunkSendSpread] cannot restore resident terrain through vanilla packet path", ex);
                    return false;
                } finally { passing = false; }
            }
        }
		return tracking(map, p, pos, false, true);
    }

    static boolean unwatch(ChunkMap map, ServerPlayer p, ChunkPos pos) {
        return tracking(map, p, pos, true, false);
    }

    private static boolean tracking(ChunkMap map, ServerPlayer p, ChunkPos pos, boolean was, boolean load) {
		try {
			if (track == null) track = method();
			passing = true;
			track.invoke(map, p, pos, new MutableObject<>(), was, load);
			return true;
		} catch (ReflectiveOperationException | RuntimeException ex) {
			broken = true;
			RadarAddonMod.LOGGER.error("[ChunkSendSpread] vanilla's updateChunkTracking could not be called; chunks are sent vanilla's way from now on (owed ones at once)", ex);
			return false;
		} finally {
			passing = false;
		}
	}

	private static Method visible, tickingChunk;

	static net.minecraft.server.level.ChunkHolder visibleHolder(ChunkMap map, long key) throws ReflectiveOperationException {
		if (visible == null) visible = find(ChunkMap.class, new String[] {"getVisibleChunkIfPresent", "m_140327_"}, long.class);
		return (net.minecraft.server.level.ChunkHolder) visible.invoke(map, key);
	}

	/** Is the chunk there and ticking (what vanilla's updateChunkTracking sends)? By reflection; if that fails, loaded (FULL) is taken. */
	static boolean ticking(ChunkMap map, int cx, int cz) {
		try {
			if (tickingChunk == null) {
				tickingChunk = find(net.minecraft.server.level.ChunkHolder.class, new String[] {"getTickingChunk", "m_140085_"});
			}
			Object holder = visibleHolder(map, ChunkPos.asLong(cx, cz));
			return holder != null && tickingChunk.invoke(holder) != null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return true; // (cannot tell: owed; if it is not ready, vanilla sends it when it is and it is no longer owed)
		}
	}

	private static Method find(Class<?> c, String[] names, Class<?>... args) throws NoSuchMethodException {
		for (String name : names) {
			try {
				Method m = c.getDeclaredMethod(name, args);
				m.setAccessible(true);
				return m;
			} catch (NoSuchMethodException tryNext) {
				// the other name
			}
		}
		throw new NoSuchMethodException(c.getName() + "." + names[0]);
	}

	/** ChunkMap's own view distance (its field, by either name); 0 when it cannot be read (then not checked). */
	static int viewDistance(ChunkMap map) {
		try {
			if (view == null) {
				for (String name : new String[] {"viewDistance", "f_140126_"}) {
					try {
						view = ChunkMap.class.getDeclaredField(name);
						view.setAccessible(true);
						break;
					} catch (NoSuchFieldException tryNext) {
						// the other name
					}
				}
			}
			return view == null ? 0 : view.getInt(map);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 0;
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
