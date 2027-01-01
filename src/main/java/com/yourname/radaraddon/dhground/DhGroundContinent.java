package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.worldgen.continent.ContinentField;
import com.yourname.radaraddon.worldgen.continent.ContinentGuide;
import com.yourname.radaraddon.worldgen.continent.ContinentRegion;
import com.yourname.radaraddon.worldgen.continent.ContinentShaping;
import com.yourname.radaraddon.worldgen.continent.ContinentSurface;
import com.yourname.radaraddon.worldgen.continent.WonderMesh;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.CRC32;
import java.util.zip.CheckedOutputStream;
import net.minecraft.world.level.levelgen.DensityFunction;

/**
 * Read-only FarMesh view of a captured world's TERR inputs. The actual router must contain TERR-2's final-density role;
 * merely enabling a pack in a custom preset is not enough to invent continent water. This class never generates/loads a
 * chunk, changes the guide, or substitutes an unseeded vanilla router.
 */
public final class DhGroundContinent extends DhGroundEnvelope {
	private final TerrainWorldSnapshot snapshot;
	private final ContinentGuide guide;
	private final ThreadLocal<double[]> river = ThreadLocal.withInitial(() -> new double[6]);
	private final DensityFunction surfaceDensity;
	private volatile WonderMesh relief;

	public DhGroundContinent(TerrainWorldSnapshot snapshot, boolean overworld, DensityFunction finalDensity) {
		this.snapshot = snapshot;
		boolean[] found = {false};
		// FINAL is a per-block carve outside vanilla's interpolation. Scan the actual seeded input, then apply its exact
		// channel/bank rule; interpolating across FINAL's discontinuity would put the river bed several blocks too high.
		DensityFunction withoutCarve = finalDensity.mapAll(f -> {
			if (f instanceof ContinentField c && c.role() == ContinentField.Role.FINAL) {
				found[0] = true;
				return c.input();
			}
			return f;
		});
		this.guide = overworld && found[0] && snapshot.table() != null ? snapshot.guide() : null;
		this.surfaceDensity = guide == null ? finalDensity : withoutCarve;
	}

	public boolean active() { return guide != null; }
	boolean v9() { return guide != null && guide.v9(); }
	ContinentGuide guide() { return guide; }
	public DensityFunction surfaceDensity() { return surfaceDensity; }
	public TerrainWorldSnapshot snapshot() { return snapshot; }

	// Build the immutable layout once on first worker demand, never during snapshot capture.
	WonderMesh wonders() {
		if (guide == null || guide.version < 3 || !guide.hasWater()) return null;
		WonderMesh mesh = relief;
		if (mesh == null) {
			synchronized (this) {
				mesh = relief;
				if (mesh == null) relief = mesh = new WonderMesh(guide, snapshot.table());
			}
		}
		return mesh;
	}

	WonderMesh wonders(int tier, int tx, int tz) {
		WonderMesh mesh = wonders();
		if (mesh == null) return null;
		int size = DhGroundTile.size(tier), pad = DhGroundTile.cell(tier);
		int x = tx * size, z = tz * size;
		return mesh.intersects(x - pad, z - pad, x + size + pad, z + size + pad) ? mesh : null;
	}

	/** Force final-density refinement only in the terrain region, even if a user chose rough/coast-only LODs. */
	public boolean refine(int x, int z) {
		return weight(x, z) > 0;
	}

	/** Use the captured table even if this bridge is queried without its Maker's thread scope. */
	private double weight(int x, int z) {
		return guide == null ? 0 : ContinentRegion.weight(snapshot.sea().distance(x, z));
	}

	private boolean river(int x, int z, double[] out) {
		return weight(x, z) == 1 && guide.nearRiver(x, z) && guide.river(x, z, out);
	}

	/** Exact channel floor, or NONE when this is not a channel. Uses FINAL's fractional level, not a rounded approximation. */
	public int channelBed(int x, int z) {
		// The short LOD search around the rough height cannot reach the abyss.
		ContinentShaping.Bed bed = ocean(x, z);
		if (bed != null && bed.low() == bed.high()) return bed.high();
		double[] r = river.get();
		if (guide != null && guide.version >= 3) {
			return weight(x, z) == 1 && guide.water(x, z, r) && r[0] < 0
					? (int) Math.floor(r[1]) : DhGroundTile.NONE;
		}
		if (!river(x, z, r) || r[0] >= r[1] / 2) return DhGroundTile.NONE;
		return (int) Math.floor(ContinentShaping.bedY(Math.max(63, r[2]), r[1]));
	}

	/** The exact solid lower bound imposed outside the channel by FINAL; the input's higher terrain is retained. */
	public int bankTop(int x, int z, int top) {
		int bank = naturalTop(x, z, top);
		return v9() ? (int) Math.round(ContinentShaping.trunkTop(guide, x, z, bank)) : bank;
	}

	private int naturalTop(int x, int z, int top) {
		ContinentShaping.Bed bed = ocean(x, z);
		if (bed != null) return bed.limit(top);
		double[] r = river.get();
		if (guide != null && guide.version >= 3) {
			if (weight(x, z) != 1 || !guide.water(x, z, r) || r[0] < 0 || r[0] >= r[3]) return top;
			return Math.max(top, (int) Math.floor(ContinentShaping.waterBankTop(r)));
		}
		if (!river(x, z, r) || r[0] < r[1] / 2 || r[2] <= 63 || r[0] >= r[1] / 2 + ContinentGuide.BANK_REACH) return top;
		return Math.max(top, (int) Math.floor(r[2] + 1 - (r[0] - r[1] / 2) * 0.5));
	}

	/** Only capture the immutable worker inputs. No vanilla density re-sampling at secondary vertices. */
	@Override public boolean feature(WonderMesh mesh, int x, int z, int r) {
		if (guide.trunks().reserved(x, z, Math.min(40, r + r/2))) return true;
		if (mesh != null && mesh.intersects(x-r,z-r,x+r,z+r)) return true;
		double coast = guide.coast(x,z);
		// Include possible submerged stacks even if no original lattice point hit their cap.
		return coast >= -60-r && coast <= 80+r
				&& com.yourname.radaraddon.worldgen.continent.CoastArchetype.kind(guide,x,z)
				== com.yourname.radaraddon.worldgen.continent.CoastArchetype.CAPE;
	}

	@Override public int surface(WonderMesh mesh, int x, int z, int estimate) {
		if (mesh != null) {
			var column = mesh.column(x,z);
			if (column != null) estimate = column.surface(estimate);
		}
		var bed = ocean(x,z);
		if (bed != null) estimate = bed.limit(estimate);
		if (guide.nearWater(x,z)) {
			double[] r = river.get();
			if (guide.water(x,z,r)) {
				if (r[0] < 0) estimate = (int)Math.floor(r[1]);
				else if (r[0] < r[3]) estimate = Math.max(estimate,(int)Math.floor(ContinentShaping.waterBankTop(r)));
			}
		}
		return (int)Math.round(ContinentShaping.trunkTop(guide,x,z,estimate));
	}

	private ContinentShaping.Bed ocean(int x, int z) {
		return guide == null || guide.version < ContinentGuide.DEEP_OCEAN ? null
				: ContinentShaping.oceanBed(guide, snapshot.sea().distance(x, z), x, z);
	}

	/** ContinentRiverWaterFeature fills through this water block, including levels above the sea. */
	public short riverWater(int x, int z) {
		return riverWater(x, z, wonders());
	}

	private short riverWater(int x, int z, WonderMesh mesh) {
		if (weight(x, z) != 1) return DhGroundTile.NO_WATER;
		int w = ContinentSurface.riverWater(guide, x, z);
		if (w != ContinentSurface.NO_WATER) return (short) w;
		int local = mesh == null ? 0 : mesh.water(x, z);
		return local == 0 ? DhGroundTile.NO_WATER : (short) local;
	}

	/** Landmark top_slide can lie above both vanilla's y256 and rough+64. Start above its actual upper bound there only. */
	public int ceiling(int x, int z, int ordinary) {
		WonderMesh mesh = wonders();
		int start = nativeCeiling(x, z, ordinary);
		return mesh == null ? start : mesh.ceiling(x, z, start);
	}

	int nativeCeiling(int x, int z, int ordinary) {
		if (weight(x, z) <= 0) return ordinary;
		double shift = guide.slide(x, z) * ContinentShaping.weight(snapshot.table().distance(x, z));
		return shift > 0 ? Math.max(ordinary, (int) Math.ceil(256 + shift) + 8) : ordinary;
	}

	/** Water on the existing samples. Tiles without any guide channel keep the unchanged ocean-only path. */
	public DhGroundTile water(DhGroundTile tile) {
		return water(tile, wonders(tile.tier, tile.tx, tile.tz));
	}

	DhGroundTile water(DhGroundTile tile, WonderMesh mesh) {
		if (guide == null || tile.corners == null) return tile;
		short[] cw = DhGroundWater.corners(tile), hw = DhGroundWater.middles(tile);
		int cell = tile.cell(), x0 = tile.tx * tile.size(), z0 = tile.tz * tile.size();
		boolean found = false;
		for (int i = -1; i <= DhGroundTile.N + 1; i++) for (int j = -1; j <= DhGroundTile.N + 1; j++) {
			short w = riverWater(x0 + i * cell, z0 + j * cell, mesh);
			if (w != DhGroundTile.NO_WATER) { cw[(i + 1) * DhGroundTile.CORNERS + j + 1] = w; found = true; }
		}
		for (int i = -1; i <= DhGroundTile.N; i++) for (int j = -1; j <= DhGroundTile.N; j++) {
			short w = riverWater(x0 + i * cell + cell / 2, z0 + j * cell + cell / 2, mesh);
			if (w != DhGroundTile.NO_WATER) { hw[DhGroundTile.at(i, j)] = w; found = true; }
		}
		DhGroundFine fine = found ? DhGroundWater.channelSplits(tile, cw, hw) : tile.fine;
		short[] wx = fine == null ? null : new short[fine.edgeX.length], wz = fine == null ? null : new short[fine.edgeZ.length];
		if (fine != null) {
			java.util.Arrays.fill(wx, DhGroundTile.NO_WATER);
			java.util.Arrays.fill(wz, DhGroundTile.NO_WATER);
			for (int i = 0; i < DhGroundTile.N; i++) for (int j = 0; j <= DhGroundTile.N; j++) if (fine.hasEdgeX(i, j)) {
				int k = DhGroundFine.edgeXAt(i, j);
				short w = riverWater(x0 + i * cell + cell / 2, z0 + j * cell, mesh);
				if (fine != tile.fine && fine.edgeX[k] == DhGroundTile.NONE)
					fine.edgeX[k] = channelEdge(x0 + i * cell + cell / 2, z0 + j * cell, w, DhGroundFine.guessEdgeX(tile, i, j));
				wx[k] = w == DhGroundTile.NO_WATER ? DhGroundWater.seaTop(fine.edgeX[k], tile.sea) : w;
				found |= w != DhGroundTile.NO_WATER;
			}
			for (int i = 0; i <= DhGroundTile.N; i++) for (int j = 0; j < DhGroundTile.N; j++) if (fine.hasEdgeZ(i, j)) {
				int k = DhGroundFine.edgeZAt(i, j);
				short w = riverWater(x0 + i * cell, z0 + j * cell + cell / 2, mesh);
				if (fine != tile.fine && fine.edgeZ[k] == DhGroundTile.NONE)
					fine.edgeZ[k] = channelEdge(x0 + i * cell, z0 + j * cell + cell / 2, w, DhGroundFine.guessEdgeZ(tile, i, j));
				wz[k] = w == DhGroundTile.NO_WATER ? DhGroundWater.seaTop(fine.edgeZ[k], tile.sea) : w;
				found |= w != DhGroundTile.NO_WATER;
			}
		}
		if (found && fine != null) tile = tile.withFine(fine.withWater(wx, wz));
		return found ? tile.withWater(cw, hw) : tile;
	}

	// Sample only the immutable river guide, never an additional chunk, density column or biome.
	private short channelEdge(int x, int z, short water, int guess) {
		if (water == DhGroundTile.NO_WATER) return (short) guess;
		int bed = ContinentSurface.waterBed(guide, x, z);
		return (short) (bed == ContinentSurface.NO_WATER ? guess : bed);
	}

	/** Stable across restart: full persisted guide + polygon + effective shaping settings, never guide.id or server epoch. */
	public long fingerprint() throws IOException {
		CRC32 crc = new CRC32();
		try (DataOutputStream out = new DataOutputStream(new CheckedOutputStream(OutputStream.nullOutputStream(), crc))) {
			out.writeInt(6); // FarMesh V2, paired materials and analytic peak envelope.
			out.writeBoolean(snapshot.table() != null);
			out.writeBoolean(guide != null);
			double[] x = snapshot.polygonX(), z = snapshot.polygonZ();
			out.writeInt(x.length);
			for (int k = 0; k < x.length; k++) { out.writeDouble(x[k]); out.writeDouble(z[k]); }
			out.writeDouble(ContinentShaping.TILT);
			out.writeDouble(ContinentShaping.TILT_TO);
			out.writeDouble(ContinentRegion.INNER + snapshot.oceanWidth());
			out.writeDouble(ContinentRegion.OUTER + snapshot.oceanWidth());
			out.writeLong(snapshot.baseTerrainFingerprint());
			// The full guide (about 24 MB) was hashed once before this snapshot was published at startup, not on a tick.
			if (guide != null) out.writeLong(snapshot.guideFingerprint());
		}
		return crc.getValue();
	}
}
