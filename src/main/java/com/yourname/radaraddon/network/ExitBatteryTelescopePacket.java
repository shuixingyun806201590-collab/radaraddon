package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.BatteryTelescopeBlockEntity;
import com.yourname.radaraddon.cannon.BatteryTelescopeBridge;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 双向：C→S 退出释放；S→C 强制退镜。 */
public class ExitBatteryTelescopePacket {

    public final BlockPos telescopePos;
    public final float bodyYaw;
    public final float bodyPitch;

    public ExitBatteryTelescopePacket(BlockPos telescopePos) {
        this(telescopePos, 0f, 0f);
    }

    public ExitBatteryTelescopePacket(BlockPos telescopePos, float bodyYaw, float bodyPitch) {
        this.telescopePos = telescopePos;
        this.bodyYaw = bodyYaw;
        this.bodyPitch = bodyPitch;
    }

    public static void encode(ExitBatteryTelescopePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.telescopePos);
        buf.writeFloat(p.bodyYaw);
        buf.writeFloat(p.bodyPitch);
    }

    public static ExitBatteryTelescopePacket decode(FriendlyByteBuf buf) {
        return new ExitBatteryTelescopePacket(buf.readBlockPos(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(ExitBatteryTelescopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer sender = c.getSender();
            if (sender != null) {
                BatteryTelescopeBridge.releasePlayer(sender.getUUID());
                // 只读已加载区块（release 本身只放发送者自己）
                if (sender.level() instanceof ServerLevel sl && sl.hasChunkAt(pkt.telescopePos)) {
                    BlockEntity be = sl.getBlockEntity(pkt.telescopePos);
                    if (be instanceof BatteryTelescopeBlockEntity tel) {
                        tel.release(sender.getUUID());
                    }
                }
                if (Float.isFinite(pkt.bodyYaw) && Float.isFinite(pkt.bodyPitch)) {
                    sender.setYRot(pkt.bodyYaw);
                    sender.setXRot(pkt.bodyPitch);
                }
            } else {
                SafeClientDispatch.run("exitBatteryTelescope", ExitBatteryTelescopePacket.class, pkt);
            }
        });
        c.setPacketHandled(true);
    }
}
