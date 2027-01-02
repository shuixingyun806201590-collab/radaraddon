package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.Contraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.slf4j.Logger;

/**
 * Review H1: a turret block shot away takes with it what Create attached to its cell. A block shot off a hull is set to
 * air and a chest spills its contents; in a turret part the contents live in Create's mounted storage, which would
 * simply never be written back when the cell is gone - the items would evaporate on stowing. Here, before the cell is
 * emptied: its mounted storage is emptied into the world at the hit point and removed, its interaction behaviour is
 * removed, and whoever sits on a seat at that cell is put down. Create keeps these in protected members (the part may be
 * a plain crane part read back from a save, so no subclass can help): reached by reflection once; a miss is logged and
 * the items then stay in the part's storage (lost on stowing, as before). Server thread. Top-level class.
 */
public final class TurretStorageDrops {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
	private static boolean resolved;
	@Nullable
	private static Field storageManager, storageMap, interactors;

	private TurretStorageDrops() {}

	@SuppressWarnings("unchecked")
	static void transfer(Contraption from, Contraption to) {
		resolve();
		if (storageManager == null || storageMap == null) return;
		try {
			var source = (com.simibubi.create.content.contraptions.MountedStorageManager)storageManager.get(from);
			var target = (com.simibubi.create.content.contraptions.MountedStorageManager)storageManager.get(to);
			if(source == null || target == null) return;
			var src = (Map<BlockPos, ?>)storageMap.get(source);
			if(src.isEmpty()) return;
			((Map<BlockPos,Object>)storageMap.get(target)).putAll(src);
			src.clear();
			target.createHandlers();
		} catch (IllegalAccessException ex) {
			throw new IllegalStateException("Cannot restore pitch storage",ex);
		}
	}

	/** Empties and removes what is attached to {@code local} of {@code part}; items drop at {@code at} (world). */
	public static int spill(ServerLevel level, CranePartEntity part, BlockPos local, Vec3 at) {
		Contraption c = part.getContraption();
		if (c == null) {
			return 0;
		}
		resolve();
		int dropped = 0;
		try {
			if (storageManager != null && storageMap != null) {
				Object manager = storageManager.get(c);
				Object map = manager == null ? null : storageMap.get(manager);
				if (map instanceof Map<?, ?> m) {
					Object st = m.remove(local);
					if (st instanceof com.simibubi.create.content.contraptions.MountedStorage ms) {
						IItemHandlerModifiable items = ms.getItemHandler();
						for (int i = 0; items != null && i < items.getSlots(); i++) {
							ItemStack stack = items.getStackInSlot(i);
							if (!stack.isEmpty()) {
								items.setStackInSlot(i, ItemStack.EMPTY);
								Containers.dropItemStack(level, at.x, at.y, at.z, stack);
								dropped++;
							}
						}
						// the combined inventory Create hands to clicks and funnels is rebuilt without this storage
						((com.simibubi.create.content.contraptions.MountedStorageManager) manager).createHandlers();
					}
				}
			}
			if (interactors != null && interactors.get(c) instanceof Map<?, ?> im) {
				im.remove(local);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOG.warn("[turret] spilling the storage of a destroyed turret block failed", e);
		}
		// a seat at that cell: its rider is put down
		int seat = c.getSeats().indexOf(local);
		if (seat >= 0) {
			for (Map.Entry<UUID, Integer> en : c.getSeatMapping().entrySet()) {
				if (en.getValue() == seat) {
					for (Entity rider : part.getPassengers()) {
						if (en.getKey().equals(rider.getUUID())) {
							rider.stopRiding();
						}
					}
				}
			}
		}
		return dropped;
	}

	/** The item handlers of the part's mounted storages by local cell (empty when Create's fields were not found). */
	public static Map<BlockPos, IItemHandlerModifiable> storages(CranePartEntity part) {
		Map<BlockPos, IItemHandlerModifiable> out = new java.util.LinkedHashMap<>();
		Contraption c = part == null ? null : part.getContraption();
		if (c == null) {
			return out;
		}
		resolve();
		try {
			Object manager = storageManager == null ? null : storageManager.get(c);
			Object map = manager == null || storageMap == null ? null : storageMap.get(manager);
			if (map instanceof Map<?, ?> m) {
				for (Map.Entry<?, ?> en : m.entrySet()) {
					if (en.getKey() instanceof BlockPos p && en.getValue() instanceof com.simibubi.create.content.contraptions.MountedStorage ms
							&& ms.getItemHandler() != null) {
						out.put(p, ms.getItemHandler());
					}
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOG.warn("[turret] reading the turret's mounted storages failed", e);
		}
		return out;
	}

	private static void resolve() {
		if (resolved) {
			return;
		}
		resolved = true;
		try {
			storageManager = Contraption.class.getDeclaredField("storage");
			storageManager.setAccessible(true);
			storageMap = com.simibubi.create.content.contraptions.MountedStorageManager.class.getDeclaredField("storage");
			storageMap.setAccessible(true);
			interactors = Contraption.class.getDeclaredField("interactors");
			interactors.setAccessible(true);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOG.warn("[turret] Create's mounted storage fields not found: what a destroyed turret block held will not drop", e);
			storageManager = null;
		}
	}
}
