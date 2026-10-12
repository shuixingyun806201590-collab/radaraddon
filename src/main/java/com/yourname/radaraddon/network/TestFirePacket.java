package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class TestFirePacket {
    public final BlockPos pos;

    public TestFirePacket(BlockPos pos) { this.pos = pos; }

    public static void encode(TestFirePacket pkt, FriendlyByteBuf buf) { buf.writeBlockPos(pkt.pos); }

    public static TestFirePacket decode(FriendlyByteBuf buf) { return new TestFirePacket(buf.readBlockPos()); }

    public static void handle(TestFirePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            var level = sender.level();
            if (level == null || level.isClientSide) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) return;
            BlockEntity be = level.getBlockEntity(pkt.pos);
            if (be instanceof AIMissileBlockEntity launcher) {
                launcher.forceTestFire((ServerLevel) level);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}