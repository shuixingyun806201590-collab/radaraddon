package com.yourname.radaraddon.quad;

import com.simibubi.create.content.contraptions.ContraptionType;
import com.yourname.radaraddon.bread.cannon.RadarAddonContraptionTypes;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.ArrayList;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.tuple.Pair;
import rbasamoyai.createbigcannons.cannon_control.ControlPitchContraption;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.CBCCannonContraptionTypes;
import rbasamoyai.createbigcannons.cannon_control.cannon_types.ICannonContraptionType;
import rbasamoyai.createbigcannons.cannon_control.contraption.AbstractMountedCannonContraption;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/** One CBC pitch/yaw pivot, with a separate local frame inventory for every captured cell. */
public final class MountedQuadContraption extends AbstractMountedCannonContraption {
    static final int MAX_FRAMES = 256;

    @Override public boolean assemble(Level level, BlockPos pos) {
        if (!(level instanceof ServerLevel) || !VsPhysics.isLiveLevel(level) || !level.hasChunkAt(pos)
                || !(level.getBlockState(pos).getBlock() instanceof QuadFrameBlock)) return false;
        // Validate the entire connected component before Create removes anything. Never force a chunk.
        var cells = new ArrayList<BlockPos>();
        var seen = new HashSet<BlockPos>();
        cells.add(pos.immutable());
        seen.add(pos.immutable());
        Direction[] faces = Direction.values();
        for (int i = 0; i < cells.size(); i++) {
            BlockPos cell = cells.get(i);
            if (!(ExistingBlockEntities.get(level, cell) instanceof QuadFrameEntity frame) || frame.isRemoved()) return false;
            for (Direction side : faces) {
                BlockPos next = cell.relative(side);
                if (!seen.add(next) || level.isOutsideBuildHeight(next)) continue;
                if (!level.hasChunkAt(next)) return false;
                if (!(level.getBlockState(next).getBlock() instanceof QuadFrameBlock)) continue;
                if (cells.size() >= MAX_FRAMES) return false;
                cells.add(next);
            }
        }

        anchor = pos.immutable();
        startPos = BlockPos.ZERO;
        initialOrientation = level.getBlockState(pos).getValue(QuadFrameBlock.FACING);
        bounds = new AABB(BlockPos.ZERO);
        double radius = 0;
        for (BlockPos cell : cells) {
            BlockPos local = cell.subtract(anchor);
            var state = level.getBlockState(cell);
            var tag = getBlockEntityNBT(level, cell);
            if (tag == null) return false;
            var snapshot = new QuadFrameEntity(local, state);
            snapshot.load(tag.copy());
            snapshot.setLevel(level);
            // addBlock registers movement actors and interactions. Never retain the world BE.
            addBlock(cell, Pair.of(new StructureBlockInfo(cell, state, tag), snapshot));
            presentBlockEntities.put(local, snapshot);
            radius = Math.max(radius, Math.sqrt(local.distSqr(BlockPos.ZERO)));
        }
        startMoving(level);
        bounds = new AABB(BlockPos.ZERO).inflate(radius + .5);
        return true;
    }

    // The ordinary CBC barrel box ignores side-by-side cells. Keep our rotation-safe Create box.
    @Override public void tick(Level level, PitchOrientedContraptionEntity entity) {}
    @Override public AABB createInitialLightingBounds() { return bounds; }
    @Override public float maximumDepression(ControlPitchContraption controller) { return 90; }
    @Override public float maximumElevation(ControlPitchContraption controller) { return 90; }
    @Override public float getWeightForStress() { return Math.max(1, blocks.size() * 1.5f); }
    @Override public Vec3 getInteractionVec(PitchOrientedContraptionEntity entity) {
        return entity.toGlobalVector(Vec3.atCenterOf(BlockPos.ZERO), 1);
    }
    @Override public ICannonContraptionType getCannonType() { return CBCCannonContraptionTypes.BIG_CANNON; }
    @Override public ContraptionType getType() { return RadarAddonContraptionTypes.MOUNTED_QUAD; }

    @Override public void onRedstoneUpdate(ServerLevel level, PitchOrientedContraptionEntity entity,
            boolean changed, int strength, ControlPitchContraption controller) {
        if (changed && strength > 0) fireShot(level, entity);
    }

    @Override public void fireShot(ServerLevel level, PitchOrientedContraptionEntity entity) {
        if (entity != null && entity.getContraption() == this) QuadSalvo.trigger(level, entity);
    }
}
