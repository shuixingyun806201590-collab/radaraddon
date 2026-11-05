package com.yourname.radaraddon.console;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * 包 3（S2C，TK-007 3.8）：核心 {@code Members, Cables}（D2b 填实；{@code Seats}/{@code RadarSet} 归 D5/D3b，加字段再升协议）。
 * 线上：{@code pos, Members(long[] ≤256), n(varint ≤192), n × {A 端 6..31 B, B 端, T(b)}}；192 线 ≈ 3.9 KB 上限，典型 < 1 KB。
 * 发送时机：成员 / 线缆变化、求值删线、区块开始追踪。
 */
public final class ConsoleCoreSyncPacket {

    /** 一台最多 32 面板 + 32 框架，加上未加载保留的旧成员也远小于此；超出即坏包。 */
    public static final int MAX_MEMBERS = 256;

    public final BlockPos pos;
    public final long[] members;
    public final List<ConsoleCable> cables;

    public ConsoleCoreSyncPacket(BlockPos pos, long[] members, List<ConsoleCable> cables) {
        this.pos = pos;
        this.members = members == null ? new long[0] : members;
        this.cables = cables == null ? List.of() : cables;
    }

    public static ConsoleCoreSyncPacket of(ConsoleCoreBlockEntity core) {
        long[] m = new long[core.members().size()];
        int i = 0;
        for (BlockPos p : core.members()) m[i++] = p.asLong();
        return new ConsoleCoreSyncPacket(core.getBlockPos(), m, List.copyOf(core.graph().cables()));
    }

    public static void encode(ConsoleCoreSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeLongArray(p.members);
        int n = Math.min(p.cables.size(), ConsoleGraph.MAX_CABLES);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) p.cables.get(i).write(buf);
    }

    public static ConsoleCoreSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        long[] members = buf.readLongArray(null, MAX_MEMBERS);
        List<ConsoleCable> cables = ConsoleGraph.read(buf);
        return new ConsoleCoreSyncPacket(pos, members, cables);
    }

    public static void handle(ConsoleCoreSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleClientHooks.coreSync(p)));
        ctx.get().setPacketHandled(true);
    }
}
