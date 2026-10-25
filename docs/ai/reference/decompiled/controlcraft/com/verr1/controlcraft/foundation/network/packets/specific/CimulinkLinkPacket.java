/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.network.chat.Component
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.cimulink.game.port.BlockLinkPort;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;

public class CimulinkLinkPacket
extends SimplePacketBase {
    private final BlockPort inputPort;
    private final BlockPort outputPort;

    public CimulinkLinkPacket(BlockPort inputPort, BlockPort outputPort) {
        this.inputPort = inputPort;
        this.outputPort = outputPort;
    }

    public CimulinkLinkPacket(FriendlyByteBuf buffer) {
        this.inputPort = new BlockPort(new WorldBlockPos(buffer.m_130277_(), buffer.m_130135_()), buffer.m_130277_());
        this.outputPort = new BlockPort(new WorldBlockPos(buffer.m_130277_(), buffer.m_130135_()), buffer.m_130277_());
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.m_130070_(this.inputPort.pos().dimensionID());
        buffer.m_130064_(this.inputPort.pos().pos());
        buffer.m_130070_(this.inputPort.portName());
        buffer.m_130070_(this.outputPort.pos().dimensionID());
        buffer.m_130064_(this.outputPort.pos().pos());
        buffer.m_130070_(this.outputPort.portName());
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            try {
                BlockLinkPort.of(this.outputPort.pos()).ifPresent(blp -> blp.connectTo(this.outputPort.portName(), this.inputPort.pos(), this.inputPort.portName()));
            }
            catch (IllegalArgumentException e) {
                if (context.getSender() == null) {
                    return;
                }
                context.getSender().m_213846_((Component)Component.m_237113_((String)e.getMessage()));
            }
        });
        return true;
    }
}

