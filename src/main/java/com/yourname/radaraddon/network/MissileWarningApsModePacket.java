package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import com.yourname.radaraddon.aps.ApsMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class MissileWarningApsModePacket {
    public final BlockPos pos;
    public final int modeOrdinal;
    /** 复用本包 byte：8=近防炮不打敌舰，9=打非本队 TAOV AI 舰体。 */
    public static final int CIWS_VS_OFF = 8;
    public static final int CIWS_VS_ON = 9;

    public MissileWarningApsModePacket(BlockPos pos, int modeOrdinal) {
        this.pos = pos;
        this.modeOrdinal = modeOrdinal;
    }

    public static void encode(MissileWarningApsModePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeByte(p.modeOrdinal);
    }

    public static MissileWarningApsModePacket decode(FriendlyByteBuf buf) {
        return new MissileWarningApsModePacket(buf.readBlockPos(), buf.readByte());
    }

    public static void handle(MissileWarningApsModePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null) return;
            if (!NetworkGuards.allowSensorC2S(sp, pkt.pos)) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(sp, pkt.pos);
            if (be instanceof MissileWarningBlockEntity maw) {
                if (pkt.modeOrdinal == CIWS_VS_OFF || pkt.modeOrdinal == CIWS_VS_ON) {
                    maw.setEngageHostileVs(pkt.modeOrdinal == CIWS_VS_ON);
                    return;
                }
                maw.setApsMode(ApsMode.fromOrdinal(pkt.modeOrdinal));
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
