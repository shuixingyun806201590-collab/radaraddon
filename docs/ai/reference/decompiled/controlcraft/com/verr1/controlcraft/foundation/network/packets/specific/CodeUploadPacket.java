/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.items.CircuitCompilerItem;
import com.verr1.controlcraft.content.items.LuaCompilerItem;
import com.verr1.controlcraft.foundation.network.packets.specific.CodeUploadRequestPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class CodeUploadPacket
extends SimplePacketBase {
    private final String name;
    private final CodeUploadRequestPacket.Type type;
    private final CompoundTag tag;

    public CodeUploadPacket(CodeUploadRequestPacket.Type type, CompoundTag tag, String name) {
        this.type = type;
        this.tag = tag;
        this.name = name;
    }

    public CodeUploadPacket(FriendlyByteBuf buf) {
        this.type = (CodeUploadRequestPacket.Type)buf.m_130066_(CodeUploadRequestPacket.Type.class);
        this.tag = buf.m_130260_();
        this.name = buf.m_130277_();
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.m_130068_((Enum)this.type);
        buffer.m_130079_(this.tag);
        buffer.m_130070_(this.name);
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            if (this.type == CodeUploadRequestPacket.Type.CIRCUIT) {
                CircuitCompilerItem.saveTag(this.tag, this.name, player.m_7755_().getString());
            }
            if (this.type == CodeUploadRequestPacket.Type.LUACUIT) {
                LuaCompilerItem.saveTag(this.tag, this.name, player.m_7755_().getString());
            }
        });
        return true;
    }
}

