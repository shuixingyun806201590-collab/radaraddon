package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainPackPolicy;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.ZoneTerrain;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Checks observable pack selection and actual thread-bound terrain inputs without replacing the terrain classes. */
public final class TerrainDefaultsCheck {
	private static int checks;
	private static final String C = TerrainPackPolicy.CONTINENT, L = TerrainPackPolicy.LEGACY;

	public static void main(String[] args) throws Exception {
		selection();
		snapshots();
		System.out.println("TerrainDefaultsCheck PASS " + checks + " checks");
	}

	private static void selection() {
		choice(List.of("vanilla"), List.of(), null, false, List.of("vanilla", C), List.of(), "new default");
		choice(List.of("vanilla", "file/islands"), List.of("unrelated"), "true", false,
				List.of("vanilla", "file/islands", C), List.of("unrelated"), "preserve unrelated packs/order");
		choice(List.of("vanilla"), List.of(C), null, false, List.of("vanilla"), List.of(C), "manual disable persists");
		choice(List.of("vanilla"), List.of(C), "true", false, List.of("vanilla"), List.of(C), "flag does not undo manual disable");
		choice(List.of("vanilla", L), List.of(), null, false, List.of("vanilla", L), List.of(), "legacy save preserved");
		choice(List.of("vanilla", C), List.of(), "terr1", false, List.of("vanilla", C), List.of(), "legacy preference does not migrate existing continent");
		choice(List.of("vanilla"), List.of(), "terr1", false, List.of("vanilla", L), List.of(), "legacy launch preference");
		choice(List.of("vanilla"), List.of(L), "terr1", false, List.of("vanilla"), List.of(L), "legacy manual disable persists");
		choice(List.of("vanilla"), List.of(), "false", false, List.of("vanilla"), List.of(), "launch opt out");
		choice(List.of("vanilla", C), List.of(), "false", false, List.of("vanilla", C), List.of(), "opt out does not change saved terrain");
		choice(List.of("vanilla", L), List.of(C), "false", false, List.of("vanilla", L), List.of(C), "opt out keeps old selected terrain");
		choice(List.of("vanilla"), List.of(), null, true, List.of("vanilla"), List.of(), "safe mode does not add");
		choice(List.of("vanilla", C, L), List.of(), "bad value", true, List.of("vanilla", C, L), List.of(), "safe mode bypasses custom policy");
		choice(List.of("vanilla"), List.of(), " TRUE ", false, List.of("vanilla", C), List.of(), "boolean spelling");
		choice(List.of("vanilla"), List.of(), "", false, List.of("vanilla", C), List.of(), "empty preference");
		choice(List.of("vanilla", C), List.of(C, "unrelated"), null, false, List.of("vanilla", C), List.of("unrelated"), "vanilla enabled-list precedence");
		for (String mode : new String[]{"true", "terr1", "false"})
			expect(IllegalStateException.class, () -> TerrainPackPolicy.select(List.of("vanilla", C, L), List.of(), mode, false), "two explicit terrain packs " + mode);
		expect(IllegalArgumentException.class, () -> TerrainPackPolicy.select(List.of("vanilla"), List.of(), "typo", false), "unknown preference");
		ArrayList<String> enabled = new ArrayList<>(List.of("vanilla"));
		ArrayList<String> disabled = new ArrayList<>(List.of("unrelated"));
		TerrainPackPolicy chosen = TerrainPackPolicy.select(enabled, disabled, null, false);
		check(enabled.equals(List.of("vanilla")) && disabled.equals(List.of("unrelated")), "caller/default lists not mutated");
		enabled.add("later"); disabled.add("later");
		check(chosen.enabled().equals(List.of("vanilla", C)) && chosen.disabled().equals(List.of("unrelated")), "result owns immutable copies");
		expect(UnsupportedOperationException.class, () -> chosen.enabled().add("bad"), "result list immutable");
		TerrainPackPolicy twice = TerrainPackPolicy.select(chosen.enabled(), chosen.disabled(), null, false);
		check(twice.enabled().equals(chosen.enabled()) && twice.disabled().equals(chosen.disabled()), "restart/reload idempotent");
	}

	private static void snapshots() throws Exception {
		Object a = new Object(), b = new Object();
		long seed = 42;
		double[] xs = {-64, 64, 64, -64}, zs = {-64, -64, 64, 64};
		ZoneDistanceTable ta = ZoneDistanceTable.build(xs, zs, (x, z) -> Math.max(Math.abs(x) - 64, Math.abs(z) - 64));
		ZoneDistanceTable tb = ZoneDistanceTable.build(xs, zs, (x, z) -> Math.max(Math.abs(x) - 16, Math.abs(z) - 16));
		ContinentGuide ga = guide(seed, xs, zs, 10), gb = guide(seed, xs, zs, 20);
		TerrainWorldSnapshot.begin(a, seed);
		check(TerrainWorldSnapshot.capture(a, seed) == null, "partly initialized world is not capturable");
		ZoneTerrain.set(ta); ContinentTerrain.set(ga);
		TerrainWorldSnapshot.publish(a, seed, ta, ga, xs, zs);
		TerrainWorldSnapshot sa = TerrainWorldSnapshot.capture(a, seed);
		check(sa != null && sa.isCurrent(a, seed), "completed world published");
		check(TerrainWorldSnapshot.capture(b, seed) == null && TerrainWorldSnapshot.capture(a, seed + 1) == null, "owner and seed both required");
		xs[0] = 999;
		check(sa.polygonX()[0] == -64, "polygon input defensively copied");
		sa.polygonZ()[0] = 999;
		check(sa.polygonZ()[0] == -64, "polygon getter defensively copied");
		expect(IllegalStateException.class, () -> TerrainWorldSnapshot.publish(a, seed, ta, ga), "publish once");
		try (TerrainWorldScope ignored = TerrainWorldSnapshot.bind(sa)) {
			check(ZoneTerrain.table() == ta && ZoneTerrain.current() == ta && ContinentTerrain.guide() == ga, "real getters use scope");
			check(ZoneTerrain.inZone(32, 0), "surface rule getter uses scoped table");
			TerrainWorldSnapshot.begin(b, seed);
			ZoneTerrain.set(tb); ContinentTerrain.set(gb);
			TerrainWorldSnapshot.publish(b, seed, tb, gb);
			TerrainWorldSnapshot sb = TerrainWorldSnapshot.capture(b, seed);
			check(!sa.isCurrent(a, seed) && sb.isCurrent(b, seed), "same seed new world invalidates old publication");
			check(ZoneTerrain.table() == ta && ContinentTerrain.guide() == ga, "global replacement cannot change scoped inputs");
			try (TerrainWorldScope nested = TerrainWorldSnapshot.bind(sb)) {
				check(ZoneTerrain.table() == tb && ContinentTerrain.guide() == gb && !ZoneTerrain.inZone(32, 0), "nested world binding");
			}
			check(ZoneTerrain.table() == ta && ContinentTerrain.guide() == ga, "nested close restores previous world");
		}
		check(ZoneTerrain.table() == tb && ContinentTerrain.guide() == gb && TerrainWorldSnapshot.bound() == null, "scope close restores unbound getter");
		TerrainWorldSnapshot sb = TerrainWorldSnapshot.capture(b, seed);
		TerrainWorldSnapshot.end(a);
		check(sb.isCurrent(b, seed), "late stop of old owner cannot invalidate new world");
		TerrainWorldScope first = TerrainWorldSnapshot.bind(sb), second = TerrainWorldSnapshot.bind(sb);
		expect(IllegalStateException.class, first::close, "out-of-order nested close rejected even for identical snapshot");
		second.close(); first.close(); first.close();
		check(TerrainWorldSnapshot.bound() == null, "ordered and duplicate closes clean up scope");
		TerrainWorldScope own = TerrainWorldSnapshot.bind(sb);
		CompletableFuture<Boolean> wrongThread = CompletableFuture.supplyAsync(() -> {
			try { own.close(); return false; } catch (IllegalStateException expected) { return true; }
		});
		check(wrongThread.get(10, TimeUnit.SECONDS), "wrong thread cannot close scope");
		own.close();
		CountDownLatch pinned = new CountDownLatch(1), switched = new CountDownLatch(1);
		CompletableFuture<Boolean> worker = CompletableFuture.supplyAsync(() -> {
			try (TerrainWorldScope ignored = TerrainWorldSnapshot.bind(sb)) {
				pinned.countDown();
				if (!switched.await(10, TimeUnit.SECONDS)) return false;
				return ZoneTerrain.table() == tb && ContinentTerrain.guide() == gb && !sb.isCurrent(b, seed);
			} catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
		});
		check(pinned.await(10, TimeUnit.SECONDS), "worker pinned before restart");
		TerrainWorldSnapshot.end(b);
		TerrainWorldSnapshot.begin(a, seed);
		ZoneTerrain.set(ta); ContinentTerrain.set(ga);
		TerrainWorldSnapshot.publish(a, seed, null, null);
		switched.countDown();
		check(worker.get(10, TimeUnit.SECONDS), "concurrent old worker retains old inputs but cannot publish");
		TerrainWorldSnapshot disabled = TerrainWorldSnapshot.capture(a, seed);
		try (TerrainWorldScope ignored = TerrainWorldSnapshot.bind(disabled)) {
			check(ZoneTerrain.table() == null && ContinentTerrain.guide() == null && !ZoneTerrain.inZone(0, 0), "disabled snapshot never falls through to another world's globals");
		}
		TerrainWorldSnapshot.end(a);
		check(TerrainWorldSnapshot.capture(a, seed) == null && !disabled.isCurrent(a, seed), "stopped world cannot publish");
	}

	private static ContinentGuide guide(long seed, double[] xs, double[] zs, float coast) {
		float[] field = {coast, coast, coast, coast};
		return new ContinentGuide(seed, xs, zs, -16, -16, 2, 2, 16, field, new float[4], new float[4], new float[4],
				new float[4], new float[4], new float[0], new float[0], new float[0], new float[0], new int[0]);
	}

	private static void choice(List<String> before, List<String> off, String flag, boolean safe, List<String> expected,
			List<String> expectedOff, String message) {
		TerrainPackPolicy result = TerrainPackPolicy.select(before, off, flag, safe);
		check(result.enabled().equals(expected) && result.disabled().equals(expectedOff), message);
	}

	private static void expect(Class<? extends Throwable> type, Runnable run, String message) {
		try { run.run(); } catch (Throwable t) { check(type.isInstance(t), message + " threw " + t); return; }
		throw new AssertionError(message + " did not throw");
	}

	private static void check(boolean ok, String message) {
		if (!ok) throw new AssertionError(message);
		checks++;
	}
}
