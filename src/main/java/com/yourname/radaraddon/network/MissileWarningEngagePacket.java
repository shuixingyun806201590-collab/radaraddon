package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** SEMI：对选定威胁发起交战。 */
public class MissileWarningEngagePacket {
    public final BlockPos pos;
    public final UUID threatId;

    public MissileWarningEngagePacket(BlockPos pos, UUID threatId) {
        this.pos = pos;
        this.threatId = threatId;
    }

    public static void encode(MissileWarningEngagePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeUUID(p.threatId);
    }

    public static MissileWarningEngagePacket decode(FriendlyByteBuf buf) {
        return new MissileWarningEngagePacket(buf.readBlockPos(), buf.readUUID());
    }

    public static void handle(MissileWarningEngagePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null) return;
            if (!NetworkGuards.requireNearBlock(sp, pkt.pos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorFor(sp, pkt.pos);
            if (be instanceof MissileWarningBlockEntity maw) {
                boolean ok = maw.engageThreat(pkt.threatId);
                sp.displayClientMessage(Component.literal(ok ? "§a拦截弹已发射" : "§c未能发射：检查雷达、航迹时效、模式与弹药"), true);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
