package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ContraptionType;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import com.simibubi.create.foundation.utility.BlockFace;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 强力胶转台结构：禁止 Create 同轴陀螺子结构，改走 {@link OrdinanceTelNestOps}。
 */
public class OrdinanceTelContraption extends BearingContraption {

	public final List<OrdinanceTelNestHub> nests = new ArrayList<>();
	public final Set<BlockPos> skipWorld = new HashSet<>();
	public final List<AbstractContraptionEntity> keptNests = new ArrayList<>();
	public BlockPos primaryPos;

	public OrdinanceTelContraption() {
	}

	public OrdinanceTelContraption(Direction facing) {
		super(false, facing);
	}

	@Override
	public ContraptionType getType() {
		return RadarAddonContraptionTypes.ORDINANCE_TEL;
	}

	@Override
	public CompoundTag writeNBT(boolean spawnPacket) {
		CompoundTag tag = super.writeNBT(spawnPacket);
		if (this.primaryPos != null) {
			tag.putLong("TelPrimary", this.primaryPos.asLong());
		}
		return tag;
	}

	@Override
	public void readNBT(Level world, CompoundTag nbt, boolean spawnData) {
		super.readNBT(world, nbt, spawnData);
		if (nbt != null && nbt.contains("TelPrimary")) {
			this.primaryPos = BlockPos.of(nbt.getLong("TelPrimary"));
		}
		// structures saved before rebuildBounds kept the axis expansion carry a tight box: widen it again on load
		expandAroundAxis();
	}

	/**
	 * Create's collider, click raytrace and entity search are keyed on the entity box, which never turns with the
	 * structure, so a bearing contraption's box must be symmetric around its axis (BearingContraption.assemble does
	 * this). A tight box around the remaining blocks loses that once the turret leaves angle 0.
	 */
	private void expandAroundAxis() {
		Direction f = getFacing();
		if (f != null && this.blocks != null && !this.blocks.isEmpty() && this.bounds != null) {
			expandBoundsAroundAxis(f.getAxis());
		}
	}

	@Override
	public boolean canBeStabilized(Direction facing, BlockPos localPos) {
		return false;
	}

	@Override
	protected boolean isAnchoringBlockAt(BlockPos pos) {
		if (pos != null && this.skipWorld.contains(pos)) {
			return true;
		}
		return super.isAnchoringBlockAt(pos);
	}

	@Override
	public void addBlock(BlockPos pos, Pair<StructureBlockInfo, BlockEntity> capture) {
		if (pos != null && this.skipWorld.contains(pos)) {
			return;
		}
		super.addBlock(pos, capture);
	}

	public void rememberNest(UUID id, BlockPos localHub, Direction face) {
		if (id == null || localHub == null || face == null) {
			return;
		}
		this.stabilizedSubContraptions.put(id, new BlockFace(localHub, face));
	}

	@Nullable
	public BlockPos nestHubOf(UUID id) {
		if (id == null) {
			return null;
		}
		BlockFace face = this.stabilizedSubContraptions.get(id);
		return face == null ? null : face.getPos();
	}

	public void rebuildBounds() {
		AABB box = new AABB(BlockPos.ZERO);
		if (this.blocks != null) {
			for (BlockPos local : this.blocks.keySet()) {
				if (local != null) {
					box = box.minmax(new AABB(local.getX(), local.getY(), local.getZ(),
							local.getX() + 1, local.getY() + 1, local.getZ() + 1));
				}
			}
		}
		this.bounds = box.inflate(1.0);
		expandAroundAxis();
	}
}
