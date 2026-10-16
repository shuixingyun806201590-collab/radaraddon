package com.yourname.radaraddon.fleet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** One mounted geometry contract shared by server observation and client seeker camera. */
public final class Kh38Mount {
    public static final double CENTER_Y=.375, HALF_LENGTH=2.1;
    public static final float MODEL_Z_ROTATION=180;
    private Kh38Mount() {}
    public static Vec3 seekerOrigin(BlockPos rack, Direction facing) {
        return new Vec3(rack.getX()+.5+facing.getStepX()*(HALF_LENGTH+.03),
                rack.getY()+CENTER_Y,rack.getZ()+.5+facing.getStepZ()*(HALF_LENGTH+.03));
    }
}
