package com.yourname.radaraddon.island;

/** Duck on TAOV {@code MinerBuildingData} extra NBT. */
public interface IMinerProductOverride {

	String radaraddon$mineName();

	String radaraddon$mineNbt();

	void radaraddon$setMineProduct(String name, String nbt);

	default boolean radaraddon$hasMineOverride() {
		String n = radaraddon$mineName();
		String t = radaraddon$mineNbt();
		return (n != null && !n.isBlank()) || (t != null && !t.isBlank());
	}
}
