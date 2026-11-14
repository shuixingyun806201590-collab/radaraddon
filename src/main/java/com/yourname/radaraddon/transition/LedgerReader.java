package com.yourname.radaraddon.transition;

import com.simibubi.create.content.contraptions.MountedFluidStorage;
import com.simibubi.create.content.contraptions.MountedStorage;
import com.yourname.radaraddon.transition.rail.RailCarriageContraption;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * CVBG-RAIL-1 §3.7: builds a {@link TransitionLedger} from each side's own truth source (review H2, N2, M4).
 * <ul>
 *   <li>Shipyard cells: block states; a block entity Create mounts as storage contributes only its items / fluids - a
 *       vanilla {@link Container} by its OWN slots (each half of a double chest; Forge would hand each half a handler
 *       wrapping all 54), anything else through its capability with handlers counted once by identity (a multi-block
 *       vault shares one); any other block entity by its NBT (multiblock {@code Controller} made relative, M4).</li>
 *   <li>A carriage: the captured block states; the mounted storage's live handlers for the cells that have one; the
 *       captured NBT (Controller contraption-local, made relative) for the rest; glue boxes.</li>
 * </ul>
 * Reads only. Server side; top-level class.
 */
public final class LedgerReader {

	private LedgerReader() {}

	/** The cells of {@code positions} in {@code level} as they are now, plus {@code glue} boxes. */
	public static TransitionLedger cells(Level level, Iterable<BlockPos> positions, int glue) {
		TransitionLedger l = new TransitionLedger();
		Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		for (BlockPos p : positions) {
			BlockState st = level.getBlockState(p);
			if (st.isAir()) {
				continue;
			}
			l.block(st.toString());
			BlockEntity be = level.getBlockEntity(p);
			if (be == null) {
				continue;
			}
			boolean items = MountedStorage.canUseAsStorage(be), fluids = MountedFluidStorage.canUseAsStorage(be);
			if (items || fluids) {
				if (items) {
					if (be instanceof Container c) {
						for (int i = 0; i < c.getContainerSize(); i++) {
							item(l, c.getItem(i));
						}
					} else {
						IItemHandler h = be.getCapability(ForgeCapabilities.ITEM_HANDLER, null).orElse(null);
						if (h != null && seen.add(h)) {
							for (int i = 0; i < h.getSlots(); i++) {
								item(l, h.getStackInSlot(i));
							}
						}
					}
				}
				if (fluids) {
					IFluidHandler h = be.getCapability(ForgeCapabilities.FLUID_HANDLER, null).orElse(null);
					if (h != null && seen.add(h)) {
						fluids(l, h);
					}
				}
				continue;
			}
			l.blockEntity(relative(be.saveWithFullMetadata(), p));
		}
		l.glue(glue);
		return l;
	}

	/** A carriage's contents: captured blocks, live mounted storage, captured NBT of the rest, glue. */
	public static TransitionLedger carriage(RailCarriageContraption c) {
		TransitionLedger l = new TransitionLedger();
		Map<BlockPos, MountedStorage> items = c.railStorage().itemCells();
		Map<BlockPos, MountedFluidStorage> fluids = c.railStorage().fluidCells();
		for (StructureBlockInfo info : c.getBlocks().values()) {
			l.block(info.state().toString());
			BlockPos local = info.pos();
			MountedStorage ms = items.get(local);
			MountedFluidStorage mf = fluids.get(local);
			// classified by what the cell was when captured (review M5): Create does not save storage it never took over,
			// so after a reload the map alone would move such a cell to the NBT reading while the shipyard side reads it
			// as storage. An untaken storage cell held nothing (the install ledger would have differed), so: nothing.
			if (c.isStorageCell(local)) {
				if (ms != null && ms.isValid()) {
					IItemHandler h = ms.getItemHandler();
					for (int i = 0; i < h.getSlots(); i++) {
						item(l, h.getStackInSlot(i));
					}
				}
				if (mf != null && mf.isValid()) {
					fluids(l, mf.getFluidHandler());
				}
				continue;
			}
			if (info.nbt() != null) {
				l.blockEntity(relative(info.nbt(), local));
			}
		}
		l.glue(c.glueBoxes().size());
		return l;
	}

	/** NBT tree of a block entity at {@code cell}, multiblock references relative to the cell (both sides alike). */
	static Map<String, Object> relative(CompoundTag nbt, BlockPos cell) {
		Map<String, Object> tree = NbtTree.of(nbt);
		if (tree.containsKey(MultiblockNbt.CONTROLLER) || tree.containsKey(MultiblockNbt.LAST_KNOWN)) {
			tree = MultiblockNbt.relativeForLedger(tree, cell.getX(), cell.getY(), cell.getZ());
		}
		return tree;
	}

	static void item(TransitionLedger l, ItemStack s) {
		if (s == null || s.isEmpty()) {
			return;
		}
		Object id = ForgeRegistries.ITEMS.getKey(s.getItem());
		CompoundTag tag = s.getTag();
		l.item(id + (tag == null ? "" : TransitionLedger.canonical(NbtTree.of(tag))), s.getCount());
	}

	static void fluids(TransitionLedger l, IFluidHandler h) {
		for (int i = 0; i < h.getTanks(); i++) {
			FluidStack f = h.getFluidInTank(i);
			if (f == null || f.isEmpty()) {
				continue;
			}
			Object id = ForgeRegistries.FLUIDS.getKey(f.getFluid());
			CompoundTag tag = f.getTag();
			l.fluid(id + (tag == null ? "" : TransitionLedger.canonical(NbtTree.of(tag))), f.getAmount());
		}
	}
}
