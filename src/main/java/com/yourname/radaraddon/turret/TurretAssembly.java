package com.yourname.radaraddon.turret;

import java.util.List;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;

/**
 * PL-023: what activating / stowing a turret did. {@code part} = the turret part's entity id on a successful activation;
 * {@code glue} = the turret's glue boxes as built, relative to the ring block's corner (the ring keeps them and puts them
 * back on stowing); {@code live} = the positions of the blocks that stayed in the
 * world (P1b, {@link TurretFrames}); {@code blocks} = how many blocks the part took / put back; {@code cannons} = cells of the
 * cannon blocks the search passed over (left for the trunnions; review L14). Top-level record.
 */
public record TurretAssembly(boolean ok, @Nullable UUID part, List<AABB> glue, List<BlockPos> live, int blocks, Component message, List<BlockPos> cannons) {
	public static TurretAssembly failed(Component message) {
		return new TurretAssembly(false, null, List.of(), List.of(), 0, message, List.of());
	}
}
