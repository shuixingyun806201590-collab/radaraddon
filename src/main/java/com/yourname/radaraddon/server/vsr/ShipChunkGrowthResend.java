package com.yourname.radaraddon.server.vsr;

import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;

/**
 * LIMB-14b (user 11-19 「我无法继续向外面搭建方块 只能重新复制这个vs实体才行」「有时候会出这个bug」「放上后看不见」): a ship
 * shipyard chunk that gets its first blocks (a block put out past the ship's old chunks) is re-sent 1 s, 3 s and 10 s later
 * with the vanilla {@link ClientboundLevelChunkWithLightPacket}. VSR-1 (ShipChunkResendServer) covers a ship's first chunks only;
 * VS 2.3 marks a chunk's watch task done before its deferred send runs, so a send that falls through (the chunk holder not
 * ready yet) is never retried - the client has no chunk there: the block is not drawn, has no outline to build on, and only a
 * new ship (re-copied) or rejoining brings it. The packet goes to the players VS counts as watching that chunk and to those
 * watching the ship's other chunks; a client that has the chunk already just replaces it. Ships present when a level is first
 * polled, and new ships, are taken as they are (no resend for their first chunks). Runtime switch: ShipChunkResendServer's
 * auto. Vanilla packet only: no channel, protocol, registry or save data. Top-level class (server tick).
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class ShipChunkGrowthResend {
	static final int POLL_TICKS = 10;
	/** Re-sends of a new chunk, ticks after it was first seen in the ship's active set. */
	static final int[] AFTER_TICKS = {20, 60, 200};
	/** At most this many re-sends a tick (a large build all at once spreads out). */
	static final int MAX_PER_TICK = 8;
	/** Players asked of the ship's other chunks when VS names none for the new one. */
	static final int PEERS = 4;
	static final int LOG_PER_MINUTE = 20;

	/** Per level: ship id -> its active chunk keys last seen. */
	private static final Map<ResourceKey<Level>, Map<Long, Set<Long>>> KNOWN = new HashMap<>();
	private static final ShipRetryQueue<Due> QUEUE = new ShipRetryQueue<>();
    // Pass zero is one authoritative clear, never a growth read-back. The due
    // time lives in QUEUE, so the pending key is stable across repeated edits.
    private static final int CLEAR_PASS = 0, MAX_PENDING_CLEARS = 128;
    private static final Set<Due> CLEARING = new HashSet<>();
	// Only a handful of previously observed nonempty shipyard chunks may
    // be waiting for a read-back. No ticking neighbours or blocking getChunk.
    private static final int READ_LIMIT = 4, WAIT = 36;
    private static final TicketType<Long> READ_TICKET =
            TicketType.create("radaraddon_grown_chunk", Long::compare, WAIT + 4);
    private static final Map<Due,Long> READING = new java.util.LinkedHashMap<>();
    private static long tick;
	private static long logWindowStart;
	private static int logInWindow;
	private static boolean warned;
	/** Tests / traces: chunks re-sent and packets sent since the server started. */
	private static long chunksSent, packetsSent;

	private ShipChunkGrowthResend() {}

	private record Due(ResourceKey<Level> level, long ship, long chunk, long at, int pass, boolean growth) {
        boolean clearing() { return pass == CLEAR_PASS; }
    }

    // Called by ShipChunkResendServer before this tick's drain. Keep no chunk, player or ship references.
    static void initial(ResourceKey<Level> level, long ship, long chunk, int pass) {
        long at = tick + 1;
        QUEUE.add(at, new Due(level, ship, chunk, at, pass, false));
    }

	public static long chunksSent() {
		return chunksSent;
	}

	public static long packetsSent() {
		return packetsSent;
	}

	/** Tests / traces: the last re-sends tried, oldest first ("" none). */
	public static String lastTry() {
		synchronized (TRIES) {
			return String.join(" | ", TRIES);
		}
	}

	private static final ArrayDeque<String> TRIES = new ArrayDeque<>();

	private static void tried(String what) {
		synchronized (TRIES) {
			TRIES.addLast(what);
			while (TRIES.size() > 16) {
				TRIES.pollFirst();
			}
		}
	}
	private static long grown, polls;

	/** Tests / traces: polls run, grown chunks found, re-sends waiting, the tick. */
	public static String state() {
		return "polls " + polls + ", grown " + grown + ", queued " + QUEUE.size() + ", tick " + tick;
	}

	@SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOW)
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase != TickEvent.Phase.END) {
			return;
		}
		try {
			tickInner(ServerLifecycleHooks.getCurrentServer());
		} catch (Throwable t) {
			if (!warned) {
				warned = true;
				RadarAddonLog.warn("[VSR] ship chunk growth resend tick failed (logged once)", t);
			}
		}
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		KNOWN.clear();
        CLEARING.clear();
        READING.clear(); // short-lived tickets also expire if a level goes away
		QUEUE.clear();
		synchronized (TRIES) {
			TRIES.clear();
		}
		tick = 0;
		warned = false;
		chunksSent = packetsSent = 0;
	}

	private static void tickInner(@Nullable MinecraftServer server) {
		if (server == null) {
			return;
		}
		tick++;
		if (!ShipChunkResendServer.autoEnabled) {
            for (Due d : READING.keySet()) release(server.getLevel(d.level()),d);
            READING.clear();
            CLEARING.clear();
			QUEUE.clear();
			return;
		}
		if (tick % POLL_TICKS == 0) {
			for (ServerLevel level : server.getAllLevels()) {
				if (VsPhysics.isLiveLevel(level)) {
					poll(level);
				}
			}
		}
		int sent = 0;
        if (QUEUE.size() == 0 && READING.isEmpty()) return;
        int pressure = Math.max(com.yourname.radaraddon.world.FlightFramePressure.recent(System.nanoTime()),
                com.yourname.radaraddon.world.FlightWorkPressure.level());
        int limit = ShipRetryQueue.sends(pressure);
        for (var it=READING.entrySet().iterator(); it.hasNext();) {
            var entry=it.next();
            Due d=entry.getKey();
            ServerLevel level=server.getLevel(d.level());
            boolean expired=level==null || tick>=entry.getValue();
            if (!expired && sent>=limit) continue;
            LevelChunk ready=level==null ? null : level.getChunkSource().getChunkNow(
                    ChunkPos.getX(d.chunk()),ChunkPos.getZ(d.chunk()));
            if (!expired && (ready==null || sent>=limit)) continue;
            it.remove();
            try {
                if (ready!=null && sent>=limit) QUEUE.add(tick+1,d);
                else if (ready!=null && resend(level,d,ready,true)) sent++;
            } finally { release(level,d); }
        }
        int attempts=0;
        while (sent < limit && attempts++ < MAX_PER_TICK) {
            Due d = QUEUE.next(tick);
            if (d == null) break;
            if (d.clearing()) CLEARING.remove(d);
            ServerLevel level = server.getLevel(d.level());
            if (level == null || !VsPhysics.isLiveLevel(level)) continue;
            LevelChunk chunk=level.getChunkSource().getChunkNow(ChunkPos.getX(d.chunk()),ChunkPos.getZ(d.chunk()));
            // Neither initial sends nor clears lease chunks. An old growth
            // retry must not revive a chunk observed empty in the meantime.
            if (chunk == null && (!d.growth() || !lastFilled(d))) continue;
            if (chunk==null && READING.size()>=READ_LIMIT) {
                QUEUE.add(tick+1,d);
                continue;
            }
            if (resend(level,d,chunk,false)) sent++;
        }
    }

    private static boolean lastFilled(Due d) {
        var ships = KNOWN.get(d.level());
        var filled = ships == null ? null : ships.get(d.ship());
        return filled != null && filled.contains(d.chunk());
    }

    private static void release(ServerLevel level,Due d) {
        if (level!=null) level.getChunkSource().removeRegionTicket(READ_TICKET,new ChunkPos(d.chunk()),0,d.at());
	}

	/**
	 * Active chunks of every ship in {@code level} that have blocks now and had none (or were not seen) at the last poll: queued
	 * for their re-sends. VS's active set holds the empty chunks round a ship's blocks too (real client J: a block put two chunks
	 * out landed in a chunk already in the set, empty, and was never "new"), so it is the emptiness that is watched, of loaded
	 * chunks only (an unloaded one is left as it was).
	 */
	private static void poll(ServerLevel level) {
		polls++;
		ResourceKey<Level> key = level.dimension();
		boolean first = !KNOWN.containsKey(key);
		Map<Long, Set<Long>> ships = KNOWN.computeIfAbsent(key, k -> new HashMap<>());
		Set<Long> seen = new HashSet<>();
		for (Object ship : VsPhysics.allShips(level)) {
			if (!VsPhysics.isShipInDimension(level, ship)) {
				continue;
			}
			long id = VsPhysics.shipId(ship);
			if (id == 0L) {
				continue;
			}
			seen.add(id);
			Set<Long> filled = ships.get(id);
			boolean fresh = filled == null;
			if (fresh) {
				filled = new HashSet<>();
				ships.put(id, filled);   // a ship seen for the first time: as it is (VSR-1 re-sends a new ship's chunks)
			}
			for (long c : VsPhysics.activeChunks(ship)) {
				LevelChunk ch = level.getChunkSource().getChunkNow(ChunkPos.getX(c), ChunkPos.getZ(c));
				if (ch == null) {
					continue;
				}
				if (ShipChunkResendServer.isEmpty(ch)) {
                    // Keep the old observation while full, so a later poll
                    // can still perform the transition without another queue.
                    if (CLEARING.size() < MAX_PENDING_CLEARS && filled.remove(c)
                            && VsPhysics.inChunkClaim(ship, ChunkPos.getX(c), ChunkPos.getZ(c))) {
                        Due clear = new Due(key, id, c, 0, CLEAR_PASS, false);
                        if (CLEARING.add(clear)) QUEUE.add(tick, clear);
                    }
				} else if (filled.add(c) && !fresh && !first) {
					grown++;
					for (int i = 0; i < AFTER_TICKS.length; i++) {
						long at = tick + AFTER_TICKS[i];
                        QUEUE.add(at, new Due(key, id, c, at, i + 1, true));
					}
				}
			}
		}
		ships.keySet().retainAll(seen);
	}

	/** Recheck ownership and contents on the server thread, after any queue delay. */
	private static boolean resend(ServerLevel level, Due d, @Nullable LevelChunk chunk, boolean loaded) {
        int cx = ChunkPos.getX(d.chunk()), cz = ChunkPos.getZ(d.chunk());
        Object ship = d.clearing() ? VsPhysics.loadedShipById(level, d.ship()) : VsPhysics.shipById(level,d.ship());
        if (ship==null || !VsPhysics.isShipInDimension(level,ship)) return false;
        long[] active=VsPhysics.activeChunks(ship);
        boolean owned=false;
        for(long key:active) if(key==d.chunk()){owned=true;break;}
        if (!owned) return false;
        if (d.clearing()) {
            if (chunk == null || VsPhysics.shipId(ship) != d.ship() || !VsPhysics.inChunkClaim(ship, cx, cz)
                    || chunk.getPos().toLong() != d.chunk() || chunk.getSections().length != level.getSectionsCount()) return false;
            for (var section : chunk.getSections()) if (section == null || !section.hasOnlyAir()) return false;
        } else if (chunk != null && ShipChunkResendServer.isEmpty(chunk)) return false;
        Set<ServerPlayer> to = new LinkedHashSet<>(VsPhysics.playersWatchingShipChunk(level, cx, cz));
        int watching = to.size();
        if (d.growth()) {
            int asked = 0;
			for (long c : active) {
				if (asked >= PEERS) {
					break;
				}
				if (c != d.chunk()) {
					to.addAll(VsPhysics.playersWatchingShipChunk(level, ChunkPos.getX(c), ChunkPos.getZ(c)));
					asked++;
				}
			}
		}
        // AI seats are VS observers with no client renderer. Never construct a
        // packet or read a dormant chunk solely for synthetic players.
        to.removeIf(p -> p instanceof net.minecraftforge.common.util.FakePlayer
                || level.getServer().getPlayerList().getPlayer(p.getUUID()) != p);
		if (to.isEmpty()) return false;
        if (chunk==null) {
            // The next tick rechecks identity and all viewers. No stale player
            // or LevelChunk references survive in the retry queue.
            level.getChunkSource().addRegionTicket(READ_TICKET,new ChunkPos(d.chunk()),0,d.at());
            READING.put(d,tick+WAIT);
            return false;
        }
        ClientboundLevelChunkWithLightPacket packet = null;
		int packets = 0;
		for (Iterator<ServerPlayer> it = to.iterator(); it.hasNext(); ) {
			ServerPlayer p = it.next();
			if (p.serverLevel() != level || p.connection == null
                    || d.clearing() && (p.hasDisconnected() || p.isRemoved())) {
				continue;
			}
			if (packet == null) {
				packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
			}
			p.connection.send(packet);
			packets++;
		}
        if (d.clearing()) return packets != 0;
        if (!d.growth()) {
            if (packets != 0) ShipChunkResendServer.log(d.ship(), new int[] {1, packets}, d.pass());
            return packets != 0;
        }
		tried(cx + "," + cz + " pass " + d.pass() + (loaded ? " (read back)" : "") + ": watching " + watching + ", with the ship's others " + to.size()
				+ ", ship " + (ship != null) + ", sent " + packets);
		if (packets == 0) {
			return false;
		}
		chunksSent++;
		packetsSent += packets;
		log(d, cx, cz, packets);
		return true;
	}

	private static void log(Due d, int cx, int cz, int packets) {
		if (tick - logWindowStart >= 1200 || tick < logWindowStart) {
			logWindowStart = tick;
			logInWindow = 0;
		}
		if (logInWindow >= LOG_PER_MINUTE) {
			return;
		}
		logInWindow++;
		RadarAddonLog.info("[VSR] resend grown chunk of ship " + d.ship() + " at " + cx + "," + cz + " packets=" + packets + " pass=" + d.pass());
	}
}
