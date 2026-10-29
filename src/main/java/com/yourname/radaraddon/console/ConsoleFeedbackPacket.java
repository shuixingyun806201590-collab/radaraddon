package com.yourname.radaraddon.console;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * 通道 {@code radaraddon:console} 包 5（S2C，TK-007 §3.3 / §3.9）：接线/操作反馈 {@code code(b), arg(s)}。
 * 错误码 1..13 按 §3.9 表（13 NO_PORT 为 D2b 追加，14..16 为 D6 追加）；0 与 20+ 为提示码（24..30 D6）。客户端 action bar + 短音。
 */
public record ConsoleFeedbackPacket(int code, String arg) {

    public static final int ARG_MAX = 48;

    public static final int CONNECTED = 0;
    public static final int TYPE_MISMATCH = 1;
    public static final int DIR_MISMATCH = 2;
    public static final int FANIN_FULL = 3;
    public static final int FANOUT_FULL = 4;
    public static final int RANGE = 5;
    public static final int NO_CORE = 6;
    public static final int LIMIT = 7;
    public static final int CYCLE = 8;
    public static final int BUSY = 9;
    public static final int NOT_OWNER = 10;
    public static final int NO_ANTENNA = 11;
    public static final int TEMPLATE_SPACE = 12;
    /** 点的地方没有端口（空格 / 预留面 / 无端口部件） */
    public static final int NO_PORT = 13;
    /** D6：核心还没有"最近一次完好布局" / 布局记录物品是空的 */
    public static final int NO_LAYOUT = 14;
    /** D6：说明书 / 布局记录第一期只限创造模式 */
    public static final int CREATIVE_ONLY = 15;
    /** D6：模板不存在或加载失败 */
    public static final int NO_TEMPLATE = 16;
    /** 已选端口 A，等端口 B */
    public static final int SELECTED = 20;
    public static final int CANCELLED = 21;
    /** 剪线，arg = 条数 */
    public static final int CUT = 22;
    /** 同一对端口重复接：幂等 */
    public static final int EXISTS = 23;
    /** D6 提示码，arg = {@code 方块,部件,线,跳过}（{@link ConsoleBuild.Result#arg}） */
    public static final int BUILT = 24;
    public static final int WIRED = 25;
    public static final int REPAIRED = 26;
    public static final int PASTED = 27;
    /** 布局记录已存，arg = {@code 方块,部件,线,椅子} */
    public static final int RECORDED = 28;
    public static final int RECORD_CLEARED = 29;
    /** 说明书"设为完好布局"，arg = {@code 方块,部件,线,椅子} */
    public static final int LAYOUT_SAVED = 30;

    public ConsoleFeedbackPacket {
        arg = arg == null ? "" : (arg.length() > ARG_MAX ? arg.substring(0, ARG_MAX) : arg);
    }

    public static boolean isError(int code) {
        return code >= 1 && code <= 19;
    }

    public static String langKey(int code) {
        switch (code) {
            case CONNECTED: return "console.msg.connected";
            case TYPE_MISMATCH: return "console.err.type_mismatch";
            case DIR_MISMATCH: return "console.err.dir_mismatch";
            case FANIN_FULL: return "console.err.fanin";
            case FANOUT_FULL: return "console.err.fanout";
            case RANGE: return "console.err.range";
            case NO_CORE: return "console.err.no_core";
            case LIMIT: return "console.err.limit";
            case CYCLE: return "console.err.cycle";
            case BUSY: return "console.err.busy";
            case NOT_OWNER: return "console.err.not_owner";
            case NO_ANTENNA: return "console.err.no_antenna";
            case TEMPLATE_SPACE: return "console.err.template_space";
            case NO_PORT: return "console.err.no_port";
            case NO_LAYOUT: return "console.err.no_layout";
            case CREATIVE_ONLY: return "console.err.creative_only";
            case NO_TEMPLATE: return "console.err.no_template";
            case SELECTED: return "console.msg.selected";
            case CANCELLED: return "console.msg.cancelled";
            case CUT: return "console.msg.cut";
            case EXISTS: return "console.msg.exists";
            case BUILT: return "console.msg.built";
            case WIRED: return "console.msg.wired";
            case REPAIRED: return "console.msg.repaired";
            case PASTED: return "console.msg.pasted";
            case RECORDED: return "console.msg.recorded";
            case RECORD_CLEARED: return "console.msg.record_cleared";
            case LAYOUT_SAVED: return "console.msg.layout_saved";
            default: return "console.err.unknown";
        }
    }

    public static void encode(ConsoleFeedbackPacket p, FriendlyByteBuf b) {
        b.writeByte(p.code);
        b.writeUtf(p.arg, ARG_MAX);
    }

    public static ConsoleFeedbackPacket decode(FriendlyByteBuf b) {
        int code = b.readByte();
        if (code < 0) throw new IllegalArgumentException("console feedback code " + code);
        return new ConsoleFeedbackPacket(code, b.readUtf(ARG_MAX));
    }

    public static void handle(ConsoleFeedbackPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleClientSync.feedback(p)));
        ctx.get().setPacketHandled(true);
    }
}
