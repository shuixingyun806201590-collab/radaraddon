package com.yourname.radaraddon.aps;

import com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Re-read loaded inventory; the launcher cache supplies locations, never stale ammunition counts. */
public final class EcsWeaponInventory {
    private EcsWeaponInventory() {}
    public static List<EcsWeaponStock> read(ServerLevel level, BlockPos console, List<ApsCellStatus> cells) {
        if (!VsPhysics.isLiveLevel(level)) return List.of();
        long own = VsPhysics.shipId(VsPhysics.shipAt(level, console));
        Map<String, EcsWeaponStock> stocks = new TreeMap<>();
        Set<BlockPos> seen = new HashSet<>();
        for (ApsCellStatus c : cells) {
            if (!seen.add(c.pos())) continue;
            var be = ExistingBlockEntities.get(level, c.pos());
            if (!(be instanceof Container inventory)) continue;
            if (VsPhysics.shipId(VsPhysics.shipAt(level, c.pos())) != own) continue;
            int cooldown = be instanceof GroundmissilelauncherheadBlockEntity vls ? vls.getCooldown() : c.cooldown();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                var stack = inventory.getItem(slot);
                if (!ApsFireControl.isAntimissileStack(stack)) continue;
                var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (key == null || key.toString().length() > 128) continue;
                String id = key.toString(), label = stack.getItem().getDescriptionId();
                if (label.length() > 256 || label.isBlank()) continue;
                var old = stocks.get(id);
                if (old == null && stocks.size() >= EcsWeaponStock.MAX_TYPES) continue;
                int count = Math.min(EcsWeaponStock.MAX_ROUNDS, stack.getCount());
                int loaded = Math.min(EcsWeaponStock.MAX_ROUNDS, (old == null ? 0 : old.loaded()) + count);
                int ready = Math.min(loaded, (old == null ? 0 : old.ready()) + (cooldown <= 0 ? count : 0));
                stocks.put(id, new EcsWeaponStock(id, label, loaded, ready));
            }
        }
        return List.copyOf(stocks.values());
    }
}
