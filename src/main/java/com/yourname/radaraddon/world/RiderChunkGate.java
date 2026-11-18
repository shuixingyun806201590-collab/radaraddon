package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsAheadConfig;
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
 * "Carried fast": a player that has moved faster than the config's riderSpeed between two ticks, by the clock (and for a
 * second and a half after), anything else that has, since its last tick, and whatever rides on either. The mixins bracket the entity's
 * tick and the player's movement packets with {@link #enter} / {@link #leave}; {@link #open} is asked by the chunk
 * source. Server thread only: asked from any other thread, it is shut.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RiderChunkGate {
	/** Carried fast stays so for this long after it was last seen fast (ns): see {@link #fast}. */
	private static final long LINGER = 1_500_000_000L;
	/** See the player loop: how long after it was last fast a player whose own chunk is not there keeps the gate open; and how long "too fast for new chunks" lasts. */
	private static final long LONG = 30_000_000_000L, TOO_FAST_LINGER = 2_000_000_000L;
	private static final int SUSTAINED = 3;
	private static final Map<Entity, long[]> OTHERS = new IdentityHashMap<>();
	private static final int NEAR = 12, NEAR_SHIP = 14;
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
	private static final Map<ServerPlayer, double[]> PLAYERS = new IdentityHashMap<>();
	private static final boolean[] STACK = new boolean[64];
	private static final EmptyLevelChunk[] EMPTY = new EmptyLevelChunk[8];
	private static volatile Thread server;
	private static int top, depth, nextEmpty, fastNow;
	private static long tick, answered;
	private static int hooks;

	private RiderChunkGate() {
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent e) {
		MinecraftServer s = e.getServer();
		if (e.phase == TickEvent.Phase.START) {
			server = Thread.currentThread();
			// (a tick that threw between an enter and its leave must not leave the gate open)
			top = 0;
			depth = 0;
			tick++;
			if (TRACE && tick % 100 == 0) sayWaits();
			return;
		}
		if (!VsAheadConfig.riders()) {
			PLAYERS.clear();
			fastNow = 0;
			return;
		}
		// By the clock, not by the tick: a server that has fallen behind runs its ticks one upon the other to catch up, a
		// ship moves by the clock all the same, and what it carries then moves next to nothing from one tick to the next
		// though it is as fast as ever. (Reckoned by the tick, the gate shut in just those ticks, the server waited for
		// chunks again, fell further behind, and so on: seconds-long halts in the container.)
		double speed = VsAheadConfig.riderSpeed(), tooFast = VsAheadConfig.noNewSpeed();
		long now = System.nanoTime();
		int fast = 0;
		// (every world's own players, not the server's list: whoever holds a view in a world is in that world's list)
		for (ServerLevel l : s.getAllLevels()) {
			for (ServerPlayer p : l.players()) {
				double[] was = PLAYERS.get(p);
				int dim = l.dimension().hashCode();
				if (was == null) {
					PLAYERS.put(p, new double[]{p.getX(), p.getZ(), Double.NEGATIVE_INFINITY, dim, now, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, p.getLastSectionPos().x(), p.getLastSectionPos().z(), 0, 0, 0});
					continue;
				}
				double dx = p.getX() - was[0], dz = p.getZ() - was[1], d2 = dx * dx + dz * dz, dt = (now - was[4]) / 1.0e9;
				// (another world: a journey, not a speed, and the end of whatever speed there was; a step of a kilometre: a
				// teleport, or a place gone astray for a tick, which says nothing either way: the counts stand)
				boolean same = was[3] == dim, counts = d2 < 1.0e6;
				// SUSTAINED ticks running: one long step is a teleport, a pearl, a command, not speed, and whoever arrives that
				// way finds its chunks asked for and waited for as vanilla has it. (A tick run right upon the last one, catching
				// up, proves nothing either way if it is not fast: the count stands.)
				// Not tried again: telling a teleport made in flight from the flight by the length of the step. A player's place
				// on the server goes back and forth between its own packets and whatever carries it (seen in the container: the
				// gate shut every other second at a steady 250 m/s, and the work piled up again). It would buy little: a player
				// is moved by its client, which holds still where it has no chunk, so air under it for a second and a half after
				// a teleport does not make it fall.
				if (!same) {
					was[9] = was[10] = was[11] = 0;
				} else if (counts) {
					was[9] = faster(d2, dt, speed) ? was[9] + 1 : dt > 0.02 ? 0 : was[9];
					was[10] = faster(d2, dt, tooFast) ? was[10] + 1 : dt > 0.02 ? 0 : was[10];
				}
				if (was[9] >= SUSTAINED) {
					was[2] = was[5] = now;
					was[11] = 1;
				}
				if (was[10] >= SUSTAINED) was[6] = now;
				was[0] = p.getX();
				was[1] = p.getZ();
				was[3] = dim;
				was[4] = now;
				// (where vanilla has this player's view centred: it follows the player's own packets, and can be chunks behind)
				was[7] = p.getLastSectionPos().x();
				was[8] = p.getLastSectionPos().z();
				// Stopped where nothing is loaded yet: shut then, the gate would have the player's own next tick wait for the
				// chunk under it, behind everything else that is being made. It stays open until that chunk is there, once (and
				// no longer than LONG after the player was last fast).
				if (was[11] != 0 && now - was[2] > LINGER / 2) {
					if (now - was[5] > LONG || l.getChunkSource().getChunkNow(p.getBlockX() >> 4, p.getBlockZ() >> 4) != null) was[11] = 0;
					else was[2] = now - LINGER / 2;
				}
				if (now - was[2] <= LINGER) fast++;
			}
		}
		fastNow = fast;
		if (tick % 200 == 0) {
			for (Iterator<ServerPlayer> it = PLAYERS.keySet().iterator(); it.hasNext(); ) {
				ServerPlayer p = it.next();
				if (p.hasDisconnected() || p.isRemoved()) it.remove();
			}
			for (Iterator<Map.Entry<Entity, long[]>> it = OTHERS.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<Entity, long[]> en = it.next();
				if (en.getKey().isRemoved() || now - en.getValue()[0] > LINGER) it.remove();
			}
		}
	}

	@SubscribeEvent
	public static void onServerStopped(ServerStoppedEvent e) {
		PLAYERS.clear();
		OTHERS.clear();
		HOT = new int[0];
		java.util.Arrays.fill(EMPTY, null);
		server = null;
		top = depth = fastNow = 0;
	}

	/** Moved d2 (blocks, squared) in dt seconds, one tick: at least `speed` m/s? By the tick's own length too, for a server that keeps its pace. */
	private static boolean faster(double d2, double dt, double speed) {
		return d2 >= speed * speed / 400.0 || dt > 1.0e-3 && d2 >= 0.5 && d2 >= speed * speed * dt * dt;
	}

	/**
	 * For a chunk (cx, cz) that vanilla wants in some player's view. Bit 1: the world has a player too fast for chunks to be
	 * made about it (the config's noNewChunksSpeed, and TOO_FAST_LINGER after). Bit 2: a player that is not has the chunk
	 * within `range` chunks of where vanilla has its view centred. The bits above: how many chunks away the nearest view
	 * centre is. As of the last tick's end. (Only the slow are asked how far: where a fast one's view is centred this very
	 * moment is anybody's guess, and a chunk in a view that is in no slow player's is in a fast one's.)
	 */
	public static int viewers(int dimension, int cx, int cz, int range) {
		int bits = 0, least = 255;
		long now = System.nanoTime();
		for (double[] p : PLAYERS.values()) {
			if (p[3] != dimension) continue;
			int d = Math.max(Math.abs(cx - (int) p[7]), Math.abs(cz - (int) p[8]));
			if (d < least) least = d;
			if (now - p[6] <= TOO_FAST_LINGER) bits |= 1;
			else if (d <= range) bits |= 2;
		}
		return bits | least << 2;
	}

	public static long ticks() {
		return tick;
	}

	/** Is this entity carried fast now? */
	public static boolean fast(Entity e) {
		if (e == null || !VsAheadConfig.riders()) return false;
		if (e instanceof ServerPlayer p) {
			double[] was = PLAYERS.get(p);
			if (was != null && System.nanoTime() - was[2] <= LINGER) return true;
		} else {
			double dx = e.getX() - e.xo, dz = e.getZ() - e.zo, per = VsAheadConfig.riderSpeed() / 20.0, d2 = dx * dx + dz * dz;
			if (d2 >= per * per && d2 < 1.0e6) {
				long[] until = OTHERS.get(e);
				if (until == null) OTHERS.put(e, new long[]{System.nanoTime()});
				else until[0] = System.nanoTime();
				return true;
			}
			if (!OTHERS.isEmpty()) {
				long[] until = OTHERS.get(e);
				if (until != null && System.nanoTime() - until[0] <= LINGER) return true;
			}
		}
		Entity on = e.getVehicle();
		return on != null && on != e && fast(on);
	}

	/** Before an entity is ticked or moved by its player's packet; always paired with {@link #leave}. */
	public static void enter(Entity e, int hook) {
		if (Thread.currentThread() != server) return;
		hooks |= hook;
		boolean f = fast(e);
		if (top < STACK.length) STACK[top] = f;
		top++;
		if (f) depth++;
	}

	public static void leave() {
		if (Thread.currentThread() != server || top <= 0) return;
		top--;
		if (top < STACK.length && STACK[top]) depth--;
	}

	/** May a chunk that is not there be answered without loading it, right now? (While something carried fast is ticked or moved.) */
	public static boolean open() {
		return depth > 0 && Thread.currentThread() == server;
	}

	/**
	 * The same, for the chunk (cx, cz) of a world, whoever asks: also when it lies about a player that is carried fast
	 * (within NEAR chunks). Not only the player's own tick reads the world where the player is: the cat, phantom and
	 * patrol spawners pick a place by a player, VS drags what stands on a ship and casts rays from it, other mods do
	 * their own; each such read of a chunk that is not there halted the server just the same (traced in the container).
	 */
	public static boolean open(ServerLevel level, int cx, int cz) {
		if (Thread.currentThread() != server) return false;
		if (depth > 0) return true;
		int dim = level.dimension().hashCode();
		// (about a fast ship: whatever keeps chunks about it, an AI's fake player, a mod's tickets, has the world's own
		// entities ticked there by the ticket alone, before their neighbour chunks are loaded, and each of their reads
		// of such a neighbour waits for it)
		int[] hot = HOT;
		for (int i = 0; i + 2 < hot.length; i += 3) if (hot[i] == dim && Math.abs(cx - hot[i + 1]) <= NEAR_SHIP && Math.abs(cz - hot[i + 2]) <= NEAR_SHIP) return true;
		if (fastNow == 0) return false;
		long now = System.nanoTime();
		for (double[] p : PLAYERS.values()) {
			if (now - p[2] > LINGER || p[3] != dim) continue;
			int px = (int) Math.floor(p[0]) >> 4, pz = (int) Math.floor(p[1]) >> 4;
			if (Math.abs(cx - px) <= NEAR && Math.abs(cz - pz) <= NEAR) return true;
		}
		return false;
	}

	/** The server's thread, as far as this knows it. */
	public static boolean onServerThread() {
		return Thread.currentThread() == server;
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

	/** Which of the hooks have run at all (bits: 1 an entity's tick, 2 a player's tick, 4 a movement packet, 8 the chunk source, 16 Forge's load on a move). */
	public static int hooksSeen() {
		return hooks;
	}

	public static void sawHook(int hook) {
		hooks |= hook;
	}
}
