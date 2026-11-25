package com.yourname.radaraddon.dhground.client;

/** FM2-1a: one column as Distant Horizons has it (DhGroundDhTerrain.column): what the mesh would want of it. Top-level (project rule). */
public final class DhGroundDhColumn {
	/** Found in DH's data at all (false: no section there, or no non-air segment). */
	public boolean found;
	/** The top of the highest non-air segment (exclusive, block y), and of the highest solid one; NaN if none. */
	public double top = Double.NaN, solidTop = Double.NaN;
	/** The top segment is a liquid (water, lava...): its top is the surface, solidTop the bed under it. */
	public boolean liquidTop;
	/** The top segment's block (DH's serial string) and biome (its name). */
	public String block = "", biome = "";
	/** Segments in the column. */
	public int segments;
}
