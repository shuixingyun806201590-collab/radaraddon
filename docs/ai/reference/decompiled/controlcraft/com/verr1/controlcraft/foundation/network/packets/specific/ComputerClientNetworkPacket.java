/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.EndTag
 *  net.minecraft.nbt.Tag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.Level
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.links.computer.lua.LuaNbtSerializer;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.EndTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent;

public class ComputerClientNetworkPacket
extends SimplePacketBase {
    private static final int MAX_SINGLE_PAYLOAD_BYTES = 1024;
    private final BlockPos position;
    private final String slot;
    private final CompoundTag payload;

    public ComputerClientNetworkPacket(BlockPos position, String slot, Object value) {
        this.position = position;
        this.slot = slot;
        this.payload = new CompoundTag();
        Tag valueTag = LuaNbtSerializer.serialize(value);
        if (valueTag == null || valueTag instanceof EndTag) {
            this.payload.m_128379_("_nil", true);
        } else {
            this.payload.m_128365_("v", valueTag);
        }
    }

    public ComputerClientNetworkPacket(FriendlyByteBuf buf) {
        this.position = buf.m_130135_();
        this.slot = buf.m_130277_();
        CompoundTag nbt = buf.m_130260_();
        this.payload = nbt == null ? new CompoundTag() : nbt;
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.m_130064_(this.position);
        buffer.m_130070_(this.slot);
        buffer.m_130079_(this.payload);
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender == null) {
                return;
            }
            int incomingBytes = this.payload.m_263179_() + this.slot.length() * 2;
            if (incomingBytes > 1024) {
                return;
            }
            BlockEntityGetter.getLevelBlockEntityAt((Level)sender.m_284548_(), this.position, ComputerBlockEntity.class).ifPresent(be -> {
                if (this.payload.m_128471_("_nil")) {
                    be.getNetworkHandler().set(this.slot, null);
                    return;
                }
                Tag valueTag = this.payload.m_128423_("v");
                if (valueTag == null) {
                    return;
                }
                Object value = LuaNbtSerializer.deserialize(valueTag);
                be.getNetworkHandler().set(this.slot, value);
            });
        });
        return true;
    }
}

