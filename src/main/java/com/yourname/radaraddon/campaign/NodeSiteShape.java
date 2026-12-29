package com.yourname.radaraddon.campaign;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Final palette states indexed by plane, then Z/X. All references are immutable states,
 * never a loaded level. Cells above the plinth have a stable bottom-up save order.
 */
final class NodeSiteShape {
    private static final NodeSiteShape[] CACHE = new NodeSiteShape[NodeDesign.COUNT];
    static NodeSiteShape get(int type) {
        if (CACHE[type] == null) CACHE[type] = new NodeSiteShape(type);
        return CACHE[type];
    }

    final int radius, width, plane, height;
    final BlockState[] states;
    final int[] columns, body, cores, sample;

    private NodeSiteShape(int type) {
        radius = NodeDesign.radius(type);
        height = NodeDesign.height(type);
        width = radius * 2 + 1;
        plane = width * width;
        states = new BlockState[plane * (height + 2)];
        NodeDesign.visit(type, (x,y,z,state) -> states[(y + 1) * plane + (z + radius) * width + x + radius] = state);
        var pads = new IntArrayList();
        var above = new IntArrayList();
        var vital = new IntArrayList();
        for (int col = 0; col < plane; col++) {
            if (!NodeDesign.onPad(x(col), z(col))) continue;
            if (states[col] == null || states[col + plane] == null)
                throw new IllegalStateException("Incomplete node plinth " + type);
            pads.add(col);
        }
        for (int i = plane * 2; i < states.length; i++) {
            if (states[i] == null || states[i].isAir()) continue;
            // The earth berm projects two grass blocks beyond the clipped corners.
            // Include these columns in the survey and support them on the slope too.
            int col = i % plane;
            if (states[col] == null) {
                states[col] = states[col + plane] = net.minecraft.world.level.block.Blocks.ANDESITE.defaultBlockState();
                pads.add(col);
            }
            above.add(i);
            if (NodeDesign.core(type, x(i), y(i), z(i))) vital.add(i);
        }
        columns = pads.toIntArray();
        body = above.toIntArray();
        cores = vital.toIntArray();
        // Stratify over the complete height-ordered model. Do not let pavement dominate damage.
        sample = new int[Math.min(128, body.length)];
        for (int i = 0; i < sample.length; i++) sample[i] = body[(2 * i + 1) * body.length / (2 * sample.length)];
    }

    int x(int key) { return key % width - radius; }
    int z(int key) { return key % plane / width - radius; }
    int y(int key) { return key / plane - 1; }
    BlockState at(int column, int y) {
        return y < -1 || y > height ? null : states[(y + 1) * plane + column];
    }
}
