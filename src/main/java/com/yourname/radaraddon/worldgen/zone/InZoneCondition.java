package com.yourname.radaraddon.worldgen.zone;

import com.mojang.serialization.MapCodec;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.SurfaceRules;

/**
 * TERR-0 surface rule condition {@code radaraddon:in_zone}: true where the zone weight is at least 0.5. Reads the column
 * from the surface context ({@code blockX}/{@code blockZ} and the {@code Condition} interface are opened by the mod's
 * access transformer) and the zone from {@link ZoneTerrain} at test time.
 */
public enum InZoneCondition implements SurfaceRules.ConditionSource {
	INSTANCE;

	public static final KeyDispatchDataCodec<InZoneCondition> CODEC = KeyDispatchDataCodec.of(MapCodec.unit(INSTANCE));

	@Override
	public KeyDispatchDataCodec<? extends SurfaceRules.ConditionSource> codec() {
		return CODEC;
	}

	@Override
	public SurfaceRules.Condition apply(SurfaceRules.Context ctx) {
		return () -> ZoneTerrain.inZone(ctx.blockX, ctx.blockZ);
	}
}
