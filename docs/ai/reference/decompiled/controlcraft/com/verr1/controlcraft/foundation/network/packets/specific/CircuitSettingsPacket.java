/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.networking.SimplePacketBase
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.Level
 *  net.minecraftforge.network.NetworkEvent$Context
 */
package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.links.integration.IoSettings;
import com.verr1.controlcraft.content.links.integration.WirelessIntegrationBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkEvent;

public class CircuitSettingsPacket
extends SimplePacketBase {
    private final Serializer<List<IoSettings>> SERIALIZERS = SerializeUtils.ofList(SerializeUtils.of(IoSettings::serialize, IoSettings::deserialize));
    final BlockPos pos;
    final List<IoSettings> settings;

    public CircuitSettingsPacket(BlockPos pos, List<IoSettings> settings) {
        this.pos = pos;
        this.settings = settings;
    }

    public CircuitSettingsPacket(FriendlyByteBuf buf) {
        this.pos = buf.m_130135_();
        this.settings = this.SERIALIZERS.deserialize(buf.m_130260_());
    }

    public void write(FriendlyByteBuf buffer) {
        buffer.m_130064_(this.pos);
        buffer.m_130079_(this.SERIALIZERS.serialize(this.settings));
    }

    public boolean handle(NetworkEvent.Context context) {
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) {
                return;
            }
            ServerLevel level = player.m_284548_();
            BlockEntityGetter.getLevelBlockEntityAt((Level)level, this.pos, WirelessIntegrationBlockEntity.class).ifPresent(be -> {
                be.setWithIoSettings(this.settings);
                ControlCraftServer.SERVER_EXECUTOR.executeLater(be::setFrequency, 10);
            });
        });
        return true;
    }
}

