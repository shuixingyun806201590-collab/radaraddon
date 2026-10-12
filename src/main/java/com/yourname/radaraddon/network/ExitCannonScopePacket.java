package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.CannonScopeBlockEntity;
import com.yourname.radaraddon.cannon.CannonScopeOccupancy;
import com.yourname.radaraddon.cannon.ModernCannonScopeOps;
import com.yourname.radaraddon.cannon.ScopeTaovBridge;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 双向：C→S 清占用；S→C 强制退镜。 */
public class ExitCannonScopePacket {

    public final BlockPos scopePos;
    public final float bodyYaw;
    public final float bodyPitch;

    public ExitCannonScopePacket() {
        this(BlockPos.ZERO, 0f, 0f);
    }

    public ExitCannonScopePacket(BlockPos scopePos, float bodyYaw, float bodyPitch) {
        this.scopePos = scopePos;
        this.bodyYaw = bodyYaw;
        this.bodyPitch = bodyPitch;
    }

    public static void encode(ExitCannonScopePacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.scopePos);
        buf.writeFloat(pkt.bodyYaw);
        buf.writeFloat(pkt.bodyPitch);
    }

    public static ExitCannonScopePacket decode(FriendlyByteBuf buf) {
        return new ExitCannonScopePacket(buf.readBlockPos(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(ExitCannonScopePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer sender = c.getSender();
            if (sender != null) {
                try {
                    CannonScopeOccupancy.releasePlayer(sender.getUUID());
                } catch (Throwable ignored) {}
                try {
                    ScopeTaovBridge.releasePlayer(sender.getUUID());
                } catch (Throwable ignored) {}
                if (sender.level() instanceof ServerLevel sl) {
                    ModernCannonScopeOps.markExit(sender.getUUID(), sl);
                    if (pkt.scopePos != BlockPos.ZERO) {
                        CannonScopeOccupancy.release(sl, pkt.scopePos, sender.getUUID());
                        ScopeTaovBridge.release(sl, pkt.scopePos, sender.getUUID());
                        BlockEntity be = ExistingBlockEntities.sensorAt(sl, pkt.scopePos);
                        if (be instanceof CannonScopeBlockEntity scope
                                && sender.getUUID().equals(scope.getUser())) {
                            scope.setUser(null);
                        }
                    }
                }
                sender.setYRot(pkt.bodyYaw);
                sender.setXRot(pkt.bodyPitch);
            } else {
                SafeClientDispatch.run("exitCannonScopeClient", ExitCannonScopePacket.class, pkt);
            }
        });
        c.setPacketHandled(true);
    }
}
