package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundServer;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * FAR-MESH field self-check (release gate, AIRC 11-24): /radar_farmesh selfcheck route|watch [minutes]. In the user's own
 * game (the whole pack, the real machine) it gathers what the gate asks for and writes it to a text file in the game's folder,
 * for the user to send back: P1 coarser-than-wanted near (mean / most) and tiles dropped for waiting too long a minute; P2 this
 * mod's time on the render thread a frame (p50 / p99 / most) and on the client tick, and the whole frame's; P3 the heap, the
 * collections and what the render thread allocated; C5 holes and wanted / come / live; the state of Distant Horizons and of a
 * shader pack; the config's values; mods (id and version only). No player or world names, no paths, no addresses.
 * route (single player only): the player carried by the server along its heading at 30, 60 and 120 m/s, at 200 and at 706 over
 * the sea, a minute each (moving it so changes how chunks load: watch is the other way). watch: nothing moved, the user flies
 * or sails as they like, gathered for the minutes given. Both: /radar_farmesh status and /radar_dhground written at the start
 * and the end.
 */
public final class DhGroundSelfCheck {
	private DhGroundSelfCheck() {
	}

	private static final double[][] LEGS = {{200, 30}, {200, 60}, {200, 120}, {706, 30}, {706, 60}, {706, 120}};
	private static final int LEG_TICKS = 60 * 20;

	private static boolean running, route;
	private static long endTick, ticks;
	private static int leg = -1;
	private static double yaw;
	private static final StringBuilder out = new StringBuilder();
	/** This frame's time of ours on the render thread (summed over the stages), frames' times and the client tick's (ns). */
	private static long frameOurs, lastFrameStart;
	private static final List<long[]> frames = new ArrayList<>();
	private static final List<Long> tickNs = new ArrayList<>();
	/** Per second: coarser now, holes, wanted / come / live. */
	private static final List<double[]> seconds = new ArrayList<>();
	private static long gcCount0, gcTime0, alloc0, dropped0, startNanos, heapMost;
	private static long renderThreadId;

	static void renderTime(long ns, boolean frameStart) {
		if (!running) return;
		long now = System.nanoTime();
		if (frameStart) {
			if (lastFrameStart != 0) frames.add(new long[] {now - lastFrameStart, frameOurs, leg});
			lastFrameStart = now;
			frameOurs = 0;
			if (renderThreadId == 0) {
				renderThreadId = Thread.currentThread().getId();
				alloc0 = allocated(renderThreadId);
			}
		}
		frameOurs += ns;
	}

	static void tickTime(long ns) {
		if (running) tickNs.add(ns);
	}

	static String start(boolean byRoute, int minutes) {
		Minecraft mc = Minecraft.getInstance();
		if (running) return "[DhGround] self-check already running";
		if(DhGroundFrameTrace.manual()) return "[DhGround] stop manual trace first (/radar_farmesh trace stop)";
		if (mc.player == null) return "[DhGround] self-check: not in a world";
		if (byRoute && !mc.hasSingleplayerServer()) return "[DhGround] self-check route: single player only (on a server the player is not moved): use /radar_farmesh selfcheck watch <minutes>";
		route = byRoute;
		running = true;
		ticks = 0;
		leg = route ? 0 : -1;
		endTick = route ? (long) LEGS.length * LEG_TICKS : Math.max(1, minutes) * 60L * 20;
		yaw = mc.player.getYRot();
		frames.clear();
		tickNs.clear();
		seconds.clear();
		lastFrameStart = 0;
		heapMost = 0;
		out.setLength(0);
		gcCount0 = gcCount();
		gcTime0 = gcTime();
		renderThreadId = 0;
		alloc0 = 0;
		dropped0 = mc.hasSingleplayerServer() ? DhGroundServer.staleDropped() : -1;
		startNanos = System.nanoTime();
		DhGroundFrameTrace.start();
		out.append("radaraddon FAR-MESH self-check\nmode: ").append(route ? "route (moved by the server: 30/60/120 m/s at 200 and 706, 60 s each)" : "watch (" + minutes + " min, the player's own flight)").append('\n');
		out.append("game: ").append(mc.hasSingleplayerServer() ? "single player" : "on a server").append("; shader pack in use: ").append(DhGroundMesh.shaderPack()).append("; meshWithShaders: ").append(DhGroundConfig.meshWithShaders() ? "after" : "off").append('\n');
		// (FM2-0 bench: the second pass's state says nothing of DH itself with the mesh off ("no DH (0 passes)" while DH drew): DH's
		// own version apart, the second pass's state only with the mesh on)
		var dh = net.minecraftforge.fml.ModList.get().getModContainerById("distanthorizons");
		out.append("Distant Horizons: ").append(dh.isEmpty() ? "not installed" : "installed " + dh.get().getModInfo().getVersion()
			+ (DhGroundMesh.on() ? "; mesh's second pass: " + DhGroundMeshDh.status() : "; mesh off (no second pass)")).append('\n');
		out.append("cores ").append(Runtime.getRuntime().availableProcessors()).append(", max heap ").append(Runtime.getRuntime().maxMemory() >> 20).append(" MB\n");
		out.append("\n== status at the start ==\n").append(DhGroundMesh.status()).append('\n');
		if (mc.hasSingleplayerServer()) out.append(DhGroundServer.status()).append('\n');
		else out.append("(server status: run /radar_dhground on the server, as an operator)\n");
		boolean spark = net.minecraftforge.fml.ModList.get().isLoaded("spark");
		return "[DhGround] self-check started (" + (route ? "route, about 6 min: the player is moved; do not steer" : "watch, " + minutes + " min: fly or sail as you like") + ")" + (spark ? "; spark is installed: run /spark gc and /spark profiler at the same time if you can" : "");
	}

	static void clientTick(Minecraft mc) {
		if (!running) return;
		ticks++;
		if (route && mc.hasSingleplayerServer() && mc.player != null) {
			leg = (int) Math.min(LEGS.length - 1, ticks / LEG_TICKS);
			double h = LEGS[leg][0], v = LEGS[leg][1];
			var server = mc.getSingleplayerServer();
			java.util.UUID id = mc.player.getUUID();
			double dx = -Math.sin(Math.toRadians(yaw)) * v / 20, dz = Math.cos(Math.toRadians(yaw)) * v / 20;
			float y = (float) yaw;
			server.execute(() -> {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p == null) return;
				double sea = p.serverLevel().getSeaLevel();
				p.teleportTo(p.serverLevel(), p.getX() + dx, sea + h, p.getZ() + dz, y, 0f);
			});
		}
		if (ticks % 20 == 0) {
			Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
			DhGroundMesh.holes(cam, false);
			int[] c = DhGroundMesh.counts();
			seconds.add(new double[] {DhGroundMesh.coarserNow(), DhGroundMesh.lastHoles, c[0], c[1], c[2], leg});
			heapMost = Math.max(heapMost, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
		}
		if (ticks >= endTick) finish(mc);
	}

	private static void finish(Minecraft mc) {
		running = false;
		DhGroundFrameTrace.stop();
		try { save(mc); } finally { DhGroundFrameTrace.release(); }
	}

	private static void save(Minecraft mc) {
		double minutes = (System.nanoTime() - startNanos) / 60e9;
		out.append("\n== results (").append(String.format(Locale.ROOT, "%.1f", minutes)).append(" min) ==\n");
		if (route) for (int l = 0; l < LEGS.length; l++) part(String.format(Locale.ROOT, "h%.0f %.0f m/s", LEGS[l][0], LEGS[l][1]), l);
		part("all", Integer.MIN_VALUE);
		long dropped = mc.hasSingleplayerServer() && dropped0 >= 0 ? DhGroundServer.staleDropped() - dropped0 : -1;
		out.append(String.format(Locale.ROOT, "P1 dropped as kept too long: %s\n", dropped < 0 ? "n/a on a server (see /radar_dhground there)" : String.format(Locale.ROOT, "%d (%.1f a minute)", dropped, dropped / Math.max(1e-6, minutes))));
		long alloc = renderThreadId == 0 ? -1 : allocated(renderThreadId) - alloc0;
		out.append(String.format(Locale.ROOT, "P3 heap used at most %d MB; collections %d, %d ms in all; render thread allocated %s (all of it, not only this mod's)\n", heapMost >> 20, gcCount() - gcCount0, gcTime() - gcTime0,
			alloc < 0 ? "n/a" : String.format(Locale.ROOT, "%.0f MB (%.1f MB/s)", alloc / 1048576.0, alloc / 1048576.0 / Math.max(1e-6, minutes * 60))));
		out.append(DhGroundFrameTrace.report());
		out.append("\n== status at the end ==\n").append(DhGroundMesh.status()).append('\n');
		if (mc.hasSingleplayerServer()) out.append(DhGroundServer.status()).append('\n');
		out.append("\n== config (radaraddon-dhground) ==\n").append(DhGroundConfig.dump()).append('\n');
		out.append("\n== mods ==\n");
		for (var m : net.minecraftforge.fml.ModList.get().getMods()) out.append(m.getModId()).append(' ').append(m.getVersion()).append('\n');
		String name = "radaraddon-selfcheck-" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt";
		try {
			Files.writeString(mc.gameDirectory.toPath().resolve(name), out.toString());
			DhGroundFrameTrace.writeCsv(mc.gameDirectory.toPath().resolve(name.replace(".txt", "-frames.csv")));
			say(mc, "[DhGround] self-check done: " + name + " in the game's folder (no names, paths or addresses in it); send that file and the -frames.csv next to it");
		} catch (java.io.IOException e) {
			RadarAddonMod.LOGGER.warn("[DhGround] self-check: could not write {}: {}", name, e.toString());
			say(mc, "[DhGround] self-check done but not written: " + e.getMessage());
		}
	}

	/** One part's (a leg, or all: Integer.MIN_VALUE) frames and seconds. */
	private static void part(String what, int l) {
		long[] frame = frames.stream().filter(f -> l == Integer.MIN_VALUE || f[2] == l).mapToLong(f -> f[0]).sorted().toArray();
		long[] ours = frames.stream().filter(f -> l == Integer.MIN_VALUE || f[2] == l).mapToLong(f -> f[1]).sorted().toArray();
		double[] coarse = seconds.stream().filter(s -> l == Integer.MIN_VALUE || s[5] == l).mapToDouble(s -> s[0]).toArray();
		double holesMost = seconds.stream().filter(s -> l == Integer.MIN_VALUE || s[5] == l).mapToDouble(s -> s[1]).max().orElse(0);
		double[] last = seconds.stream().filter(s -> l == Integer.MIN_VALUE || s[5] == l).reduce((a, b) -> b).orElse(new double[6]);
		out.append(String.format(Locale.ROOT, "[%s] P1 coarser than wanted within 1 km: mean %.2f, most %.2f; C5 holes most %.0f; wanted/come/live at its end %.0f/%.0f/%.0f; frames %d: frame p50 %.1f ms p99 %.1f ms most %.1f ms; P2 this mod on the render thread a frame p50 %.2f ms p99 %.2f ms most %.2f ms\n",
			what, Arrays.stream(coarse).average().orElse(0), Arrays.stream(coarse).max().orElse(0), holesMost, last[2], last[3], last[4], frame.length, pct(frame, 0.5), pct(frame, 0.99), pct(frame, 1), pct(ours, 0.5), pct(ours, 0.99), pct(ours, 1)));
		if (l == Integer.MIN_VALUE) {
			long[] t = tickNs.stream().mapToLong(Long::longValue).sorted().toArray();
			out.append(String.format(Locale.ROOT, "[all] P2 this mod on the client tick p50 %.2f ms p99 %.2f ms most %.2f ms (%d ticks)\n", pct(t, 0.5), pct(t, 0.99), pct(t, 1), t.length));
		}
	}

	private static double pct(long[] sorted, double q) {
		if (sorted.length == 0) return 0;
		return sorted[Math.min(sorted.length - 1, (int) Math.floor(q * (sorted.length - 1)))] / 1e6;
	}

	private static long gcCount() {
		long n = 0;
		for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, b.getCollectionCount());
		return n;
	}

	private static long gcTime() {
		long n = 0;
		for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, b.getCollectionTime());
		return n;
	}

	private static long allocated(long threadId) {
		try {
			if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean t) return t.getThreadAllocatedBytes(threadId);
		} catch (RuntimeException | LinkageError e) {
			// (not to be had: n/a)
		}
		return -1;
	}

	private static void say(Minecraft mc, String s) {
		if (mc.player != null) mc.player.displayClientMessage(Component.literal(s), false);
	}

	static boolean running() {
		return running;
	}
}
