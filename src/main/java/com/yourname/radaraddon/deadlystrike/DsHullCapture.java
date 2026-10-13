package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.deadlystrike.v2.DsHullSanitizer;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;

import java.io.ByteArrayOutputStream;

/** Copies the live hull and drops sortie-only tags before it can be saved as a blueprint. */
public final class DsHullCapture {
	private DsHullCapture() {
	}

	public static byte[] capture(ServerLevel level, Object ship) {
		if (level == null || ship == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return null;
		}
		try {
			AircraftBlueprint live = FullShipIO.snapshotKeepItems(level, ship, "ai-hull");
			AircraftBlueprint copy = live == null || live.blocks.isEmpty() ? null : com.yourname.radaraddon.shipyard.BlueprintImportScan.sanitize(live);
			if (copy == null || copy.blocks.isEmpty()) {
				return null;
			}
            CompoundTag saved = copy.save();
            stripTransient(saved);
			ByteArrayOutputStream raw = new ByteArrayOutputStream();
			NbtIo.writeCompressed(saved, raw);
			return raw.toByteArray();
		} catch (RuntimeException ex) {
			return null;
		} catch (Exception ex) {
			return null;
		}
	}
    private static void stripTransient(net.minecraft.nbt.Tag value) {
        if (value instanceof CompoundTag compound) {
            for (String key : DsHullSanitizer.TRANSIENT_KEYS) compound.remove(key);
            for (String key : new java.util.ArrayList<>(compound.getAllKeys())) stripTransient(compound.get(key));
        } else if (value instanceof net.minecraft.nbt.ListTag list) {
            for (net.minecraft.nbt.Tag child : list) stripTransient(child);
        }
    }

}
