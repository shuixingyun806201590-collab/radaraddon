package com.yourname.radaraddon.dhground.client;

import java.util.Arrays;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * FM2-1a driver: /radar_farmesh dhprobe [spacing]. About the camera, grids of 16, 64 and 256 columns `spacing` blocks apart, each
 * read from Distant Horizons (DhGroundDhTerrain) on a thread of its own, twice (a new soft cache, then the same: cold and warm);
 * where the column's chunk is loaded on the client, the real top (WORLD_SURFACE), bed (OCEAN_FLOOR), top block and water read on
 * the client thread first, and DH's compared with them. Said in the chat and the log. Nothing drawn, nothing kept.
 */
public final class DhGroundDhProbe {
	private static final java.util.concurrent.ExecutorService WORKER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "radaraddon-dh-probe");
		t.setDaemon(true);
		return t;
	});
	private static volatile boolean busy;

	private DhGroundDhProbe() {
	}

	/** Client thread. Returns what was started (or why not). */
	public static String start(int spacing) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) return "no world";
		if (!DhGroundDhTerrain.available()) return "Distant Horizons' terrain data API not usable here";
		if (busy) return "a probe is running";
		String dim = level.dimension().location().toString();
		Object dh = DhGroundDhTerrain.level(dim);
		if (dh == null) return "Distant Horizons has no level for " + dim + " yet";
		int cx = mc.player.getBlockX(), cz = mc.player.getBlockZ();
		int[] sizes = {16, 64, 256};
		// the real columns, here on the client thread (only where loaded): {loaded, top, bed, water at the top}, block names
		int most = 256, side = 16;
		int[][] xz = new int[most][2];
		double[][] real = new double[most][];
		String[] realBlock = new String[most];
		for (int k = 0; k < most; k++) {
			int i = k % side - side / 2, j = k / side - side / 2;
			xz[k][0] = cx + i * spacing;
			xz[k][1] = cz + j * spacing;
		}
		Integer[] order = new Integer[most];
		for (int k = 0; k < most; k++) order[k] = k;
		Arrays.sort(order, (a, b) -> Long.compare(dist2(xz[a], cx, cz), dist2(xz[b], cx, cz)));
		int[][] sorted = new int[most][];
		for (int k = 0; k < most; k++) sorted[k] = xz[order[k]];
		for (int k = 0; k < most; k++) {
			int x = sorted[k][0], z = sorted[k][1];
			if (!level.hasChunk(x >> 4, z >> 4)) continue;
			int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), bed = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
			// (bench C 11-25: far columns came as "loaded" with the world's bottom as their top (127 off at 512 spacing): an empty
			// chunk the client holds. Not real ground: left out)
			if (top <= level.getMinBuildHeight()) continue;
			BlockState s = level.getBlockState(new BlockPos(x, top - 1, z));
			real[k] = new double[] {top, bed, s.getFluidState().isEmpty() ? 0 : 1};
			realBlock[k] = BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();
		}
		busy = true;
		WORKER.execute(() -> {
			StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "[DhGround] FM2-1a dhprobe at %d, %d, %s, every %d blocks:", cx, cz, dim, spacing));
			try {
				for (int n : sizes) {
					for (int pass = 0; pass < 2; pass++) {
						Object cache = DhGroundDhTerrain.cache();
						if (pass == 1) {
							// (warm: the same columns once more into this new cache first, then timed)
							for (int k = 0; k < n; k++) DhGroundDhTerrain.column(dh, sorted[k][0], sorted[k][1], cache);
						}
						DhGroundDhColumn[] got = new DhGroundDhColumn[n];
						long t0 = System.nanoTime();
						for (int k = 0; k < n; k++) got[k] = DhGroundDhTerrain.column(dh, sorted[k][0], sorted[k][1], cache);
						long ns = System.nanoTime() - t0;
						DhGroundDhTerrain.clear(cache);
						int found = 0, compared = 0, waterSame = 0, blockSame = 0;
						double[] dTop = new double[n], dBed = new double[n];
						int nb = 0;
						for (int k = 0; k < n; k++) {
							if (got[k].found) found++;
							if (!got[k].found || real[k] == null) continue;
							dTop[compared] = Math.abs(got[k].top - real[k][0]);
							boolean dhWater = got[k].liquidTop, realWater = real[k][2] > 0;
							if (dhWater == realWater) waterSame++;
							if (got[k].block.startsWith(realBlock[k])) blockSame++;
							// (bench C 11-25: the bed only where both have water; on land DH's isSolid (a collision shape, none for a snow
							// layer, powder snow, grass) took a run deep under the top, 108 off as a median on a dry mountain)
							if (dhWater && realWater && !Double.isNaN(got[k].solidTop)) dBed[nb++] = Math.abs(got[k].solidTop - real[k][1]);
							compared++;
						}
						out.append(String.format(Locale.ROOT, " | %d cols %s: %.1f ms (%.3f a col), found %d", n, pass == 0 ? "cold" : "warm", ns / 1e6, ns / 1e6 / n, found));
						if (pass == 0 && compared > 0) {
							double[] a = Arrays.copyOf(dTop, compared), b = Arrays.copyOf(dBed, nb);
							Arrays.sort(a);
							Arrays.sort(b);
							out.append(String.format(Locale.ROOT, "; against %d loaded: top off median %.0f p95 %.0f most %.0f, bed off (water both) median %.0f p95 %.0f, water same %d%%, top block same %d%%",
								compared, a[compared / 2], a[Math.min(compared - 1, (int) (compared * 0.95))], a[compared - 1], nb == 0 ? Double.NaN : b[nb / 2], nb == 0 ? Double.NaN : b[Math.min(nb - 1, (int) (nb * 0.95))], 100 * waterSame / compared, 100 * blockSame / compared));
						}
					}
				}
			} catch (Throwable e) {
				out.append(" | failed: ").append(e);
			} finally {
				busy = false;
			}
			String msg = out.toString();
			com.yourname.radaraddon.RadarAddonMod.LOGGER.info(msg);
			Minecraft.getInstance().execute(() -> {
				if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.sendSystemMessage(net.minecraft.network.chat.Component.literal(msg.length() > 900 ? msg.substring(0, 900) + "..." : msg));
			});
		});
		return "dhprobe started (results in the chat and the log)";
	}

	private static long dist2(int[] p, int cx, int cz) {
		long dx = p[0] - cx, dz = p[1] - cz;
		return dx * dx + dz * dz;
	}
}
