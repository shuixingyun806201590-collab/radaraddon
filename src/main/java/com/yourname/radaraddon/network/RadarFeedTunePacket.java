package com.yourname.radaraddon.network;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.radar.RadarFeedOps;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 馈源调频 / 方向图宽度。C2S，协议末尾追加。 */
public class RadarFeedTunePacket {

    public final BlockPos pos;
    public final int entityId;
    public final BlockPos localPos;
    public final float ghz;
    public final float hpbw;

    public RadarFeedTunePacket(BlockPos pos, int entityId, BlockPos localPos, float ghz, float hpbw) {
        this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
        this.entityId = entityId;
        this.localPos = localPos == null ? BlockPos.ZERO : localPos.immutable();
        this.ghz = ghz;
        this.hpbw = hpbw;
    }

    public static void encode(RadarFeedTunePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeVarInt(pkt.entityId);
        buf.writeBlockPos(pkt.localPos);
        buf.writeFloat(pkt.ghz);
        buf.writeFloat(pkt.hpbw);
    }

    public static RadarFeedTunePacket decode(FriendlyByteBuf buf) {
        return new RadarFeedTunePacket(
                buf.readBlockPos(),
                buf.readVarInt(),
                buf.readBlockPos(),
                buf.readFloat(),
                buf.readFloat());
    }

    public static void handle(RadarFeedTunePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null || !(sender.level() instanceof ServerLevel sl)) {
                return;
            }
            if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
                return;
            }
            float ghz = RadarFeedOps.clampGhz(pkt.ghz);
            float hpbw = RadarFeedOps.clampHpbw(pkt.hpbw);
            if (pkt.entityId != 0) {
                Entity e = sl.getEntity(pkt.entityId);
                if (!(e instanceof AbstractContraptionEntity ace)) {
                    return;
                }
                double r = NetworkGuards.DEFAULT_BLOCK_RANGE;
                if (sender.distanceToSqr(ace) > r * r) {
                    return;
                }
                if (RadarFeedOps.writeContraption(ace, pkt.localPos, ghz, hpbw)) {
                    RadarFeedOps.refreshAntenna(sl, ace);
                }
                return;
            }
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) {
                return;
            }
            RadarFeedOps.writeWorld(sl, pkt.pos, ghz, hpbw);
        });
        ctx.get().setPacketHandled(true);
    }
}
