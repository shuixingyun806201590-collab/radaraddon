/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific.tweak;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.compact.tweak.TweakControllerServerRecorder;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class TweakControllerFullAxisPacket
extends SimplePacketBase {
    private final float[] fullAxis;

    public TweakControllerFullAxisPacket(float[] fullAxis) {
        this.fullAxis = fullAxis;
    }

    public TweakControllerFullAxisPacket(FriendlyByteBuf buf) {
        this.fullAxis = new float[buf.readInt()];
        for (int i = 0; i < this.fullAxis.length; ++i) {
            this.fullAxis[i] = buf.readFloat();
        }
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeInt(this.fullAxis.length);
        for (float f : this.fullAxis) {
            buf.writeFloat(f);
        }
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender == null) {
                return;
            }
            UUID uuid = sender.m_20148_();
            ArrayList<Double> doubleValues = new ArrayList<Double>();
            for (float fullAxi : this.fullAxis) {
                doubleValues.add(Double.valueOf(fullAxi));
            }
            TweakControllerServerRecorder.receiveAxis(uuid, doubleValues);
        });
        return true;
    }
}

