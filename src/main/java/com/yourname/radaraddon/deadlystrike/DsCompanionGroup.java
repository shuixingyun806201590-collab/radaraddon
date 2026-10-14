package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Places companion ships after the parent marker is known. A short count removes that group. */
public final class DsCompanionGroup {
	private DsCompanionGroup() {
	}

	public static boolean attach(ServerLevel level, Object parent, List<?> extras) {
		if (level == null || parent == null || extras == null || extras.isEmpty()) {
			return false;
		}
		List<BlueprintControlCraft.CompanionPart> parts = new ArrayList<>();
		int expected = 0;
		for (Object item : extras) {
			if (!(item instanceof BlueprintControlCraft.CompanionPart part)) {
				continue;
			}
			parts.add(part);
			if (part.blocks != null && !part.blocks.isEmpty()) {
				expected++;
			}
		}
		if (expected == 0) {
			return false;
		}
		var deployed = BlueprintControlCraft.deployCompanions(level, parent, parts, Rotation.NONE, new HashMap<>(), new HashMap<>());
		if (deployed.size() != expected) {
			for (Object ship : deployed.values()) {
				VS2ShipOps.deleteShip(level, ship);
			}
			VS2ShipOps.deleteShip(level, parent);
			return false;
		}
		return true;
	}
}
