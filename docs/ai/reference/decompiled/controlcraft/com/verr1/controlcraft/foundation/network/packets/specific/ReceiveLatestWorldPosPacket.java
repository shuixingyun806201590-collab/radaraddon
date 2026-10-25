/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.world.phys.Vec3
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.managers.ClientCameraManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

public class ReceiveLatestWorldPosPacket
extends SimplePacketBase {
    private final Vec3 latestWorldPos;

    public ReceiveLatestWorldPosPacket(Vec3 latestWorldPos) {
        this.latestWorldPos = latestWorldPos;
    }

    public ReceiveLatestWorldPosPacket(FriendlyByteBuf buf) {
        this.latestWorldPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public void write(FriendlyByteBuf friendlyByteBuf) {
        friendlyByteBuf.writeDouble(this.latestWorldPos.f_82479_);
        friendlyByteBuf.writeDouble(this.latestWorldPos.f_82480_);
        friendlyByteBuf.writeDouble(this.latestWorldPos.f_82481_);
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> ClientCameraManager.setQueryPos(this.latestWorldPos));
        return true;
    }
}

