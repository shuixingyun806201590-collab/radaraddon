/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.blockEntity.SmartBlockEntity
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.api.delegate.ITerminalDevice;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

public class ExposedFieldSettingsPacket
extends SimplePacketBase {
    private final BlockPos pos;
    private final SlotType type;
    private final SlotDirection openTo;
    private final double min;
    private final double max;

    public ExposedFieldSettingsPacket(BlockPos pos, SlotType type, double min, double max, SlotDirection openTo) {
        this.pos = pos;
        this.type = type;
        this.min = min;
        this.max = max;
        this.openTo = openTo;
    }

    public ExposedFieldSettingsPacket(FriendlyByteBuf buffer) {
        this.pos = buffer.m_130135_();
        this.type = (SlotType)buffer.m_130066_(SlotType.class);
        this.min = buffer.readDouble();
        this.max = buffer.readDouble();
        this.openTo = (SlotDirection)buffer.m_130066_(SlotDirection.class);
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.m_130064_(this.pos);
        buffer.m_130068_((Enum)this.type);
        buffer.writeDouble(this.min);
        buffer.writeDouble(this.max);
        buffer.m_130068_((Enum)this.openTo);
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            BlockEntity be = context.getSender().m_9236_().getExistingBlockEntity(this.pos);
            if (be instanceof ITerminalDevice) {
                ITerminalDevice device = (ITerminalDevice)be;
                device.setExposedField(this.type, this.min, this.max, this.openTo);
            }
            if (be instanceof SmartBlockEntity) {
                be.m_6596_();
            }
        });
        return true;
    }
}

