package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * VSPEED-3b (PL-025 7b, user 11-23; feasibility sample: tools/ai/vspeed3b, card 2026-11-23-vspeed3b-send-ahead-sample): chunks
 * already loaded on the server are sent to a fast player ahead of its view, so that the client has them, and has begun to
 * build them, before they come into its render distance (bench: built 0.75 s after coming into view instead of 2.8 s).
 * <p>
 * For a player too fast for new chunks ({@link RiderChunkGate#tooFast}) and for 5 s after: the client is told a cache radius of
 * `aheadRadius` (it keeps chunks that far, whatever its render distance; vanilla's view and the render distance stay as they
 * are), and along the way it goes, up to `aheadPerTick` a tick, nearest first, the chunks beyond vanilla's view are sent that
 * the server has loaded and ticking already (never one loaded or made for it: read only; never a shipyard chunk). Each is kept
 * in {@link ChunkAheadTable}. When it comes into vanilla's view, vanilla's own send of it (ServerPlayer.trackChunk, from
 * playerLoadedChunk, MixinServerPlayerTrackAhead) is spared if it is still clean (nothing in it changed on the server since:
 * MixinChunkHolderAheadDirty, chunk unload), and let through otherwise; everything else vanilla does then (entities, leashes,
 * Forge's watch event) goes on as before. One that falls out of the cache radius without coming into view is forgotten on the
 * client; one in vanilla's view is never forgotten by this class (that would leave a hole for good: bench). When the player
 * is slow again, what is left is forgotten and the cache radius told back to vanilla's.
 * <p>
 * Only chunks the server has loaded: a base nobody is near (not force loaded) gives nothing; the 10 s log line's "sent ahead"
 * says how much there was. With a mod that paces chunk sending itself (yieldToMods: chunksending) chunks are still sent ahead,
 * but vanilla's later send is never spared (it defers that send itself; whether it comes back here is not known).
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ChunkSendAhead {
	private static final Map<ServerPlayer, ChunkAheadPlayer> PLAYERS = new IdentityHashMap<>();
	private static long sentAhead, spared, dirtyResent, forgotten, refused, notLoaded, withBlockEntities, lastLog;
	/** Changes reported off the server thread (Fable review 11-23: kept, not dropped). */
	private static final ChunkAheadPending PENDING = new ChunkAheadPending();
	private static long sentAheadLogged, sparedLogged, dirtyLogged, refusedLogged;

	private ChunkSendAhead() {
	}

	private static boolean on() {
		return VsAheadConfig.sendAhead() && RiderChunkGate.onServerThread();
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		if (e.phase != TickEvent.Phase.END) return;
		var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
		if (server == null) return;
		long now = System.nanoTime(), tick = RiderChunkGate.ticks();
		drainPending();
		boolean on = on();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			ChunkAheadPlayer a = PLAYERS.get(p);
			boolean fast = on && !p.isSpectator() && RiderChunkGate.tooFast(p);
			if (a == null) {
				if (!fast) continue;
				PLAYERS.put(p, a = new ChunkAheadPlayer());
			}
			step(p, a, fast, on, now, tick);
		}
		for (Iterator<Map.Entry<ServerPlayer, ChunkAheadPlayer>> it = PLAYERS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<ServerPlayer, ChunkAheadPlayer> en = it.next();
			ChunkAheadPlayer a = en.getValue();
			ServerPlayer gone = en.getKey();
			if (gone.hasDisconnected() || gone.isRemoved()) {
				// (removed but still connected: died, respawned as a new player, or moved world by a mod. The client keeps the
				// last cache radius it was told and vanilla tells it none on a respawn: vanilla's view first; bench 11-23, it
				// stayed at 24 after a death)
				int back = ChunkAheadTable.radiusForNewWorld(a.radiusTold, ChunkSendSpread.viewDistance(gone.serverLevel().getChunkSource().chunkMap));
				if (!gone.hasDisconnected() && back > 0) gone.connection.send(new ClientboundSetChunkCacheRadiusPacket(back));
				it.remove();
			} else if (a.table.size() == 0 && a.radiusTold == 0 && !a.window.spread(false, now, tick)) it.remove();
		}
		if (now - lastLog > 10_000_000_000L) {
			lastLog = now;
			if ((sentAhead != sentAheadLogged || spared != sparedLogged || dirtyResent != dirtyLogged || refused != refusedLogged)
					&& RadarAddonMod.LOGGER.isDebugEnabled())
				RadarAddonMod.LOGGER.debug("[ChunkSendAhead] {}", status());
			sentAheadLogged = sentAhead;
			sparedLogged = spared;
			dirtyLogged = dirtyResent;
			refusedLogged = refused;
		}
	}

	private static void step(ServerPlayer p, ChunkAheadPlayer a, boolean fast, boolean on, long now, long tick) {
		ServerLevel level = p.serverLevel();
		ChunkMap map = level.getChunkSource().chunkMap;
		if (a.world != level) {
			// (another world: the client dropped everything of the old one; nothing to forget there. It keeps the cache radius it
			// was told last, though, and vanilla tells it none on a respawn: vanilla's is told back first; Fable review 11-23)
			int back = ChunkAheadTable.radiusForNewWorld(a.radiusTold, ChunkSendSpread.viewDistance(map));
			if (back > 0) p.connection.send(new ClientboundSetChunkCacheRadiusPacket(back));
			a.table.clear();
			a.radiusTold = 0;
			a.seen = 0;
			a.world = level;
		}
		int i = a.seen++ % ChunkAheadPlayer.HISTORY;
		double hx = p.getX() - (a.seen > ChunkAheadPlayer.HISTORY ? a.xs[i] : p.getX()), hz = p.getZ() - (a.seen > ChunkAheadPlayer.HISTORY ? a.zs[i] : p.getZ());
		a.xs[i] = p.getX();
		a.zs[i] = p.getZ();
		int view = ChunkSendSpread.viewDistance(map);
		if (view <= 0) return;
		SectionPos at = p.getLastSectionPos();
		boolean spread = on && !FlightChunkRadius.manages(p) && a.window.spread(fast, now, tick);
		if (!spread) {
			// (slow again, or switched off: what we sent is forgotten, then the client's cache radius is vanilla's again)
			for (long key : a.table.keys()) forget(p, a, map, at, view, key);
			a.table.clear();
			if (a.radiusTold != 0) {
				p.connection.send(new ClientboundSetChunkCacheRadiusPacket(view));
				a.radiusTold = 0;
			}
			return;
		}
		int radius = Math.max(view + 2, VsAheadConfig.aheadRadius());
		// (told again when vanilla's view distance changed: vanilla tells every client its own radius then)
		if (a.radiusTold != radius || a.viewTold != view) {
			p.connection.send(new ClientboundSetChunkCacheRadiusPacket(radius));
			a.radiusTold = radius;
			a.viewTold = view;
		}
		// what fell out of the cache radius behind: forgotten (never one in vanilla's view)
		for (long key : a.table.keys()) {
			int cx = ChunkSendQueue.x(key), cz = ChunkSendQueue.z(key);
			if (Math.max(Math.abs(cx - at.x()), Math.abs(cz - at.z())) > radius - 1) forget(p, a, map, at, view, key);
		}
		int budget = TerrainPacing.aheadBudget(p.getUUID(), now, VsAheadConfig.aheadPerTick());
		long[] want = ChunkAheadTable.ahead(at.x(), at.z(), hx, hz, view, radius, view + 2);
		for (long key : want) {
			if (budget <= 0) break;
			if (a.table.has(key)) continue;
			int cx = ChunkSendQueue.x(key), cz = ChunkSendQueue.z(key);
			if (ChunkMap.isChunkInRange(cx, cz, at.x(), at.z(), view)) continue;
			if (!ChunkSendSpread.ticking(map, cx, cz)) {
				notLoaded++;
				continue;
			}
			LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
			if (chunk == null) continue;
			if (com.yourname.radaraddon.vs2.VsPhysics.isShipyardBlock(level, new BlockPos(cx * 16 + 8, 64, cz * 16 + 8))) continue;
			p.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
			// (with block entities: sent ahead all the same, but vanilla's send is never spared; see ChunkAheadTable.sent)
			boolean blockEntities = !chunk.getBlockEntities().isEmpty();
			if (blockEntities) withBlockEntities++;
			a.table.sent(key, !blockEntities);
			sentAhead++;
			budget--;
		}
	}

	private static void forget(ServerPlayer p, ChunkAheadPlayer a, ChunkMap map, SectionPos at, int view, long key) {
		int cx = ChunkSendQueue.x(key), cz = ChunkSendQueue.z(key);
		a.table.remove(key);
		if (ChunkMap.isChunkInRange(cx, cz, at.x(), at.z(), view)) {
			// (in vanilla's view: vanilla has it or will send it; forgetting it would leave a hole for good)
			refused++;
			return;
		}
		p.connection.send(new ClientboundForgetLevelChunkPacket(cx, cz));
		forgotten++;
	}

	/** ServerPlayer.trackChunk is about to send chunk `pos` to `player`. True: it is already there, clean; the send is spared. */
	public static boolean spare(ServerPlayer player, ChunkPos pos) {
		if (PLAYERS.isEmpty() || !RiderChunkGate.onServerThread()) return false;
		drainPending();
		ChunkAheadPlayer a = PLAYERS.get(player);
		if (a == null || a.world != player.serverLevel()) return false;
		int was = a.table.take(pos.toLong());
		if (was == ChunkAheadTable.ABSENT) return false;
		if (was == ChunkAheadTable.DIRTY || ChunkSendSpread.otherMod() || !VsAheadConfig.sendAhead()) {
			dirtyResent++;
			return false;
		}
		spared++;
		return true;
	}

	/** Something in chunk `key` changed on the server (a block, light): sent ahead, it is not as sent any more. Any thread. */
	public static void changed(long key) {
		if (!RiderChunkGate.onServerThread()) {
			// (off the server thread: kept for it, never dropped; Fable review 11-23)
			PENDING.add(key);
			return;
		}
		if (PLAYERS.isEmpty()) return;
		for (ChunkAheadPlayer a : PLAYERS.values()) a.table.dirty(key);
	}

	/** Server thread: the changes reported off it, now. */
	private static void drainPending() {
		PENDING.drain(ChunkSendAhead::changed);
	}

	@SubscribeEvent
	public static void onChunkUnload(ChunkEvent.Unload e) {
		if (e.getLevel() instanceof ServerLevel) changed(e.getChunk().getPos().toLong());
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		PLAYERS.clear();
		sentAhead = spared = dirtyResent = forgotten = refused = notLoaded = withBlockEntities = 0;
		PENDING.drain(k -> {
		});
		sentAheadLogged = sparedLogged = dirtyLogged = refusedLogged = 0;
	}

	/** For /radar_vsahead and the 10 s log line. */
	public static String status() {
		int held = 0;
		for (ChunkAheadPlayer a : PLAYERS.values()) held += a.table.size();
		return "chunks sent ahead of fast players " + sentAhead + " (held now " + held + ", players " + PLAYERS.size() + "); vanilla's send spared " + spared
			+ ", sent again for a change since " + dirtyResent + ", forgotten behind " + forgotten + ", left to vanilla (in its view, never forgotten) " + refused
			+ ", ahead but not loaded " + notLoaded + ", never spared for block entities " + withBlockEntities + (ChunkSendSpread.otherMod() ? "; another mod paces sends: nothing spared" : "");
	}
}
