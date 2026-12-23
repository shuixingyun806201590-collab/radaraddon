package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * VSPEED-2: whatever is carried fast does not make the server's thread wait for the chunk it is in.
 * <p>
 * A player on a ship at 250 m/s is in a chunk that is not loaded, often not even made, most of the time: it crosses
 * sixteen of them a second. Everything its tick does there (the fluid at its eyes, the block under its feet, its
 * collisions, Forge's "ensure target chunk is loaded" in Entity.setPosRaw) asks the world for that chunk, and the world
 * loads or generates it then and there and has the server's thread wait (spark, in the container: the player's tick
 * and the waits under it were what took the server from 20 ticks a second to under 1). Here, while such an entity is
 * being ticked or moved, a chunk that is not there reads as an empty one, as it does on a client beyond what it has
 * been sent: air, no fluid, nothing to stand on; nothing is loaded for the asking and nothing is waited for. The
 * chunk still comes the usual way, by the player's own view.
 * <p>
 * "Carried fast": a player that has gone faster than the config's riderSpeed over the last half second, by the clock
 * and all one way (see RiderTrack; and for a second and a half after), and whatever rides on one. What flies to hit
 * something (see {@link #munition}) is never: while it is ticked the gate is shut. The mixins bracket the entity's
 * tick and the player's movement packets with {@link #enter} / {@link #leave}; {@link #open} is asked by the chunk
 * source. Server thread only: asked from any other thread, it is shut.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RiderChunkGate {
	/** Carried fast stays so for this long after it was last seen fast (ns): see {@link #fast}. */
	private static final long LINGER = 1_500_000_000L;
	/** See the player loop: how long after it was last fast a player whose own chunk is not there keeps the gate open; and how long "too fast for new chunks" lasts. */
	private static final long LONG = 30_000_000_000L, TOO_FAST_LINGER = 2_000_000_000L;
	private static final int NEAR = 12, NEAR_SHIP = 14;
	/**
	 * The same lingering counted in server ticks: either holds. By the clock alone, a server that stood still for longer
	 * than the linger (one read that waited ten seconds for a chunk did it) came back to find nobody fast any more, shut
	 * the gate, handed every held view back at once, and waited for chunks from then on: it never got out of that again
	 * (11-18, container). A tick that never ran cannot have seen anybody slow down.
	 */
	private static final int LINGER_TICKS = 30, TOO_FAST_TICKS = 40;
	/** m/s over the ground: a ship from this on is in motion, and what it carries does not wait for chunks in its own reads. */
	private static final double CARRIED = 2.0;
	/** Where the fast ships are: dimension (its key's hash), chunk x, chunk z, three numbers a ship. Replaced whole every tick by whoever knows the ships. */
	private static volatile int[] HOT = new int[0];

	/** The fast ships of one dimension this tick (chunk x, chunk z pairs, `n` numbers of `xz`): told by "terrain ahead". */
	public static void fastShips(int dimension, int[] xz, int n) {
		int[] was = HOT;
		int keep = 0;
		for (int i = 0; i + 2 < was.length; i += 3) if (was[i] != dimension) keep += 3;
		int[] now = new int[keep + n / 2 * 3];
		int o = 0;
		for (int i = 0; i + 2 < was.length; i += 3) {
			if (was[i] == dimension) continue;
			now[o++] = was[i];
			now[o++] = was[i + 1];
			now[o++] = was[i + 2];
		}
		for (int i = 0; i + 1 < n; i += 2) {
			now[o++] = dimension;
			now[o++] = xz[i];
			now[o++] = xz[i + 1];
		}
		HOT = now;
	}
	private static final Map<ServerPlayer, RiderTrack> PLAYERS = new IdentityHashMap<>();
	private static final byte[] STACK = new byte[64];
	// Only the innermost scope may identify a player read. Slots are cleared on leave or exceptional tick reset.
	private static final ServerPlayer[] PLAYER_SCOPE = new ServerPlayer[STACK.length];
	private static final byte FAST = 1, MUNITION = 2, OWN = 3, CHUNKFREE = 4;
	/** For OWN: the chunk the entity was in when its tick began, by its place in STACK; and how far about it the answer holds. */
	private static final int[] OWN_X = new int[64], OWN_Z = new int[64];
	private static final int OWN_NEAR = 2;
	private static int ownDepth, freeDepth;
	private static long freeAnswers, freeBlockedReads;
	private static final net.minecraft.tags.TagKey<net.minecraft.world.entity.EntityType<?>> WEAPONS = net.minecraft.tags.TagKey.create(Registries.ENTITY_TYPE, new net.minecraft.resources.ResourceLocation(RadarAddonMod.MOD_ID, "chunkload_weapons"));
	private static final java.util.concurrent.atomic.AtomicInteger OFF_THREAD = new java.util.concurrent.atomic.AtomicInteger();
	private static volatile long offThreadAt;
	private static long offThreadShut;
	private static int strict;
	private static final EntityChunkReadStats STRICT_READS = new EntityChunkReadStats();
	private static final EmptyLevelChunk[] EMPTY = new EmptyLevelChunk[8];
	private static volatile Thread server;
	private static int top, depth, nextEmpty, fastNow;
	private static long tick, answered;
	/** Passenger ticks share bit 1 but do not prove that tickNonPassenger was woven. */
	public static final int NON_PASSENGER_HOOK = 32;
	private static int hooks;

	private RiderChunkGate() {
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		MinecraftServer s = e.getServer();
		if (e.phase == TickEvent.Phase.START) {
			server = Thread.currentThread();
			// (a tick that threw between an enter and its leave must not leave the gate open)
			if (top > 0) java.util.Arrays.fill(PLAYER_SCOPE, 0, Math.min(top, PLAYER_SCOPE.length), null);
			top = 0;
			depth = 0;
			ownDepth = 0;
			strict = 0;
			freeDepth = 0;
			STRICT_READS.nextTick();
			FastPlayerPlace.tickStart();
			tick++;
			if (TRACE && tick % 100 == 0) sayWaits();
			return;
		}
		if (!VsAheadConfig.riders()) {
			PLAYERS.clear();
			fastNow = 0;
			return;
		}
		double speed = VsAheadConfig.riderSpeed(), tooFast = VsAheadConfig.noNewSpeed();
		double viewSpeed = VsAheadConfig.playerViewSpeed();
		long now = System.nanoTime();
		int fast = 0;
		// (every world's own players, not the server's list: whoever holds a view in a world is in that world's list)
		for (ServerLevel l : s.getAllLevels()) {
			for (ServerPlayer p : l.players()) {
				RiderTrack was = PLAYERS.get(p);
				int dim = l.dimension().hashCode();
				if (was == null) PLAYERS.put(p, was = new RiderTrack());
				// (another world: a journey, not a speed, and the end of whatever speed there was)
				if (was.dimension != dim) was.forget();
				was.dimension = dim;
				// By the clock and over a stretch of time, not by one tick's step: see RiderTrack. (A server that has fallen
				// behind runs its ticks one upon the other to catch up, a ship moves by the clock all the same, and what it
				// carries then moves next to nothing from one tick to the next though it is as fast as ever. Reckoned by the
				// tick, the gate shut in just those ticks, the server waited for chunks again, fell further behind, and so on:
				// seconds-long halts in the container.)
				was.add(now, p.getX(), p.getY(), p.getZ());
				// (the ship that carries the player, as VS has it this moment: right in the first tick of a take-off and after
				// a tick that took seconds, when what is measured over the last half second is not)
				var velocity = VsPhysics.carrierVelocity(p);
				double carried = velocity == null ? -1 : velocity.lengthSqr();
				Entity seat = p.getVehicle();
				was.sampleSeat(seat == null ? -1 : seat.getId(), Double.isFinite(carried) && carried >= CARRIED * CARRIED);
				if (was.faster(speed) || carried >= speed * speed) {
					was.gate = was.fast = now;
					was.gateTick = tick;
					was.waitsForGround = true;
					was.waitsOwnOnly = false;
				}
				if (was.faster(tooFast) || carried >= tooFast * tooFast) {
					was.tooFast = now;
					was.tooFastTick = tick;
				}
				// Carried by a ship in motion at all: the player's own reads, and VS dragging it along, do not wait for a chunk
				// (Forge has whatever is moved into a chunk load it at once). Nothing is answered "by place" for that; and when
				// the ship has stopped where the chunk under the player is not there yet, as for one that was fast.
				if (carried >= CARRIED * CARRIED) {
					was.own = now;
					was.ownTick = tick;
					if (!was.waitsForGround || was.waitsOwnOnly) {
						was.fast = now;
						was.waitsForGround = true;
						was.waitsOwnOnly = true;
					}
				}
				// (where vanilla has this player's view centred: it follows the player's own packets, and can be chunks behind)
				was.viewX = p.getLastSectionPos().x();
				was.viewZ = p.getLastSectionPos().z();
				int brakeSeat = seat != null && velocity != null && !p.isSpectator() && VsAheadConfig.noNewChunks() ? seat.getId() : -1;
				was.brakeSampleTick = tick;
				boolean lingering = tooFastOn(was, now);
				if (BrakeTerrain.TRACE && was.brakeTraceUntil != 0 && !lingering) {
					if (tick <= was.brakeTraceUntil) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[ChunkDemand] brake normal view restored tick {} nano {} feet {}", tick, System.nanoTime(), p.position());
					was.brakeTraceUntil = 0;
				}
				boolean startedBraking = was.braking(brakeSeat, velocity == null ? 0 : velocity.x, velocity == null ? 0 : velocity.y, velocity == null ? 0 : velocity.z, tooFast, lingering);
				was.sampleView(viewSpeed, velocity == null ? 0 : velocity.x, velocity == null ? 0 : velocity.z,
						tick, TOO_FAST_LINGER, TOO_FAST_TICKS);
				double forward = was.forwardBrakeDistance(brakeSeat, velocity == null ? 0 : velocity.x, velocity == null ? 0 : velocity.y, velocity == null ? 0 : velocity.z, tooFast);
				if (forward > 0 || startedBraking || was.needsBrakePosition || was.needsRecoveryPosition) {
					// Slice & Dice reads this ServerPlayer's blockPosition. Use its actual world position.
					// If the player still carries shipyard coordinates, use the transformed Create seat.
					var feet = VsPhysics.isShipyardBlock(l, p.blockPosition()) ? VsPhysics.viewerPosition(p) : p.position();
					was.brakeWorldX = feet.x;
					was.brakeWorldZ = feet.z;
					var view = FastPlayerPlace.center(l.getChunkSource().chunkMap.getDistanceManager(), p);
					was.brakeViewX = view.x();
					was.brakeViewZ = view.z();
					// The gate uses 3D speed; chunk-column coordinates still need an XZ unit direction.
					double horizontal = velocity == null ? 0 : Math.hypot(velocity.x, velocity.z);
					if (forward > 0 && lingering && horizontal > 0 && Double.isFinite(feet.x) && Double.isFinite(feet.z)) {
						int fx = RiderTrack.brakeChunk(feet.x, velocity.x / horizontal, forward);
						int fz = RiderTrack.brakeChunk(feet.z, velocity.z / horizontal, forward);
						if (ChunkDemand.primeForward(l, was, fx, fz)) was.lead.used(velocity.x, velocity.y, velocity.z);
					}
					was.brakeColumnCount = 0;
					if (lingering && horizontal > 0 && Double.isFinite(feet.x) && Double.isFinite(feet.z)) {
						double wallLeft = (TOO_FAST_LINGER - (now - was.tooFast)) / 1e9;
						double tickLeft = (TOO_FAST_TICKS - (tick - was.tooFastTick)) * .05;
						double left = Math.max(wallLeft, tickLeft);
						double distance = was.brakeTravel(horizontal, left);
						double earlier = was.brakeTravel(horizontal, left - .10);
						double dx = velocity.x / horizontal, dz = velocity.z / horizontal;
						var box = p.getBoundingBox();
						if (was.brakeColumns == null) was.brakeColumns = new long[4];
						was.brakeColumnCount = BrakeFootprint.select(was.brakeColumns, feet.x + dx * earlier, feet.z + dz * earlier,
								feet.x + dx * distance, feet.z + dz * distance, box.minX - p.getX(), box.maxX - p.getX(),
								box.minZ - p.getZ(), box.maxZ - p.getZ());
						if (startedBraking) {
							ChunkDemand.braking(l, was, RiderTrack.brakeChunk(feet.x, dx, distance), RiderTrack.brakeChunk(feet.z, dz, distance), view.x(), view.z());
							if (BrakeTerrain.TRACE) com.yourname.radaraddon.RadarAddonMod.LOGGER.info("[ChunkDemand] brake prediction feet {} speed {} distance {} remaining seconds {} swept columns {}", feet, horizontal, distance, left, was.brakeColumnCount);
						}
					}
				}
				// Stopped where nothing is loaded yet: shut then, the gate would have the player's own next tick wait for the
				// chunk under it, behind everything else that is being made. It stays open until that chunk is there, once (and
				// no longer than LONG after the player was last fast).
				if (was.waitsForGround && now - (was.waitsOwnOnly ? was.own : was.gate) > LINGER / 2) {
					if (now - was.fast > LONG || l.getChunkSource().getChunkNow(p.getBlockX() >> 4, p.getBlockZ() >> 4) != null) was.waitsForGround = false;
					// (one that was only carried slowly: its own reads only, as while it was carried)
					else if (was.waitsOwnOnly) was.own = now - LINGER / 2;
					else was.gate = now - LINGER / 2;
				}
				if (gateOn(was, now)) fast++;
			}
		}
		fastNow = fast;
		if (tick % 200 == 0) {
			for (Iterator<ServerPlayer> it = PLAYERS.keySet().iterator(); it.hasNext(); ) {
				ServerPlayer p = it.next();
				if (p.hasDisconnected() || p.isRemoved()) it.remove();
			}
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		RiderWorldHeight.finish();
		FluidFaceKeys.stop();
		PLAYERS.clear();
		OFF_THREAD.set(0);
		HOT = new int[0];
		java.util.Arrays.fill(EMPTY, null);
		server = null;
		top = depth = strict = fastNow = ownDepth = freeDepth = 0;
		freeAnswers = freeBlockedReads = 0;
		STRICT_READS.clear();
		java.util.Arrays.fill(PLAYER_SCOPE, null);
	}

	/**
	 * For a chunk (cx, cz) that vanilla wants in some player's view. Bit 1: the world has a player too fast for chunks to be
	 * made about it (early XZ or legacy 3D speed, including linger). Bit 2: a player that is not has the chunk
	 * within `range` chunks of where vanilla has its view centred. The bits above: how many chunks away the nearest view
	 * centre is. As of the last tick's end. (Only the slow are asked how far: where a fast one's view is centred this very
	 * moment is anybody's guess, and a chunk in a view that is in no slow player's is in a fast one's.)
	 */
	public static int viewers(int dimension, int cx, int cz, int range) {
		int bits = 0, least = 255;
		long now = System.nanoTime();
		for (RiderTrack p : PLAYERS.values()) {
			if (p.dimension != dimension) continue;
			int d = Math.max(Math.abs(cx - p.viewX), Math.abs(cz - p.viewZ));
			if (d < least) least = d;
			if (tooFastOn(p, now) || p.earlyView(now, tick)) bits |= 1;
			else if (d <= range) bits |= 2;
		}
		return bits | least << 2;
	}

	/** Is this player too fast for chunks to be made about it (and TOO_FAST_LINGER after)? As of the last tick's end. */
	public static boolean tooFast(ServerPlayer p) {
		RiderTrack was = PLAYERS.get(p);
		return was != null && tooFastOn(was, System.nanoTime());
	}

	static boolean stillTooFast(RiderTrack rider) { return tooFastOn(rider, System.nanoTime()); }

	static boolean sharesRecoveryView(ServerLevel level, RiderTrack rider, int range) {
		for (ServerPlayer p : level.players()) {
			if (PLAYERS.get(p) == rider) continue;
			var view = FastPlayerPlace.center(level.getChunkSource().chunkMap.getDistanceManager(), p);
			int gap = 2 * range + 4;
			if (Math.abs((long) view.x() - rider.brakeViewX) <= gap && Math.abs((long) view.z() - rider.brakeViewZ) <= gap) return true;
		}
		return false;
	}

	private static boolean gateOn(RiderTrack p, long now) {
		return now - p.gate <= LINGER || tick - p.gateTick <= LINGER_TICKS;
	}

	private static boolean tooFastOn(RiderTrack p, long now) {
		return now - p.tooFast <= TOO_FAST_LINGER || tick - p.tooFastTick <= TOO_FAST_TICKS;
	}

	public static long ticks() {
		return tick;
	}

	/** Latest actual VS carrier-speed sample for this exact mount, without the movement gate's linger. */
	public static boolean movingSeat(ServerPlayer player, Entity seat) {
		if (seat instanceof com.yourname.radaraddon.testflight.craft.EscapeSeat chair)
			return chair.carrying() && chair.getFirstPassenger() == player && player.getVehicle() == chair;
		RiderTrack was = PLAYERS.get(player);
		return was != null && was.movingSeat == seat.getId() && was.ownTick >= tick - 1
				&& was.dimension == player.level().dimension().hashCode();
	}

	/** Called only for a missing, exact legacy floor cell. Keep the same verified
	 * mount across a speed sample lost while slowing down, including a long tick.
	 * Neither the extended ground wait nor a neighbour's fast scope grants this. */
	public static boolean floorGrace(ServerPlayer player, int cx, int cz) {
		if (currentPlayerRead() != player || !open(player.serverLevel(), cx, cz)) return false;
		RiderTrack was = PLAYERS.get(player);
		Entity seat = player.getVehicle();
		if (was == null || seat == null || !was.floorGrace(seat.getId(), player.level().dimension().hashCode(),
				tick, LINGER_TICKS)) return false;
		FlightReadStats.floorGrace();
		return true;
	}

	/** Only for the optional feet wet-air probe. A seat can disappear before its last world column arrives. */
	public static boolean recentTravel(ServerPlayer player) {
		RiderTrack was = PLAYERS.get(player);
		if (was == null || was.dimension != player.level().dimension().hashCode()) return false;
		long now = System.nanoTime();
		// forget() invalidates gateTick on dimension changes but retains the old wall-clock gate.
		return (was.gateTick >= 0 && gateOn(was, now))
				|| now - was.own <= LINGER || tick - was.ownTick <= LINGER_TICKS;
	}

	/**
	 * Is this entity carried fast now? A player by its own track; anything else only as a rider of what is. (Not by its own
	 * step: an arrow, a shell, a missile is fast by itself, and one whose path crosses into a chunk that is not loaded yet is
	 * to have that chunk loaded and hit what is in it, as vanilla has it, not fly through air. What stands loose on a fast
	 * ship is covered by where it is: see {@link #open(ServerLevel, int, int)}.)
	 */
	public static boolean fast(Entity e) {
		return carried(e) != 0;
	}

	/**
	 * FAST: carried fast. OWN: only carried by a ship in motion, slower than that. The second opens the gate for the chunks
	 * right about the entity alone while it is ticked, not for whatever is read wherever in that tick (another mod's code
	 * that runs in a player's tick and reads a place far off is to get the real chunk there, as vanilla has it).
	 */
	private static byte carried(Entity e) {
		if (e == null || !VsAheadConfig.riders()) return 0;
		if (e instanceof ServerPlayer p) {
			RiderTrack was = PLAYERS.get(p);
			if (was != null) {
				long now = System.nanoTime();
				if (gateOn(was, now)) return FAST;
				if (now - was.own <= LINGER || tick - was.ownTick <= LINGER_TICKS) return OWN;
			}
		}
		Entity on = e.getVehicle();
		return on != null && on != e ? carried(on) : 0;
	}

	/** Before an entity is ticked or moved by its player's packet; always paired with {@link #leave}. */
	public static void enter(Entity e, int hook) {
		if (Thread.currentThread() != server) return;
		hooks |= hook;
		byte kind = ChunkFreeWeapons.active(e) ? CHUNKFREE : munition(e) ? MUNITION : carried(e);
		if (top < STACK.length) {
			STACK[top] = kind;
			if (e instanceof ServerPlayer player) PLAYER_SCOPE[top] = player;
			if (kind == OWN) {
				OWN_X[top] = e.getBlockX() >> 4;
				OWN_Z[top] = e.getBlockZ() >> 4;
			}
		} else if (kind == OWN || kind == CHUNKFREE) kind = 0;
		top++;
		if (kind == FAST) depth++;
		else if (kind == MUNITION) strict++;
		else if (kind == OWN) ownDepth++;
		else if (kind == CHUNKFREE) freeDepth++;
	}

	public static void leave() {
		if (Thread.currentThread() != server || top <= 0) return;
		top--;
		if (top >= STACK.length) return;
		PLAYER_SCOPE[top] = null;
		if (STACK[top] == FAST) depth--;
		else if (STACK[top] == MUNITION) strict--;
		else if (STACK[top] == OWN) ownDepth--;
		else if (STACK[top] == CHUNKFREE) freeDepth--;
	}

	/**
	 * What flies to hit something: vanilla's projectiles (and whatever extends them: Create Big Cannons' shells do) and this
	 * mod's own weapons (the entity tag radaraddon:chunkload_weapons). While one of them is being ticked the gate is shut,
	 * wherever it is: its reads load the chunk and wait for it, as vanilla has it.
	 */
	/** Only the innermost entity's own scope may use the new answer. Nested player/CC/vanilla projectile scopes do not inherit it. */
	public static boolean chunkFree() {
		return ChunkFreePolicy.scope(Thread.currentThread() == server, top, STACK.length,
				top > 0 && top <= STACK.length && STACK[top - 1] == CHUNKFREE, freeDepth, strict, OFF_THREAD.get());
	}

	public static void countChunkFreeAnswer() { freeAnswers++; }
	public static void noteChunkFreeBlocked() {
		if (Thread.currentThread() == server && top > 0 && top <= STACK.length && STACK[top - 1] == CHUNKFREE) freeBlockedReads++;
	}
	public static String chunkFreeReport() { return "empty=" + freeAnswers + " blocked=" + freeBlockedReads; }

	public static boolean munition(Entity e) {
		return e instanceof net.minecraft.world.entity.projectile.Projectile || e != null && e.getType().is(WEAPONS);
	}

	/** May a chunk that is not there be answered without loading it, right now? (While something carried fast is ticked or moved.) */
	public static boolean open() {
		return depth > 0 && strict == 0 && Thread.currentThread() == server;
	}

	/**
	 * A thread that is not the server's asks the chunk source for a chunk (`by` 1) or has its answer (-1). Vanilla hands
	 * such a request to the server's thread and has the asker wait; there it looks like any other, and "by place" it might
	 * be given an empty chunk for a real one. While any such request is out, nothing is answered by place.
	 */
	public static void offThread(int by) {
		if (server == null) return;
		if (by > 0) offThreadAt = System.nanoTime();
		if (OFF_THREAD.addAndGet(by) < 0) OFF_THREAD.set(0);
	}

	/**
	 * The same, for the chunk (cx, cz) of a world: only inside the fast thing's own tick or move (depth), or within
	 * OWN_NEAR of the thing whose own work is running (ownDepth). Any other reader near a fast player or ship (spawners,
	 * VS's drag and rays, other mods) is answered as vanilla does: the real chunk, waited for if need be. (Until the
	 * 0.1.6.8 field crash this also let any reader within NEAR of a fast player through; NEAR, NEAR_SHIP and the fields
	 * kept for that path may now be unread: see the task card, to be cleaned up.)
	 */
	public static boolean open(ServerLevel level, int cx, int cz) {
		if (Thread.currentThread() != server || strict > 0) return false;
		if (depth > 0) return true;
		if (ownDepth > 0) {
			for (int i = Math.min(top, STACK.length) - 1; i >= 0; i--) {
				if (STACK[i] == OWN && Math.abs(cx - OWN_X[i]) <= OWN_NEAR && Math.abs(cz - OWN_Z[i]) <= OWN_NEAR) return true;
			}
		}
		// (0.1.6.8 user field crash 11-25: the empty stand-in only for the fast thing's own movement and collisions
		// (its own tick, depth / ownDepth above). Every other reader, by a fast player or ship (spawners, VS's drag and rays,
		// other mods' schedulers: CC:Tweaked read a monitor 9 x 11 chunks away and was given an empty chunk), has vanilla's
		// answer: the real chunk, waited for if need be. Before this the gate was open to any reader within NEAR of a fast
		// player and NEAR_SHIP of a fast ship)
		return false;
	}

	/** For /radar_vsahead: requests from other threads out right now, and how many reads were not answered by place because one was (a pack whose mods ask from other threads all the time would show it here). */
	public static int offThreadNow() {
		return OFF_THREAD.get();
	}

	public static long offThreadShut() {
		return offThreadShut;
	}

	/** The server's thread, as far as this knows it. */
	public static boolean onServerThread() {
		return Thread.currentThread() == server;
	}

	/** Called on the server thread. Only these scopes or the wait trace need to inspect a missing chunk. */
	public static boolean needsChunkReadCheck() {
		return depth > 0 || ownDepth > 0 || strict > 0 || freeDepth > 0 || TRACE;
	}

	private static final boolean NO_LOCATION = Boolean.getBoolean("radaraddon.disableFlightLocation");
	public static boolean flightLocation(ServerLevel level, net.minecraft.core.BlockPos pos) {
		ServerPlayer p = currentPlayerRead();
		return !NO_LOCATION && p != null && p.level() == level && level.getClass() == ServerLevel.class
				&& !(p instanceof net.minecraftforge.common.util.FakePlayer)
				&& p.blockPosition().equals(pos) && open(level, pos.getX() >> 4, pos.getZ() >> 4);
	}

	static ServerPlayer currentPlayerRead() {
		return onServerThread() && strict == 0 && top > 0 && top <= PLAYER_SCOPE.length ? PLAYER_SCOPE[top - 1] : null;
	}

	/** An empty chunk for a place where none is loaded (a few are kept: the same few places are asked for again and again in a tick). */
	public static EmptyLevelChunk empty(ServerLevel level, int x, int z) {
		answered++;
		for (EmptyLevelChunk c : EMPTY) if (c != null && c.getPos().x == x && c.getPos().z == z && c.getLevel() == level) return c;
		EmptyLevelChunk c = new EmptyLevelChunk(level, new ChunkPos(x, z), level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS));
		EMPTY[nextEmpty++ & 7] = c;
		return c;
	}

	public static void countAnswered() {
		answered++;
	}

	public static long answered() {
		return answered;
	}

	public static int fastPlayers() {
		return fastNow;
	}

	private static final boolean TRACE = Boolean.getBoolean("radaraddon.vsahead.trace");
	private static final Map<String, int[]> WAITS = new java.util.HashMap<>();
	private static long waits;

	/**
	 * With -Dradaraddon.vsahead.trace=true: a read on the server's thread is about to load a chunk that is not there and
	 * wait for it, and the gate is shut. Who asks is counted (the frames between the chunk source and the tick), and the
	 * commonest are said in the log every ten seconds: what else, beside what is carried fast, still makes the server wait.
	 */
	/** Reads of a chunk with its ticket but not full yet, left to vanilla (waited for); said now and then with the place. */
	private static long onItsWay, onItsWaySaid;

	public static void onItsWay(int x, int z) {
		onItsWay++;
		long now = System.nanoTime();
		if (now - onItsWaySaid > 10_000_000_000L) {
			onItsWaySaid = now;
			RadarAddonMod.LOGGER.warn("[RiderChunkGate] a chunk on its way ({}, {}: its ticket there, its full stage not yet) read while the gate was open: left to vanilla, waited for ({} so far); not answered empty (its block entities are due)", x, z, onItsWay);
		}
	}

	public static long onItsWay() {
		return onItsWay;
	}

	/** A missing FULL chunk read left to vanilla; not proof of synchronous generation or actual wait. */
	public static void noteStrictRead(boolean create) {
		if (Thread.currentThread()==server && strict>0) STRICT_READS.record(create);
	}

	public static String strictReadStatus() { return STRICT_READS.report(); }

	public static void noteWait(int x, int z) {
		if (!TRACE || Thread.currentThread() != server) return;
		waits++;
		StackTraceElement[] st = new Throwable().getStackTrace();
		StringBuilder b = new StringBuilder();
		for (int i = 2, n = 0; i < st.length && n < 16; i++) {
			String c = st[i].getClassName();
			if (c.endsWith("ServerChunkCache") || c.endsWith(".Level") || c.endsWith("LevelReader") || c.endsWith("BlockGetter")) continue;
			b.append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(st[i].getMethodName()).append(" < ");
			n++;
		}
		WAITS.computeIfAbsent(b.toString(), k -> new int[1])[0]++;
	}

	private static void sayWaits() {
		if (WAITS.isEmpty()) return;
		java.util.List<Map.Entry<String, int[]>> all = new java.util.ArrayList<>(WAITS.entrySet());
		all.sort((p, q) -> q.getValue()[0] - p.getValue()[0]);
		for (int i = 0; i < Math.min(6, all.size()); i++) RadarAddonMod.LOGGER.info("[RiderChunkGate] waited for a chunk {} times: {}", all.get(i).getValue()[0], all.get(i).getKey());
		WAITS.clear();
	}

	public static long waits() {
		return waits;
	}

	/** Which of the hooks have run at all (bits: 1 an entity's tick, 2 a player's tick, 4 a movement packet, 8 the chunk source, 16 Forge's load on a move, 32 non-passenger scope). */
	public static int hooksSeen() {
		return hooks;
	}

	public static void sawHook(int hook) {
		hooks |= hook;
	}
}
