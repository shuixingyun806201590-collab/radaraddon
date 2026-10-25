/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.AllShapes$Builder
 *  com.simibubi.create.foundation.utility.VoxelShaper
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.phys.shapes.VoxelShape
 */
package com.verr1.controlcraft.registry;

import com.simibubi.create.AllShapes;
import com.simibubi.create.foundation.utility.VoxelShaper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.VoxelShape;

public class ControlCraftShapes {
    public static final VoxelShape HALF_BOX_SHAPE = ControlCraftShapes.cuboid(0.0, 0.0, 0.0, 16.0, 8.0, 16.0);
    public static final VoxelShape CENTRAL_UNIT_SHAPE = ControlCraftShapes.cuboid(7.0, 7.0, 7.0, 9.0, 9.0, 9.0);
    public static final VoxelShape SMALL_ROD_SHAPE = ControlCraftShapes.cuboid(2.0, 0.0, 2.0, 14.0, 10.0, 14.0);
    public static final VoxelShape SCOPE_SHAPE = ControlCraftShapes.cuboid(1.0, 1.0, 1.0, 15.0, 13.0, 16.0);
    public static final VoxelShape FLAT_BASE_SHAPE = ControlCraftShapes.cuboid(0.0, 0.0, 0.0, 16.0, 4.0, 16.0);
    public static final VoxelShaper HALF_BOX_BASE = ControlCraftShapes.shape(HALF_BOX_SHAPE).forDirectional();
    public static final VoxelShaper DIRECTIONAL_ROD = ControlCraftShapes.shape(SMALL_ROD_SHAPE).forDirectional();
    public static final VoxelShaper SCOPE_SHAPE_FACE = ControlCraftShapes.shape(SCOPE_SHAPE).forDirectional();
    public static final VoxelShaper FLAT_BASE = ControlCraftShapes.shape(FLAT_BASE_SHAPE).forDirectional();

    private static VoxelShape cuboid(double x1, double y1, double z1, double x2, double y2, double z2) {
        return Block.m_49796_((double)x1, (double)y1, (double)z1, (double)x2, (double)y2, (double)z2);
    }

    private static AllShapes.Builder shape(VoxelShape shape) {
        return new AllShapes.Builder(shape);
    }
}

