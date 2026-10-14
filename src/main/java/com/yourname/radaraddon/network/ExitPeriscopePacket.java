package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.PeriscopeBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 退出潜望镜模式——双向。
 *
 * 客户端 → 服务端：玩家主动退出（携带 BlockPos + returnYaw/returnPitch）。
 * 服务端 → 客户端：服务端强制踢出（BlockPos 可为 ZERO，视角字段为 0）。
 */
public class ExitPeriscopePacket {

    private final BlockPos periscopePos;
    private final float returnYaw;
    private final float returnPitch;

    public ExitPeriscopePacket() {
        this.periscopePos = BlockPos.ZERO;
        this.returnYaw = 0;
        this.returnPitch = 0;
    }

    public ExitPeriscopePacket(BlockPos periscopePos, float returnYaw, float returnPitch) {
        this.periscopePos = periscopePos;
        this.returnYaw = returnYaw;
        this.returnPitch = returnPitch;
    }

    public static void encode(ExitPeriscopePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.periscopePos);
        buf.writeFloat(pkt.returnYaw);
        buf.writeFloat(pkt.returnPitch);
    }

    public static ExitPeriscopePacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        float yaw = buf.readFloat();
        float pitch = buf.readFloat();
        return new ExitPeriscopePacket(pos, yaw, pitch);
    }

    public static void handle(ExitPeriscopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        var sender = ctx.get().getSender();
        if (sender != null) {
            // 客户端 → 服务端
            ctx.get().enqueueWork(() -> {
                boolean hasPos = !BlockPos.ZERO.equals(pkt.periscopePos);
                // 只读已加载区块；只释放发送者自己占用的潜望镜
                if (hasPos && sender.level().hasChunkAt(pkt.periscopePos)) {
                    BlockEntity be = sender.level().getBlockEntity(pkt.periscopePos);
                    if (be instanceof PeriscopeBlockEntity periscope
                            && sender.getUUID().equals(periscope.getUser())) {
                        periscope.setUser(null);
                    }
                }
                if (!Float.isFinite(pkt.returnYaw) || !Float.isFinite(pkt.returnPitch)) return;
                // 仅还原进入前身体朝向；不要用镜内朝向或 0,0 去改玩家
                if (pkt.returnYaw != 0 || pkt.returnPitch != 0 || hasPos) {
                    sender.setYRot(pkt.returnYaw);
                    sender.setXRot(pkt.returnPitch);
                    sender.yRotO = pkt.returnYaw;
                    sender.xRotO = pkt.returnPitch;
                }
                // 不再回声 Exit 包：客户端已在退出动画中，回声会干扰
            });
        } else {
            ctx.get().enqueueWork(() ->
                    SafeClientDispatch.run("exitPeriscopeClient", ExitPeriscopePacket.class, pkt));
        }
        ctx.get().setPacketHandled(true);
    }
}
