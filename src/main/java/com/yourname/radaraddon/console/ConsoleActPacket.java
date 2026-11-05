package com.yourname.radaraddon.console;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * 通道 {@code radaraddon:console} 包 0（C2S）：{@code panelPos, cell(b), action(b), value(f), seq(i)}，18 B。
 * 只带"对哪一格做了什么 + 增量/档位 + 序号"，不带任何雷达参数（TK-007 §3.8 / §3.9）。
 * 服务端处理见 {@link ConsoleActServer}。
 */
public record ConsoleActPacket(BlockPos panelPos, int cell, int action, float value, int seq) {

    public static final int BYTES = 8 + 1 + 1 + 4 + 4;

    public static void encode(ConsoleActPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.panelPos);
        b.writeByte(p.cell);
        b.writeByte(p.action);
        b.writeFloat(p.value);
        b.writeInt(p.seq);
    }

    /** 非法格子/动作/非有限值在解码时就拒收（抛异常 → Forge 丢包），不进主线程。 */
    public static ConsoleActPacket decode(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        int cell = b.readByte();
        int action = b.readByte();
        float value = b.readFloat();
        int seq = b.readInt();
        if (!ConsoleHit.validCell(cell)) throw new IllegalArgumentException("console act cell " + cell);
        if (!ConsoleAct.valid(action)) throw new IllegalArgumentException("console act action " + action);
        if (!Float.isFinite(value)) throw new IllegalArgumentException("console act value not finite");
        return new ConsoleActPacket(pos, cell, action, value, seq);
    }

    public static void handle(ConsoleActPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ConsoleActServer.handle(p, ctx.get().getSender()));
        ctx.get().setPacketHandled(true);
    }
}
