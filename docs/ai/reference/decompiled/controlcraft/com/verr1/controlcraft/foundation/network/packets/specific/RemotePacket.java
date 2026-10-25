/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.api.delegate.IRemoteDevice;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class RemotePacket
extends SimplePacketBase {
    private final BlockPos pos;
    private final CompoundTag tag;

    public RemotePacket(BlockPos pos, CompoundTag tag) {
        this.tag = tag;
        this.pos = pos;
    }

    public RemotePacket(FriendlyByteBuf buf) {
        this.tag = buf.m_130260_();
        this.pos = buf.m_130135_();
    }

    public void write(FriendlyByteBuf friendlyByteBuf) {
        friendlyByteBuf.m_130079_(this.tag);
        friendlyByteBuf.m_130064_(this.pos);
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> Optional.ofNullable(context.getSender()).map(ServerPlayer::m_284548_).map(level -> level.m_7702_(this.pos)).filter(IRemoteDevice.class::isInstance).map(IRemoteDevice.class::cast).map(IRemoteDevice::panel).ifPresent(syncable -> syncable.receive(this.tag, context.getSender())));
        return true;
    }
}

