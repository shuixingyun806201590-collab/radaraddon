package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端请求进入坐标指示器卫星俯视（等同方块 Shift+右键）。
 */
public class RequestEnterDesignatorRtsPacket {

    public final BlockPos designatorPos;

    public RequestEnterDesignatorRtsPacket(BlockPos designatorPos) {
        this.designatorPos = designatorPos;
    }

    public static void encode(RequestEnterDesignatorRtsPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.designatorPos);
    }

    public static RequestEnterDesignatorRtsPacket decode(FriendlyByteBuf buf) {
        return new RequestEnterDesignatorRtsPacket(buf.readBlockPos());
    }

    public static void handle(RequestEnterDesignatorRtsPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || player.level() == null) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.designatorPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            BlockEntity be = ExistingBlockEntities.sensorAt(player.level(), pkt.designatorPos);
            if (!(be instanceof CoordinateDesignatorBlockEntity des)) return;

            Vec3 lock = des.getDesignatedPos();
            boolean hasLock = lock != null && lock.lengthSqr() > 0
                    && (des.getDesignatedShipId() != 0 || des.isManualTarget());
            RadarAddonNetwork.sendToClient(player, new EnterDesignatorRtsPacket(
                    pkt.designatorPos,
                    player.getX(), player.getY(), player.getZ(),
                    player.getYRot(),
                    hasLock,
                    hasLock ? lock.x : 0,
                    hasLock ? lock.y : 0,
                    hasLock ? lock.z : 0
            ));
            player.displayClientMessage(
                    net.minecraft.network.chat.Component.literal("§a打开坐标指示器 GPS 地图"), true);
        });
        ctx.get().setPacketHandled(true);
    }
}
