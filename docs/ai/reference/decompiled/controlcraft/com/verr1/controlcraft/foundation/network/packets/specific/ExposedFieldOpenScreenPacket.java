/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.data.field.ExposedFieldMessage;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent;

public class ExposedFieldOpenScreenPacket
extends SimplePacketBase {
    private List<ExposedFieldMessage> availableFields = new ArrayList<ExposedFieldMessage>();
    private final BlockPos pos;
    private final int size;

    public ExposedFieldOpenScreenPacket(List<ExposedFieldMessage> availableFields, BlockPos pos) {
        this.availableFields = availableFields;
        this.size = availableFields.size();
        this.pos = pos;
    }

    public ExposedFieldOpenScreenPacket(FriendlyByteBuf buffer) {
        this.size = buffer.readInt();
        for (int i = 0; i < this.size; ++i) {
            this.availableFields.add(new ExposedFieldMessage((SlotType)buffer.m_130066_(SlotType.class), buffer.readDouble(), buffer.readDouble(), (SlotDirection)buffer.m_130066_(SlotDirection.class)));
        }
        this.pos = buffer.m_130135_();
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.writeInt(this.size);
        for (ExposedFieldMessage field : this.availableFields) {
            buffer.m_130068_((Enum)field.type());
            buffer.writeDouble(field.min());
            buffer.writeDouble(field.max());
            buffer.m_130068_((Enum)field.openTo());
        }
        buffer.m_130064_(this.pos);
    }

    @OnlyIn(value=Dist.CLIENT)
    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {});
        return true;
    }
}

