package com.yourname.radaraddon.aam;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** A single carried mount. Resolve by live entity and anchor, never by the local cell in the world. */
public interface MountedShiftTarget {
    BlockState shiftState();
    int shiftPacked();
    void applyShift(int packed);

    static MountedShiftTarget find(Level level, BlockPos anchor, int id) {
        if (level == null || id == 0 || !(level.getEntity(id) instanceof AbstractContraptionEntity e)
                || !e.isAlive() || !(e.getContraption() instanceof MountedShiftTarget target)
                || !anchor.equals(e.getContraption().anchor)) return null;
        return target;
    }
}
