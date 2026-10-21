package com.yourname.radaraddon.ordnance;

import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 一级已组装时，用剥下来的 StructureBlockInfo 组二级，不走世界 BFS（会吞一级甲板）。
 * 必须顶层类。
 */
public class OrdinanceTelNestContraption extends BearingContraption {

	/** Turrets / gun mounts inside this level, found when it was assembled (the next level, OrdinanceTelNestOps.spawnInside). */
	public final List<OrdinanceTelNestHub> nests = new ArrayList<>();

	public OrdinanceTelNestContraption() {
	}

	public OrdinanceTelNestContraption(Direction facing) {
		super(false, facing);
	}

	public boolean ingest(Level world, BlockPos bearingWorld, Direction face,
			Map<BlockPos, StructureBlockInfo> parentLocalBlocks,
			@Nullable Map<BlockPos, BlockEntity> parentLocalBE, BlockPos parentAnchor) {
		if (world == null || bearingWorld == null || face == null || parentAnchor == null) {
			return false;
		}
		if (parentLocalBlocks == null || parentLocalBlocks.isEmpty()) {
			return false;
		}
		this.anchor = bearingWorld.relative(face);
		if (this.bounds == null) {
			this.bounds = new AABB(BlockPos.ZERO);
		}
		for (Map.Entry<BlockPos, StructureBlockInfo> e : parentLocalBlocks.entrySet()) {
			BlockPos parentLocal = e.getKey();
			StructureBlockInfo info = e.getValue();
			if (parentLocal == null || info == null || info.state() == null) {
				continue;
			}
			BlockPos worldPos = parentAnchor.offset(parentLocal);
			BlockEntity be = parentLocalBE == null ? null : parentLocalBE.get(parentLocal);
			addBlock(worldPos, Pair.of(new StructureBlockInfo(worldPos, info.state(), info.nbt()), be));
		}
		if (getBlocks() == null || getBlocks().isEmpty()) {
			return false;
		}
		startMoving(world);
		expandBoundsAroundAxis(face.getAxis());
		return true;
	}
}
