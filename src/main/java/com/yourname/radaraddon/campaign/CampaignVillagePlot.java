package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** One road cell, terrain column or clearance block per step; a missing chunk never advances the cursor. */
final class CampaignVillagePlot {
    final CampaignVillageTemplate template;
    final int cx, cz, quarter;
    final int[][] heights;
    private final int clear;
    private int phase, x, z, y = 1, min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
    private int floor = Integer.MAX_VALUE;
    boolean done;

    CampaignVillagePlot(CampaignVillageTemplate template, int cx, int cz, int quarter, int clear) {
        this.template = template; this.cx = cx; this.cz = cz; this.quarter = quarter;
        this.clear = clear; this.x = -clear; this.z = -clear;
        heights = new int[template.width][template.depth];
    }

    int floor() { return floor; }
    BlockPos at(int x, int dy, int z) { return CampaignVillages.world(cx, floor, cz, template, x, dy, z, quarter); }

    boolean step(CampaignVillageWorld world) {
        if (done) return true;
        BlockPos at = CampaignVillages.world(cx, phase == 2 ? floor : 0, cz, template, x, phase == 2 ? y : 0, z, quarter);
        if (phase == 0) {
            if (world.road(at.getX(), at.getZ())) return reject();
            if (++z >= template.depth + clear) { z = -clear; x++; }
            if (x >= template.width + clear) { phase = 1; x = -1; z = -1; }
            return true;
        }
        if (!world.ready(at.getX(), at.getZ(), at.getX(), at.getZ())) return false;
        if (phase == 1) {
            if (world.forbidden(at.getX(), at.getZ()) || world.protectedColumn(at.getX(), at.getZ())) return reject();
            int top = world.surface(at.getX(), at.getZ());
            BlockPos ground = new BlockPos(at.getX(), top - 1, at.getZ());
            BlockState state = world.state(ground);
            if (state == null) return false;
            if (!CampaignVillages.naturalGround(state) || !state.getFluidState().isEmpty() || world.blockEntity(ground)) return reject();
            min = Math.min(min, top); max = Math.max(max, top);
            if (x >= 0 && z >= 0 && x < template.width && z < template.depth) heights[x][z] = top;
            if (++z > template.depth) { z = -1; x++; }
            if (x > template.width) {
                floor = max - 1;
                if (!CampaignVillageLayout.suitable(min, max, floor, CampaignVillages.MAX_RISE)
                        || floor + template.height + 2 >= world.maxHeight()) return reject();
                phase = 2; x = -1; z = -1;
            }
            return true;
        }
        BlockState state = world.state(at);
        if (state == null) return false;
        if (!CampaignVillages.soft(state) || state.hasBlockEntity()) return reject();
        if (++y > template.clearance(x, z)) {
            y = 1;
            if (++z > template.depth) { z = -1; x++; }
            if (x > template.width) done = true;
        }
        return true;
    }

    private boolean reject() { floor = Integer.MAX_VALUE; done = true; return true; }
}
