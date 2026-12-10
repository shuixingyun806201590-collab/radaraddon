package com.yourname.radaraddon.campaign;

import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The existing porch/cardinal route, one bounded cross-section per step; a whole route is never scanned in one far tick. */
final class CampaignVillagePath {
    private final Map<BlockPos, BlockState> out;
    private final Set<BlockPos> paths;
    private final int[] forward;
    private final int tx, tz, roadY, halfWidth, total;
    private final boolean followOwned;
    private final CampaignClusterPlan layout;
    private final CampaignVillageSite site;
    private int x, z, y, step = 1;
    int result;
    boolean done;

    CampaignVillagePath(Map<BlockPos, BlockState> out, Set<BlockPos> paths, BlockPos door, int quarter,
                        int tx, int roadY, int tz, boolean followOwned, int halfWidth,
                        CampaignClusterPlan layout, CampaignVillageSite site) {
        this.out = out; this.paths = paths; this.forward = CampaignVillageLayout.rotate(0, -1, quarter);
        this.tx = tx; this.tz = tz; this.roadY = roadY; this.followOwned = followOwned;
        this.halfWidth = halfWidth; this.layout = layout; this.site = site;
        x = door.getX(); z = door.getZ(); y = door.getY();
        total = Math.abs(tx - x) + Math.abs(tz - z);
        if (total > 128) finish(0);
    }

    boolean step(CampaignVillageWorld world) {
        if (done) return true;
        if (step > total + 4) return finish(0);
        int nextX = x, nextZ = z;
        if (step <= 2) { nextX += forward[0]; nextZ += forward[1]; }
        else if (x != tx) nextX += Integer.signum(tx - x);
        else if (z != tz) nextZ += Integer.signum(tz - z);
        else return finish(1);
        int dx = nextX - x, dz = nextZ - z;
        int wx = dx == 0 ? halfWidth : 0, wz = dx == 0 ? 0 : halfWidth;
        if (!world.ready(nextX - wx, nextZ - wz, nextX + wx, nextZ + wz)) return false;
        if (world.road(nextX, nextZ)) {
            if (world.builtRoad(nextX, nextZ) != CampaignRoadQuery.ROAD) return finish(-2);
            return finish(roadY != Integer.MIN_VALUE && Math.abs((roadY - 1) - y) <= 1
                    && Math.abs(world.surface(nextX, nextZ) - roadY) <= 1 ? 1 : 0);
        }
        int existingY = world.surface(nextX, nextZ) - 1;
        BlockPos existing = new BlockPos(nextX, existingY, nextZ);
        BlockState owned = world.ownedPath(existing);
        if (!followOwned && owned != null && owned.equals(world.state(existing)))
            return finish(Math.abs(existingY - y) <= 1 ? (layout != null ? 2 : 1) : 0);
        int ground = existingY;
        if (layout != null) for (int width = -halfWidth; width <= halfWidth; width++) {
            int px = nextX + (dx == 0 ? width : 0), pz = nextZ + (dx == 0 ? 0 : width);
            if (!world.road(px, pz)) ground = Math.max(ground, world.surface(px, pz) - 1);
        }
        int next = Math.max(ground, y - 1);
        if (next > y + 1 || next - ground > CampaignVillages.MAX_RISE) return finish(0);
        BlockState path = Blocks.COBBLESTONE.defaultBlockState();
        if (next != y) {
            Direction face = Direction.getNearest(next > y ? dx : -dx, 0, next > y ? dz : -dz);
            path = Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, face);
        }
        for (int width = -halfWidth; width <= halfWidth; width++) {
            int px = nextX + (dx == 0 ? width : 0), pz = nextZ + (dx == 0 ? 0 : width);
            if (world.road(px, pz)) continue;
            if (world.forbidden(px, pz) || layout != null && CampaignVillages.reserved(layout, site, px, pz)) return finish(0);
            int gy = world.surface(px, pz) - 1;
            if (next - gy > CampaignVillages.MAX_RISE || gy > next) return finish(0);
            if (followOwned) for (int h = next - CampaignVillages.MAX_RISE; h <= next + CampaignVillages.MAX_RISE; h++) {
                BlockPos p = new BlockPos(px, h, pz); BlockState prior = world.ownedPath(p);
                if (prior != null && !prior.equals(world.state(p))) return finish(0);
            }
            for (int h = 1; h <= 3; h++) {
                BlockState state = world.state(new BlockPos(px, next + h, pz));
                if (state == null) return false;
                if (!CampaignVillages.soft(state)) return finish(0);
            }
            for (int fy = gy; fy <= next; fy++) {
                BlockPos p = new BlockPos(px, fy, pz); BlockState state = world.state(p);
                if (state == null) return false;
                if ((followOwned || layout != null) && state.equals(world.ownedPath(p))) continue;
                if (!world.replaceable(p, state)) return finish(0);
                out.putIfAbsent(p, fy == next ? path : Blocks.COBBLESTONE.defaultBlockState()); paths.add(p);
            }
        }
        x = nextX; z = nextZ; y = next; step++;
        return true;
    }

    private boolean finish(int result) { this.result = result; done = true; return true; }
}
