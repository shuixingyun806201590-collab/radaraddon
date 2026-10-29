package com.yourname.radaraddon.console;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * 通道 {@code radaraddon:console} 包 4（S2C）：本 tick 状态有变化的部件，紧凑编码。
 * <p>D2a 阶段按<b>面板</b>编址：{@code panelPos, n(b), [cell(b), typeIdx(b), state…, leaseEntity(varint)]}；
 * 只在有变化的 tick 发，≤ 1 包/tick/面板，空闲 0。TK-007 §3.8 写的是 {@code corePos + panelIdx}，
 * 那需要 D1 核心的成员表；合并 D1 后若改成按台编址，升 {@code ConsoleNetwork.PROTOCOL}。
 * {@code leaseEntity}：当前租约持有者实体 id（0 = 无），客户端据此本地判定 BUSY，不发包风暴。
 */
public record ConsoleValuePacket(BlockPos panelPos, List<ConsoleValueEntry> entries) {

    public static final int MAX_ENTRIES = ConsolePanelParts.MAX_PARTS;

    public static void encode(ConsoleValuePacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.panelPos);
        int n = Math.min(p.entries.size(), MAX_ENTRIES);
        b.writeByte(n);
        for (int i = 0; i < n; i++) {
            ConsoleValueEntry e = p.entries.get(i);
            b.writeByte(e.cell());
            b.writeByte(typeIndex(e.type()));
            e.type().encodeState(b, e.state());
            b.writeVarInt(Math.max(0, e.leaseEntity()));
        }
    }

    public static ConsoleValuePacket decode(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        int n = b.readByte();
        if (n < 0 || n > MAX_ENTRIES) throw new IllegalArgumentException("console value count " + n);
        List<ConsoleValueEntry> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int cell = b.readByte();
            if (!ConsoleHit.validCell(cell)) throw new IllegalArgumentException("console value cell " + cell);
            ConsolePartType type = typeAt(b.readByte());
            CompoundTag state = type.decodeState(b);
            int lease = b.readVarInt();
            if (lease < 0) throw new IllegalArgumentException("console value lease " + lease);
            out.add(new ConsoleValueEntry(cell, type, state, lease));
        }
        return new ConsoleValuePacket(pos, out);
    }

    public static void handle(ConsoleValuePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleClientSync.applyValues(p)));
        ctx.get().setPacketHandled(true);
    }

    /** 类型在 {@link ConsolePartTypes#all()} 里的序号（双端同一张静态表）。 */
    public static int typeIndex(ConsolePartType type) {
        int i = 0;
        for (ConsolePartType t : ConsolePartTypes.all()) {
            if (t == type) return i;
            i++;
        }
        throw new IllegalArgumentException("unregistered console part type " + type);
    }

    public static ConsolePartType typeAt(int index) {
        int i = 0;
        for (ConsolePartType t : ConsolePartTypes.all()) {
            if (i == index) return t;
            i++;
        }
        throw new IllegalArgumentException("console part type index " + index);
    }
}
