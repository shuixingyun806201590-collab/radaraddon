package com.yourname.radaraddon.cannon.giant;

import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/** ROT-2b: a formed gun's block-entity data put down by a Create contraption (offsets turn with the blocks). Top-level class. */
public final class GiantMoved {
    private GiantMoved() {}

    /** Not mirrored, and turned (if at all) only about Y. */
    static boolean turnsAboutY(StructureTransform t) {
        boolean mirrored = t.mirror != null && t.mirror != Mirror.NONE;
        boolean turned = t.rotation != null && t.rotation != Rotation.NONE;
        return !mirrored && (!turned || t.rotationAxis == Direction.Axis.Y);
    }

    /** An offset between two blocks of the contraption, turned as the contraption put them down. */
    static BlockPos turn(StructureTransform t, BlockPos offset) {
        return t.applyWithoutOffset(offset).subtract(t.applyWithoutOffset(BlockPos.ZERO));
    }
}
