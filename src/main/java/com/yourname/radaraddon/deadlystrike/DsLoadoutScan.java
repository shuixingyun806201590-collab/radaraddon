package com.yourname.radaraddon.deadlystrike;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
import com.yourname.radaraddon.block.entity.BvrAirBrainBlockEntity;
import com.yourname.radaraddon.block.entity.FighterAirBrainBlockEntity;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.ordnance.OrdinanceCoreBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;


/**
 * 只扫已有 BE / 已组装挂架，不 getBlockEntity。
 */
public final class DsLoadoutScan {

	private static final int MAX_SLOTS = 48;
	private static final int TTL = 80;


	private DsLoadoutScan() {
	}

	public static DsLoadout of(ServerLevel level, long shipId) {
		if (level == null || shipId <= 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return DsLoadout.empty(shipId, 0L);
		}
		long now = level.getGameTime();
		var cache = DsWeaponWorldState.of(level).loadouts;
        DsLoadout hit = cache.get(shipId);
		if (hit != null && now >= hit.scannedAt && now - hit.scannedAt < TTL) {
			return hit;
		}
		DsLoadout fresh = scan(level, shipId, now);
		cache.put(shipId, fresh);
		if (cache.size() > 256) {
			cache.entrySet().removeIf(e -> now - e.getValue().scannedAt > TTL * 4L);
		}
		return fresh;
	}

	public static void invalidate(long shipId) {
		if (shipId > 0L) {
			DsWeaponWorldState.invalidateLoadout(shipId);
		}
	}

	/** Loaded air-to-air racks on a ship (0 if missing / not scanned). */
	public static int aamCount(ServerLevel level, long shipId) {
		return of(level, shipId).aamCount();
	}

	private static DsLoadout scan(ServerLevel level, long shipId, long now) {
		Object ship = VS2ReflectionHelper.getLoadedShipById(level, shipId);
		if (ship == null) {
			ship = VS2ReflectionHelper.getShipById(level, shipId);
		}
		if (ship == null) {
			return DsLoadout.empty(shipId, now);
		}
		List<DsWeaponSlot> slots = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		boolean[] air = {false};
		AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
		if (yard != null) {
			ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
			if (yardLevel == null) {
				yardLevel = level;
			}
			List<LaserPodRackScan.Slot> mounted = new ArrayList<>();
			LaserPodRackScan.collectLoadedShipRacks(yardLevel, ship, shipId, yard, mounted, MAX_SLOTS);
			for (LaserPodRackScan.Slot slot : mounted) absorbSlot(yardLevel, slot, slots, seen);
			ExistingBlockEntities.forEachBox(yardLevel,
					(int) Math.floor(yard.minX), (int) Math.floor(yard.minY), (int) Math.floor(yard.minZ),
					(int) Math.ceil(yard.maxX), (int) Math.ceil(yard.maxY), (int) Math.ceil(yard.maxZ),
					be -> absorbBe(be, slots, seen, air));
		}
		AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
		if (worldBox != null && slots.size() < MAX_SLOTS) {
			List<LaserPodRackScan.Slot> extra = new ArrayList<>();
			ContraptionRackAccess.collect(level, worldBox, shipId, true, extra);
			for (LaserPodRackScan.Slot slot : extra) {
				absorbSlot(level, slot, slots, seen);
			}
		}
		return new DsLoadout(shipId, now, air[0], slots);
	}

	private static void absorbBe(BlockEntity be, List<DsWeaponSlot> slots, Set<Long> seen, boolean[] air) {
		if (be == null) {
			return;
		}
		if (be instanceof FighterAirBrainBlockEntity || be instanceof BvrAirBrainBlockEntity) {
			air[0] = true;
			return;
		}
		String cn = be.getClass().getName();
		if (cn.contains(".ai_air.") || cn.contains(".experimental_ai.AiAir")) {
			air[0] = true;
			return;
		}
		if (be instanceof AIMissileBlockEntity) {
			return;
		}
		if (slots.size() >= MAX_SLOTS) {
			return;
		}
		BlockPos pos = be.getBlockPos();
		if (!seen.add(pos.asLong())) {
			return;
		}
		if (be instanceof OrdinanceCoreBlockEntity) {
            int stock = be.getLevel() instanceof ServerLevel level
                    ? com.yourname.radaraddon.ordnance.OrdinanceLaunch.aiStock(level, pos) : -1;
			slots.add(new DsWeaponSlot(DsWeaponChannel.ORDINANCE, pos, 35, stock > 0, stock));
			return;
		}
        if (be instanceof com.yourname.radaraddon.bread.block.entity.SmokeLauncherBlockEntity smoke) {
            int count = smoke.getAmmo();
            slots.add(new DsWeaponSlot(DsWeaponChannel.RACK, pos, DsWeaponSlot.KIND_SMOKE, count > 0, count));
            return;
        }
		if (be instanceof com.yourname.radaraddon.fleet.MineRailBlockEntity rail
				&& rail.kind() == com.yourname.radaraddon.fleet.MineRailKind.RELEASE) {
            int count = rail.observedRounds();
			slots.add(new DsWeaponSlot(DsWeaponChannel.RACK, pos, DsWeaponSlot.KIND_MINE_RAIL, count > 0, count));
			return;
		}
		net.minecraft.world.level.block.state.BlockState tube = be.getBlockState();
		if (com.yourname.radaraddon.torpedo.TorpedoOps.isGuidedTube(tube)
				|| com.yourname.radaraddon.torpedo.TorpedoOps.isDumbTube(tube)) {
			int ammo = com.yourname.radaraddon.torpedo.TorpedoOps.isDumbTube(tube) ? 1
					: be instanceof com.yourname.radaraddon.bread.block.entity.HighexplosiveguidedtorpedoblockBlockEntity guided
					? com.yourname.radaraddon.torpedo.TorpedoOps.countAmmo(guided) : -1;
			slots.add(new DsWeaponSlot(DsWeaponChannel.RACK, pos, DsWeaponSlot.KIND_TORPEDO, ammo > 0, ammo));
			return;
		}
		LaserPodRackScan.Slot slot = LaserPodRackScan.classify(be.getBlockState(), pos, be);
		if (slot == null || !slot.loaded()) {
			seen.remove(pos.asLong());
			return;
		}
		int kind = slot.kind();
		if (kind == 34) {
			seen.remove(pos.asLong());
			return;
		}
		if (kind == 35) {
            int stock = be.getLevel() instanceof ServerLevel level
                    ? com.yourname.radaraddon.ordnance.OrdinanceLaunch.aiStock(level, pos) : -1;
			slots.add(new DsWeaponSlot(DsWeaponChannel.ORDINANCE, pos, 35, stock > 0, stock));
			return;
		}
		slots.add(new DsWeaponSlot(DsWeaponChannel.RACK, pos, kind, true, slot.count()));
	}

	private static void absorbSlot(ServerLevel level, LaserPodRackScan.Slot slot, List<DsWeaponSlot> slots, Set<Long> seen) {
		if (slot == null || !slot.loaded() || slots.size() >= MAX_SLOTS) {
			return;
		}
		BlockPos pos = slot.pos();
		if (pos == null || !seen.add(pos.asLong())) {
			return;
		}
		int kind = slot.kind();
		if (kind == 34) {
			seen.remove(pos.asLong());
			return;
		}
		if (kind == 35) {
			int stock = com.yourname.radaraddon.ordnance.OrdinanceLaunch.aiStock(level, pos);
            slots.add(new DsWeaponSlot(DsWeaponChannel.ORDINANCE, pos, 35, stock > 0, stock));
			return;
		}
		slots.add(new DsWeaponSlot(DsWeaponChannel.RACK, pos, kind, true, slot.count()));
	}
}
