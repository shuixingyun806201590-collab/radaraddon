/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.items.CircuitCompilerItem;
import com.verr1.controlcraft.content.items.LuaCompilerItem;
import com.verr1.controlcraft.foundation.network.packets.specific.CodeUploadPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent;

public class CodeUploadRequestPacket
extends SimplePacketBase {
    private final String name;
    private final Type type;

    public CodeUploadRequestPacket(String name, Type type) {
        this.name = name;
        this.type = type;
    }

    public CodeUploadRequestPacket(FriendlyByteBuf buf) {
        this.name = buf.m_130277_();
        this.type = (Type)buf.m_130066_(Type.class);
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.m_130070_(this.name);
        buffer.m_130068_((Enum)this.type);
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            try {
                CompoundTag tag = this.type == Type.CIRCUIT ? CircuitCompilerItem.loadTag(this.name) : LuaCompilerItem.loadTag(this.name);
                CodeUploadPacket cup = new CodeUploadPacket(this.type, tag, this.name);
                ControlCraftPackets.getChannel().sendToServer((Object)cup);
            }
            catch (Exception e) {
                MinecraftUtils.sendClientMessage(e.getMessage());
            }
        });
        return true;
    }

    public static enum Type {
        CIRCUIT,
        LUACUIT;

    }
}

