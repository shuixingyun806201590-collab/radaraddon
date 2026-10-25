/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.foundation.api.delegate.ITerminalDevice;
import com.verr1.controlcraft.foundation.data.field.ExposedFieldMessage;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent;

public class ExposedFieldSyncClientPacket
extends SimplePacketBase {
    private List<ExposedFieldMessage> messages = new ArrayList<ExposedFieldMessage>();
    private final BlockPos pos;
    private final int size;

    public ExposedFieldSyncClientPacket(List<ExposedFieldMessage> messages, BlockPos pos) {
        this.messages = messages;
        this.size = messages.size();
        this.pos = pos;
    }

    public ExposedFieldSyncClientPacket(FriendlyByteBuf buffer) {
        this.size = buffer.readInt();
        for (int i = 0; i < this.size; ++i) {
            this.messages.add(new ExposedFieldMessage((SlotType)buffer.m_130066_(SlotType.class), buffer.readDouble(), buffer.readDouble(), (SlotDirection)buffer.m_130066_(SlotDirection.class)));
        }
        this.pos = buffer.m_130135_();
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeInt(this.size);
        for (ExposedFieldMessage field : this.messages) {
            buffer.m_130068_((Enum)field.type());
            buffer.writeDouble(field.min());
            buffer.writeDouble(field.max());
            buffer.m_130068_((Enum)field.openTo());
        }
        buffer.m_130064_(this.pos);
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            LocalPlayer player = Minecraft.m_91087_().f_91074_;
            if (player == null) {
                return;
            }
            Level world = player.m_9236_();
            if (!world.m_46749_(this.pos)) {
                return;
            }
            BlockEntity be = world.getExistingBlockEntity(this.pos);
            if (!(be instanceof ITerminalDevice)) {
                return;
            }
            ITerminalDevice device = (ITerminalDevice)be;
            for (int i = 0; i < Math.min(device.fields().size(), this.messages.size()); ++i) {
                device.fields().get((int)i).directionOptional = this.messages.get(i).openTo();
                device.fields().get((int)i).min_max = Couple.create((Object)this.messages.get(i).min(), (Object)this.messages.get(i).max());
            }
        });
        return true;
    }
}

