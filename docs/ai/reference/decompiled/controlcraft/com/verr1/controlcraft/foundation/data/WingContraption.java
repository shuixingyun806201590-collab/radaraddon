/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.contraptions.AssemblyException
 *  com.simibubi.create.content.contraptions.bearing.BearingContraption
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.Level
 */
package com.verr1.controlcraft.foundation.data;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.bearing.BearingContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

public class WingContraption
extends BearingContraption {
    public WingContraption(Direction facing) {
        super(false, facing);
    }

    public boolean assemble(Level world, BlockPos pos) throws AssemblyException {
        super.assemble(world, pos);
        return this.containOnlyWings();
    }

    private boolean containOnlyWings() {
        return true;
    }
}

