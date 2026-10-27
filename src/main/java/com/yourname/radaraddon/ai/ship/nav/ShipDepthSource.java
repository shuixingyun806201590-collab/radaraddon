package com.yourname.radaraddon.ai.ship.nav;

/**
 * The only way the navigation core reads terrain (SH-NAV card, section 3.1). The game side implements it over the loaded chunks'
 * {@code Heightmap.OCEAN_FLOOR} or the world-generator probe; the core counts every call against {@link ShipNavBudget} and never
 * calls it outside {@link ShipNavMap#service(ShipNavBudget)}.
 */
public interface ShipDepthSource {
	/** World Y of the top solid block at block column (x, z): sea floor under water, the ground on land; NaN = unknown (not loaded, no probe). */
	double floorY(int x, int z);
}
