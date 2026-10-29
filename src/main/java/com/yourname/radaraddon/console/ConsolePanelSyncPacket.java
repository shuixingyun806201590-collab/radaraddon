package com.yourname.radaraddon.console;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 通道 {@code radaraddon:console} 包 2（S2C）：一块面板全部 {@code Parts}（含状态）+ CorePos。
 * 发送时机：部件增删、chunk 开始追踪（{@code ChunkWatchEvent.Watch}）、读档后首次有人追踪。≤ 16 × ~24 B。
 */
public record ConsolePanelSyncPacket(BlockPos panelPos, @Nullable BlockPos corePos, List<ConsolePart> parts) {

    public static void encode(ConsolePanelSyncPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.panelPos);
        b.writeBoolean(p.corePos != null);
        if (p.corePos != null) b.writeBlockPos(p.corePos);
        int n = Math.min(p.parts.size(), ConsolePanelParts.MAX_PARTS);
        b.writeByte(n);
        for (int i = 0; i < n; i++) p.parts.get(i).write(b);
    }

    public static ConsolePanelSyncPacket decode(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        BlockPos core = b.readBoolean() ? b.readBlockPos() : null;
        List<ConsolePart> parts = ConsolePanelParts.read(b);
        return new ConsolePanelSyncPacket(pos, core, parts);
    }

    public static void handle(ConsolePanelSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleClientSync.applyPanel(p)));
        ctx.get().setPacketHandled(true);
    }
}
