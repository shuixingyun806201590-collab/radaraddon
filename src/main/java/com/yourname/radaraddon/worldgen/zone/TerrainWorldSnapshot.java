package com.yourname.radaraddon.worldgen.zone;

import com.yourname.radaraddon.worldgen.continent.ContinentGuide;

import java.lang.ref.WeakReference;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.ToDoubleBiFunction;
import java.util.zip.CheckedOutputStream;
import java.util.zip.CRC32;

/**
 * A completed world's immutable terrain inputs. Asynchronous samplers retain and bind this object for the whole job, then
 * check isCurrent before publishing or writing a cache. A second world (even with the same seed) cannot replace the inputs
 * under a bound job. The server/seed token is intentionally not a persistent cache fingerprint.
 */
public final class TerrainWorldSnapshot {
	private static final AtomicReference<TerrainWorldSnapshot> ACTIVE = new AtomicReference<>();
	private static final ThreadLocal<TerrainWorldScope> BOUND = new ThreadLocal<>();

	private final WeakReference<Object> owner;
	private final long seed;
	private final ZoneDistanceTable table;
	private final ZoneDistanceTable sea;
	private static final int OFFSHORE = 2000;
	private final ContinentGuide guide;
	private final double[] polygonX;
	private final double[] polygonZ;
	private final long guideFingerprint;
	private final long baseTerrainFingerprint;
	private final boolean ready;
	private final TerrainWorldScope scalarBinding;

	private TerrainWorldSnapshot(Object owner, long seed, ZoneDistanceTable table, ContinentGuide guide,
			double[] polygonX, double[] polygonZ, long baseTerrainFingerprint, boolean ready) {
		this.owner = new WeakReference<>(Objects.requireNonNull(owner, "terrain owner"));
		this.seed = seed;
		this.table = table;
		this.guide = guide;
		this.polygonX = polygonX.clone();
		this.polygonZ = polygonZ.clone();
		this.sea = table != null && guide != null && guide.version >= ContinentGuide.TERRACES
				? ZoneDistanceTable.build(this.polygonX, this.polygonZ, (x, z) ->
				com.yourname.radaraddon.campaign.CampaignSingleZone.signedDistance(
						this.polygonX, this.polygonZ, x, z) - OFFSHORE, OFFSHORE) : table;
		this.guideFingerprint = ready ? fingerprint(guide) : 0L;
		this.baseTerrainFingerprint = baseTerrainFingerprint;
		this.ready = ready;
		this.scalarBinding = ready ? new TerrainWorldScope(this) : null;
	}

	/** Called before preparing this server's table/guide. Old captured snapshots remain readable, but become obsolete. */
	public static void begin(Object owner, long seed) {
		ACTIVE.set(new TerrainWorldSnapshot(owner, seed, null, null, new double[0], new double[0], 0L, false));
	}

	/** Publish exactly once, after both inputs are ready; null inputs deliberately describe terrain disabled/not applicable. */
	public static void publish(Object owner, long seed, ZoneDistanceTable table, ContinentGuide guide) {
		publish(owner, seed, table, guide, guide == null ? new double[0] : guide.polygonX(),
				guide == null ? new double[0] : guide.polygonZ());
	}

	public static void publish(Object owner, long seed, ZoneDistanceTable table, ContinentGuide guide,
			double[] polygonX, double[] polygonZ) {
		publish(owner, seed, table, guide, polygonX, polygonZ, 0L);
	}

	public static void publish(Object owner, long seed, ZoneDistanceTable table, ContinentGuide guide,
			double[] polygonX, double[] polygonZ, long baseTerrainFingerprint) {
		if (polygonX.length != polygonZ.length) throw new IllegalArgumentException("Terrain polygon lengths differ");
		TerrainWorldSnapshot previous = ACTIVE.get();
		if (previous == null || previous.owner.get() != owner || previous.seed != seed || previous.ready)
			throw new IllegalStateException("Terrain initialization belongs to a different or completed server");
		if (!ACTIVE.compareAndSet(previous, new TerrainWorldSnapshot(owner, seed, table, guide, polygonX, polygonZ, baseTerrainFingerprint, true)))
			throw new IllegalStateException("Terrain server changed while its inputs were being prepared");
	}

	public static TerrainWorldSnapshot capture(Object owner, long seed) {
		TerrainWorldSnapshot current = ACTIVE.get();
		return owner != null && current != null && current.ready && current.owner.get() == owner && current.seed == seed ? current : null;
	}

	public boolean isCurrent(Object owner, long seed) {
		return owner != null && this.owner.get() == owner && this.seed == seed && isCurrent();
	}

	/** For detached workers: the snapshot must not keep a MinecraftServer (and its levels) alive. */
	public boolean isCurrent() {
		return ready && owner.get() != null && ACTIVE.get() == this;
	}

	public ZoneDistanceTable table() { return table; }
	/** Only for continental terrain composition. Towns and rivers still use table(). */
	public ZoneDistanceTable sea() { return sea; }
	public int oceanWidth() { return sea == table ? 0 : OFFSHORE; }
	public ContinentGuide guide() { return guide; }
	public double[] polygonX() { return polygonX.clone(); }
	public double[] polygonZ() { return polygonZ.clone(); }
	/** Stable serialized-guide checksum, computed once during startup, never on a sampling/request tick. */
	public long guideFingerprint() { return guideFingerprint; }
	/** Effective original settings/resources, computed before installing the regional overlay; zero disables disk prediction. */
	public long baseTerrainFingerprint() { return baseTerrainFingerprint; }

	private static long fingerprint(ContinentGuide guide) {
		if (guide == null) return 0L;
		CRC32 checksum = new CRC32();
		try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
				new CheckedOutputStream(OutputStream.nullOutputStream(), checksum), 65536))) {
			guide.write(out);
		} catch (IOException failure) {
			throw new IllegalStateException("Could not fingerprint the initialized continent guide", failure);
		}
		return checksum.getValue();
	}

	/** Invalidate late results at stop without changing the inputs seen by a worker that already owns a snapshot. */
	public static void end(Object owner) {
		TerrainWorldSnapshot current = ACTIVE.get();
		if (current != null && current.owner.get() == owner) ACTIVE.compareAndSet(current, null);
	}

	public static TerrainWorldScope bind(TerrainWorldSnapshot snapshot) {
		Objects.requireNonNull(snapshot, "terrain snapshot");
		if (!snapshot.ready) throw new IllegalArgumentException("Terrain snapshot is not ready");
		TerrainWorldScope scope = new TerrainWorldScope(snapshot, BOUND.get());
		BOUND.set(scope);
		return scope;
	}

	/**
	 * Ore and aquifer probes can enter the same router once per block with no outer job binding.
	 * Keep the previous binding on the Java stack for this synchronous operation. The marker is
	 * immutable in use and never exposed to callers. Explicit scopes still own their close tokens.
	 * Pass a non-capturing method reference so the call itself needs no per-sample object.
	 */
	public <F, C> double sampleBound(F function, C context, ToDoubleBiFunction<F, C> evaluate) {
		if (!ready) throw new IllegalArgumentException("Terrain snapshot is not ready");
		TerrainWorldScope previous = BOUND.get();
		if (previous != null && previous.snapshot() == this) return evaluate.applyAsDouble(function, context);
		BOUND.set(scalarBinding);
		try {
			return evaluate.applyAsDouble(function, context);
		} finally {
			close(scalarBinding, previous);
		}
	}

	/** For the terrain getters only. A bound null guide/table must not fall back to another world's global state. */
	public static TerrainWorldSnapshot bound() {
		TerrainWorldScope scope = BOUND.get();
		return scope == null ? null : scope.snapshot();
	}

	static void close(TerrainWorldScope scope, TerrainWorldScope previous) {
		if (BOUND.get() != scope) throw new IllegalStateException("Terrain scopes must close in order on their owning thread");
		// Keep an empty slot: the next unbound density query must not allocate a new
		// ThreadLocalMap.Entry. A null value retains neither a scope nor a world.
		BOUND.set(previous);
	}
}
