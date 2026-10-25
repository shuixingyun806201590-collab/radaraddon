/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.api;

import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import net.minecraftforge.network.NetworkEvent;

public interface IPacketHandler {
    default public void handleClient(NetworkEvent.Context context, BlockBoundClientPacket packet) {
    }

    default public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
    }
}

