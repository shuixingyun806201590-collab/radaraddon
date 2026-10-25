/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.foundation.cimulink.game.debug;

import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import net.minecraft.core.BlockPos;

public class Debug {
    public static boolean TEST_ENVIRONMENT = false;

    public static WorldBlockPos MapToDebug(int id) {
        return new WorldBlockPos("debug_level", BlockPos.m_122022_((long)id));
    }

    public static long toID(BlockLinkPort port) {
        return port.pos().pos().m_121878_();
    }
}

