package com.yourname.radaraddon.transition.rail;

import com.simibubi.create.content.contraptions.MountedFluidStorage;
import com.simibubi.create.content.contraptions.MountedStorage;
import com.simibubi.create.content.contraptions.MountedStorageManager;
import java.util.Collections;
import java.util.Map;
import net.minecraft.core.BlockPos;

/**
 * CVBG-RAIL-1 §3.7: Create's mounted storage of a rail carriage, with read access to the per-cell maps (protected in
 * MountedStorageManager) - the ledger reads each cell's live handler (the truth while on the rail) and the writer needs
 * to know whether a cell's storage was taken over ({@link MountedStorage#isValid}). Behaviour is Create's own.
 * Top-level class.
 */
public class RailStorageManager extends MountedStorageManager {

	/** Item storage by contraption-local position (read only view). */
	public Map<BlockPos, MountedStorage> itemCells() {
		return storage == null ? Map.of() : Collections.unmodifiableMap(storage);
	}

	/** Fluid storage by contraption-local position (read only view). */
	public Map<BlockPos, MountedFluidStorage> fluidCells() {
		return fluidStorage == null ? Map.of() : Collections.unmodifiableMap(fluidStorage);
	}

	/** Empty every taken-over handler in place (no combined inventory needed). */
	public void emptyAll() {
		if (storage != null) {
			for (MountedStorage ms : storage.values()) {
				net.minecraftforge.items.IItemHandlerModifiable h = ms.isValid() ? ms.getItemHandler() : null;
				if (h != null) {
					for (int i = 0; i < h.getSlots(); i++) {
						h.setStackInSlot(i, net.minecraft.world.item.ItemStack.EMPTY);
					}
				}
			}
		}
		if (fluidStorage != null) {
			for (MountedFluidStorage mf : fluidStorage.values()) {
				if (mf.isValid() && mf.getFluidHandler() != null) {
					net.minecraftforge.fluids.capability.IFluidHandler h = mf.getFluidHandler();
					for (int t = 0; t < h.getTanks(); t++) {
						h.drain(h.getFluidInTank(t).copy(), net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
					}
				}
			}
		}
	}

	/** Drop one cell's storage (reconcile after a failed write-back: the world kept that cell). */
	public void forget(BlockPos local) {
		if (storage != null) {
			storage.remove(local);
		}
		if (fluidStorage != null) {
			fluidStorage.remove(local);
		}
	}
}
