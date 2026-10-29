package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 包 3（S2C，TK-007 3.8）：核心 {@code Members, Cables, Seats, RadarSet}。
 * D1 骨架只带 Members；D2b/D5/D3b 追加字段时升 {@link ConsoleNetwork#PROTOCOL}。
 */
public final class ConsoleCoreSyncPacket {

    /** 一台最多 32 面板 + 32 框架，加上未加载保留的旧成员也远小于此；超出即坏包。 */
    public static final int MAX_MEMBERS = 256;

    public final BlockPos pos;
    public final long[] members;

    public ConsoleCoreSyncPacket(BlockPos pos, long[] members) {
        this.pos = pos;
        this.members = members == null ? new long[0] : members;
    }

    public static ConsoleCoreSyncPacket of(ConsoleCoreBlockEntity core) {
        long[] m = new long[core.members().size()];
        int i = 0;
        for (BlockPos p : core.members()) m[i++] = p.asLong();
        return new ConsoleCoreSyncPacket(core.getBlockPos(), m);
    }

    public static void encode(ConsoleCoreSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeLongArray(p.members);
    }

    public static ConsoleCoreSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        return new ConsoleCoreSyncPacket(pos, buf.readLongArray(null, MAX_MEMBERS));
    }

    public static void handle(ConsoleCoreSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleClientHooks.coreSync(p)));
        ctx.get().setPacketHandled(true);
    }
}
