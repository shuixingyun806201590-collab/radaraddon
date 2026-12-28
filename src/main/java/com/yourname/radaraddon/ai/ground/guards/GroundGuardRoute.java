package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.GroundModel;
import com.yourname.radaraddon.ai.ground.tac.GroundPlatoonNet;
import com.yourname.radaraddon.ai.ground.tac.GroundTacRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** Short direct legs only. The long-range navigator retains responsibility for detours. */
final class GroundGuardRoute {
    private GroundGuardRoute() {}

    static boolean clear(GroundGuardState s, GroundModel model, Vec3 end, double limit) {
        Vec3 from = s.center;
        Vec3 delta = flat(end.subtract(from));
        double length = Math.min(limit, delta.length());
        if (length < .1 || length > 55) return false;
        Vec3 axis = delta.normalize();
        double half = model.width * .4;
        Vec3 right = new Vec3(-axis.z, 0, axis.x);
        length += model.length * .5;
        int steps = (int)Math.ceil(length);
        double[] window = new double[5];
        double[] prev = new double[3];
        var probe = new BlockPos.MutableBlockPos();
        int gap = model == GroundModel.T72 ? 3 : model == GroundModel.N1000 ? 8 : 0;
        double initial = 0;
        for (int k = 0; k <= steps; k++) {
            double d = length * k / steps;
            for (int j = 0; j < 3; j++) {
                double across = (j - 1) * half;
                double x = from.x + axis.x * d + right.x * across;
                double z = from.z + axis.z * d + right.z * across;
                double y = s.terrain.ground(x, z);
                if (!Double.isFinite(y)) return false;
                var chunk = s.level.getChunkSource().getChunkNow((int)Math.floor(x) >> 4, (int)Math.floor(z) >> 4);
                var pos = BlockPos.containing(x, y, z);
                if (chunk == null || !s.level.getWorldBorder().isWithinBounds(pos)
                        || !chunk.getFluidState(pos).isEmpty() || !chunk.getFluidState(pos.below()).isEmpty()) return false;
                // Match the tracked navigation map even when the first sample
                // is already over a dry slot. Keep sight and projectile rays raw.
                if (gap > 0 && (k == 0 || y < prev[j])) y = com.yourname.radaraddon.ai.ground.GroundTerrainLevel.bridgeHeight(
                        s.level, probe, pos.getX(), pos.getZ(), pos.getY()-1, gap) + 1.0;
                if (k != 0 && Math.abs(y - prev[j]) > Math.min(1.05, model.maxStepBlocks + .05)) return false;
                prev[j] = y;
            }
            if (k == 0) initial = prev[1];
            if (k >= window.length && Math.abs(prev[1] - window[k % window.length]) > 1 + window.length * Math.min(.4, model.tanClimb())) return false;
            window[k % window.length] = prev[1];
            if (Math.abs(prev[0] - prev[2]) > 1 + .32 * half
                    || Math.abs(prev[1] - initial) > 1 + d * Math.min(.4, model.tanClimb())) return false;
        }
        return true;
    }

    static Vec3 flat(Vec3 v) { return new Vec3(v.x, 0, v.z); }

    static boolean spaced(Vec3 end, Vec3 from, GroundPlatoonNet net, int slot, GroundTacRules rules, double width) {
        if (net == null) return true;
        for (int j = 0; j < net.members; j++) {
            if (slot == j) continue;
            double dx = net.memberX[j] - from.x, dz = net.memberZ[j] - from.z;
            double start = Math.hypot(dx, dz);
            double vx = end.x - from.x, vz = end.z - from.z;
            double closest = Math.max(0, Math.min(1, (dx*vx + dz*vz) / Math.max(.01, vx*vx + vz*vz)));
            if (Math.hypot(dx - closest*vx, dz - closest*vz) + .01 < Math.min(start, Math.max(width, rules.moveMateClear))
                    || Math.hypot(net.memberX[j] - end.x, net.memberZ[j] - end.z) < Math.max(width, rules.mateSpacing)
                    || Math.hypot(net.spotX[j] - end.x, net.spotZ[j] - end.z) < Math.max(width, rules.mateSpacing)) return false;
        }
        return true;
    }
}
