package com.yourname.radaraddon.transition;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.transition.rail.RailCarriageContraption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * CVBG-RAIL-1 gate-2 review H2: before a ship gets on the rail, every block entity that is not mounted storage goes
 * through the release writer's own path - {@link ShipyardBlockWriter#prepareTag} at another position, a detached
 * block entity loads it and saves again - and the ledger entries before and after must be equal. A block entity that
 * stores what it never reads (a beacon's levels), an absolute position (a redstone link's last known position) or
 * anything else that changes would make the carriage refuse every release; it is refused before install instead.
 * Read only (detached block entities, never added to a level). Server side; top-level class.
 */
public final class BlockEntityRoundTrip {

	private BlockEntityRoundTrip() {}

	/**
	 * Block ids of {@code c}'s cells whose block entity would not come back unchanged when written at shipyard base
	 * {@code base} (choose a base away from the source so absolute coordinates show). Storage cells are skipped (their
	 * contents travel through the mounted storage, the ledger reads those handlers).
	 */
	public static List<String> failures(RailCarriageContraption c, BlockPos base) {
		Set<String> bad = new LinkedHashSet<>();
		for (StructureBlockInfo info : c.getBlocks().values()) {
			if (info.nbt() == null || c.isStorageCell(info.pos())) {
				continue;
			}
			String id = String.valueOf(ForgeRegistries.BLOCKS.getKey(info.state().getBlock()));
			if (!ShipEligibility.whitelisted(id) || bad.contains(id)) {
				continue;                                 // refused anyway / already listed (one log line per id)
			}
			try {
				String diff = diff(info, base);
				if (diff != null) {
					bad.add(id);
					RadarAddonMod.LOGGER.info("[CVBG] {} at local {} does not survive the release writer: {}", id, info.pos().toShortString(),
							diff);
				}
			} catch (RuntimeException e) {
				bad.add(id);
				RadarAddonMod.LOGGER.info("[CVBG] {} at local {}: round trip threw {}", id, info.pos().toShortString(), e.toString());
			}
		}
		return new ArrayList<>(bad);
	}

	/** Null if equal; otherwise the ledger difference. */
	static String diff(StructureBlockInfo info, BlockPos base) {
		if (!(info.state().getBlock() instanceof EntityBlock eb)) {
			return "no block entity block";
		}
		BlockPos pos = base.offset(info.pos());
		BlockEntity be = eb.newBlockEntity(pos, info.state());
		if (be == null) {
			return "no block entity";
		}
		CompoundTag tag = ShipyardBlockWriter.prepareTag(info, base, pos);
		if (tag == null) {
			return "nbt not accepted by the block entity type";
		}
		be.load(tag);
		CompoundTag out = be.saveWithFullMetadata();
		TransitionLedger before = new TransitionLedger();
		before.blockEntity(LedgerReader.relative(info.nbt(), info.pos()));
		TransitionLedger after = new TransitionLedger();
		after.blockEntity(LedgerReader.relative(out, pos));
		return before.equals(after) ? null : String.join("; ", before.diff(after));
	}
}
