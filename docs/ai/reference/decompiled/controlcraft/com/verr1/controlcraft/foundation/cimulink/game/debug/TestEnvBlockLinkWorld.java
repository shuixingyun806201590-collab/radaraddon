/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.foundation.cimulink.game.debug;

import com.verr1.controlcraft.foundation.cimulink.game.debug.Debug;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;

public class TestEnvBlockLinkWorld {
    private static final HashMap<BlockPos, BlockLinkPort> ALL_PORTS = new HashMap();
    private static AtomicInteger count = new AtomicInteger(0);

    public static Optional<BlockLinkPort> get(WorldBlockPos pos) {
        return Optional.ofNullable(ALL_PORTS.get(pos.pos()));
    }

    public static void add(BlockLinkPort ... ports) {
        Arrays.stream(ports).forEach(port -> {
            port.setWorldBlockPos(Debug.MapToDebug(count.getAndIncrement()));
            ALL_PORTS.put(port.pos().pos(), (BlockLinkPort)port);
        });
    }
}

