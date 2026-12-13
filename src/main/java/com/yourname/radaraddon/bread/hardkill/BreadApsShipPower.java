package com.yourname.radaraddon.bread.hardkill;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;

/**
 * B2A-2 3.3a: an APS tops itself up from the six blocks next to it and, on a VS ship, from the ship's own batteries
 * (user 11-24: "use the batteries on the VS structure, no cable needed"). A battery is any already existing block entity
 * in the ship's loaded chunks that lets energy out and holds >= 10,000 FE (APS themselves excluded). One cached battery
 * list per ship, rescanned at most every 100 ticks and only when one of its APS is short. Read-only lookups only.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class BreadApsShipPower {
	private static final Map<Long, List<BlockPos>> BATTERIES = new HashMap<>();
	private static final Map<Long, Long> SCANNED_AT = new HashMap<>();
	/** Debug counter for the acceptance item (scans per ship). */
	public static long scans;

	private BreadApsShipPower() {}

	/** Neighbours first, then (on a ship) the ship's batteries; nothing when already full. */
	public static void refill(ServerLevel level, BlockPos pos, BreadApsBlockEntity be) {
		if (room(be) <= 0) return;
		if (ContraptionWeapons.active(level)) {
			refillMounted(level, pos, be);
			return;
		}
		pullNeighbours(level, pos, be);
		if (room(be) <= 0) return;
		Object ship = VsPhysics.shipAt(level, pos);
		if (ship == null) return;
		long id = VsPhysics.shipId(ship);
		List<BlockPos> list = batteries(level, ship, id);
		if (list.isEmpty()) return;
		int tried = 0, budget = Math.min(BreadApsPower.DRAW_MAX, room(be));
		for (int i = 0; i < list.size() && tried < BreadApsPower.DRAW_BATTERIES && budget > 0; ) {
			BlockEntity src = ExistingBlockEntities.get(level, list.get(i));
			IEnergyStorage e = src == null || src instanceof BreadApsBlockEntity ? null : source(src);
			if (e == null) {
				list.remove(i);
				continue;
			}
			tried++;
			int got = take(e, budget, be);
			budget -= got;
			i++;
		}
	}

	/** Captured neighbours/batteries, then the true parent ship. One bounded draw, never a local-world lookup. */
	private static void refillMounted(ServerLevel level, BlockPos pos, BreadApsBlockEntity be) {
		int budget = Math.min(BreadApsPower.DRAW_MAX, room(be));
		int tried = 0;
		java.util.Set<BlockEntity> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		for (Direction d : Direction.values()) {
			if (budget <= 0 || tried >= BreadApsPower.DRAW_BATTERIES) return;
			BlockEntity n = ContraptionWeapons.blockEntity(level, pos.relative(d));
			if (n == null || n instanceof BreadApsBlockEntity || !seen.add(n)) continue;
			IEnergyStorage src = n.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).orElse(null);
			if (src == null) src = n.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
			if (src == null || !src.canExtract()) continue;
			tried++;
			int got = take(src, budget, be);
			budget -= got;
			if (got > 0) ContraptionWeapons.changed(n);
		}
		for (BlockEntity n : ContraptionWeapons.members(level, BlockEntity.class)) {
			if (budget <= 0 || tried >= BreadApsPower.DRAW_BATTERIES) return;
			if (n instanceof BreadApsBlockEntity || n.isRemoved() || !seen.add(n)) continue;
			IEnergyStorage src = source(n);
			if (src == null || src.getMaxEnergyStored() < BreadApsPower.BATTERY_MIN) continue;
			tried++;
			int got = take(src, budget, be);
			budget -= got;
			if (got > 0) ContraptionWeapons.changed(n);
		}
		Object ship = BreadApsFrame.ship(level, pos);
		if (ship == null) return;
		List<BlockPos> list = batteries(level, ship, VsPhysics.shipId(ship));
		for (int i = 0; i < list.size() && budget > 0 && tried < BreadApsPower.DRAW_BATTERIES; ) {
			BlockEntity n = ExistingBlockEntities.get(level, list.get(i));
			IEnergyStorage src = n == null || n instanceof BreadApsBlockEntity ? null : source(n);
			if (src == null) {
				list.remove(i);
				continue;
			}
			i++;
			if (!seen.add(n)) continue;
			tried++;
			budget -= take(src, budget, be);
		}
	}

	private static int room(BreadApsBlockEntity be) {
		return BreadApsPower.CAPACITY - be.energy();
	}

	/** Like the CIWS pull, but one draw takes at most DRAW_MAX in all (so one switch-on attempt can reach START_MIN). */
	private static void pullNeighbours(ServerLevel level, BlockPos pos, BreadApsBlockEntity be) {
		int budget = BreadApsPower.DRAW_MAX;
		for (Direction d : Direction.values()) {
			int r = Math.min(room(be), budget);
			if (r <= 0) return;
			BlockEntity n = ExistingBlockEntities.get(level, pos.relative(d));
			if (n == null || n instanceof BreadApsBlockEntity) continue;
			IEnergyStorage src = n.getCapability(ForgeCapabilities.ENERGY, d.getOpposite()).orElse(null);
			if (src == null) src = n.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
			if (src == null || !src.canExtract()) continue;
			budget -= take(src, r, be);
		}
	}

	/** Simulate, then take; returns what moved. */
	private static int take(IEnergyStorage src, int want, BreadApsBlockEntity be) {
		int sim = src.extractEnergy(Math.min(want, room(be)), true);
		if (sim <= 0) return 0;
		int got = src.extractEnergy(sim, false);
		if (got > 0) be.setEnergy(be.energy() + got);
		return got;
	}

	private static IEnergyStorage source(BlockEntity be) {
		IEnergyStorage e = be.getCapability(ForgeCapabilities.ENERGY, null).orElse(null);
		if (e != null && e.canExtract()) return e;
		for (Direction d : Direction.values()) {
			e = be.getCapability(ForgeCapabilities.ENERGY, d).orElse(null);
			if (e != null && e.canExtract()) return e;
		}
		return null;
	}

	private static List<BlockPos> batteries(ServerLevel level, Object ship, long id) {
		List<BlockPos> list = BATTERIES.get(id);
		Long at = SCANNED_AT.get(id);
		long now = level.getGameTime();
		if (list != null && at != null && now - at < BreadApsPower.SCAN_PERIOD) return list;
		SCANNED_AT.put(id, now);
		list = new ArrayList<>();
		AABB box = VsPhysics.localBounds(ship);
		if (box != null) {
			scans++;
			List<BlockPos> found = list;
			ExistingBlockEntities.forEachBox(level, (int) Math.floor(box.minX), (int) Math.floor(box.minY), (int) Math.floor(box.minZ),
					(int) Math.floor(box.maxX), (int) Math.floor(box.maxY), (int) Math.floor(box.maxZ), be -> {
						if (be instanceof BreadApsBlockEntity || be.isRemoved()) return;
						IEnergyStorage e = source(be);
						if (e != null && e.getMaxEnergyStored() >= BreadApsPower.BATTERY_MIN) found.add(be.getBlockPos());
					});
		}
		BATTERIES.put(id, list);
		return list;
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		BATTERIES.clear();
		SCANNED_AT.clear();
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		BATTERIES.clear();
		SCANNED_AT.clear();
	}
}
