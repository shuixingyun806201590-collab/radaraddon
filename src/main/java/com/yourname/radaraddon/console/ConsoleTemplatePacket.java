package com.yourname.radaraddon.console;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/**
 * 通道 {@code radaraddon:console} 包 1（C2S，PL-008 D6）：说明书按钮 {@code corePos(l), op(b), templateId(utf ≤ 32)}，≤ 43 B。
 * {@code op}：0 摆放模板 / 1 只接线 / 2 修复（按核心快照）/ 3 设为完好布局（当前台子覆盖快照）。只带"对哪台核心做哪件事"，摆什么由服务端读模板 / 快照决定；
 * 服务端处理（创造模式、距离、限速）见 {@link ConsoleTemplateServer}。
 */
public record ConsoleTemplatePacket(BlockPos corePos, int op, String templateId) {

    public static final int OP_PLACE = 0;
    public static final int OP_WIRE = 1;
    public static final int OP_REPAIR = 2;
    public static final int OP_SAVE = 3;
    public static final int OP_COUNT = 4;
    /** 模板 ID：{@code [a-z0-9_]{1,32}}（= 数据包文件名） */
    public static final int ID_MAX = 32;
    /** 线上最大字节数：8 + 1 + (1 + 32) */
    public static final int MAX_BYTES = 8 + 1 + 1 + ID_MAX;

    public ConsoleTemplatePacket {
        templateId = templateId == null ? "" : templateId;
    }

    public static boolean validId(String id) {
        if (id == null || id.isEmpty() || id.length() > ID_MAX) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_')) return false;
        }
        return true;
    }

    public static void encode(ConsoleTemplatePacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.corePos);
        b.writeByte(p.op);
        b.writeUtf(p.templateId, ID_MAX);
    }

    /** 非法 op / 模板 ID 在解码时拒收（修复 / 设为完好不看模板，ID 可为空）。 */
    public static ConsoleTemplatePacket decode(FriendlyByteBuf b) {
        BlockPos pos = b.readBlockPos();
        int op = b.readByte();
        String id = b.readUtf(ID_MAX);
        if (op < 0 || op >= OP_COUNT) throw new IllegalArgumentException("console template op " + op);
        boolean needsId = op == OP_PLACE || op == OP_WIRE;
        if ((needsId || !id.isEmpty()) && !validId(id)) throw new IllegalArgumentException("console template id " + id);
        return new ConsoleTemplatePacket(pos, op, id);
    }

    public static void handle(ConsoleTemplatePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ConsoleTemplateServer.handle(p, ctx.get().getSender()));
        ctx.get().setPacketHandled(true);
    }
}
