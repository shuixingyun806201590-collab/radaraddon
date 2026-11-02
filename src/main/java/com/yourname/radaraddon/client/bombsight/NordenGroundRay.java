package com.yourname.radaraddon.client.bombsight;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

/**
 * NB-1: the ground under the cross. Steps the world (not ship) blocks along the line of sight half a block at a time and stops
 * at the first chunk the client does not have: no chunk is loaded and the aircraft's own shipyard blocks are never hit (they are
 * not at these world coordinates). Returns the top face point of the first solid / fluid block. Client only; top-level class.
 */
@OnlyIn(Dist.CLIENT)
public final class NordenGroundRay {
    public static final double MAX_RANGE = 2400, STEP = 0.5;

    private NordenGroundRay() {}

    @Nullable
    public static Vec3 cast(Level level, Vec3 from, Vec3 dir) {
        Vec3 d = dir.normalize();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (double s = 2; s < MAX_RANGE; s += STEP) {
            double x = from.x + d.x * s, y = from.y + d.y * s, z = from.z + d.z * s;
            if (y < level.getMinBuildHeight()) return null;
            p.set(Math.floor(x), Math.floor(y), Math.floor(z));
            if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) return null;
            if (y >= level.getMaxBuildHeight()) continue;
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            boolean fluid = !st.getFluidState().isEmpty();
            if (!fluid && st.getCollisionShape(level, p).isEmpty()) continue;
            double top = p.getY() + (fluid ? st.getFluidState().getHeight(level, p) : st.getCollisionShape(level, p).max(net.minecraft.core.Direction.Axis.Y));
            // walk back along the ray to the top face
            double t = d.y < -1e-6 ? (top - from.y) / d.y : s;
            if (t < 0 || t > s + 1) t = s;
            return new Vec3(from.x + d.x * t, top, from.z + d.z * t);
        }
        return null;
    }
}
