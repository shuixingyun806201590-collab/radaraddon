package com.yourname.radaraddon.console;

import com.yourname.radaraddon.radar.RadarSetState;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * 包 7（S2C，PL-008 D3b）：核心雷达机里<b>只影响画面</b>的那几项 + 开关状态，供 CRT 显示参数未接线时回退
 * （用户 D0 第 ③ 条；客户端 {@code ConsoleCoreDisplayCache}）。不带回波、不带像素（不变量 8：画面数据只走 {@code SensorFeedCache}）。
 * 线上：{@code pos(l), flags(b), range(varint), gain, bright, azMark, rngMark, sectorCtr, sectorHalf(f), iffUntil(l),
 * fcFlags(b), fcr(l), fcAz, fcEl, fcGate(f)} = 63..65 B（FC-2 追加火控席段：绑定的火控坐标与手动波门，供 FC 画面；协议 6）。
 * fcFlags：1 已绑火控、2 手动跟踪、4 波门有目标、8 核心自带火控锁定 / 手动跟踪中且控制天线（FC-5/6：客户端碟归服务端盯视，本地搜索让路；协议 10）。
 * flags：1 开机完成、2 预热、4 冷却、8 发射、16 MTI、32 扇扫、64 数据链。
 * 发送：状态变化的 tick（≤ 1 包/tick/台）、区块开始追踪。
 */
public record ConsoleRadarSyncPacket(BlockPos pos, int flags, int range, float gain, float bright, float azMark,
                                     float rngMark, float sectorCtr, float sectorHalf, long iffUntil,
                                     int fcFlags, long fcr, float fcAz, float fcEl, float fcGate, long selected) {

    public static final int FC_BOUND = 1, FC_MAN = 2, FC_IN_GATE = 4, FC_OWN_LOCK = 8, FC_ALL = 15;

    public ConsoleRadarSyncPacket(BlockPos pos, int flags, int range, float gain, float bright, float azMark,
                                  float rngMark, float sectorCtr, float sectorHalf, long iffUntil) {
        this(pos, flags, range, gain, bright, azMark, rngMark, sectorCtr, sectorHalf, iffUntil, 0, 0L, 0f, 0f, 0f, 0L);
    }

    /** FC-2 字段的构造（MARK 选中目标取 0）。 */
    public ConsoleRadarSyncPacket(BlockPos pos, int flags, int range, float gain, float bright, float azMark,
                                  float rngMark, float sectorCtr, float sectorHalf, long iffUntil,
                                  int fcFlags, long fcr, float fcAz, float fcEl, float fcGate) {
        this(pos, flags, range, gain, bright, azMark, rngMark, sectorCtr, sectorHalf, iffUntil, fcFlags, fcr, fcAz, fcEl, fcGate, 0L);
    }

    public static final int F_ACTIVE = 1, F_WARM = 2, F_COOL = 4, F_TX = 8, F_MTI = 16, F_TWS = 32, F_DLINK = 64;
    public static final int F_ALL = 127;

    public static ConsoleRadarSyncPacket of(ConsoleCoreBlockEntity core) {
        ConsoleRadarSyncPacket p = of(core.getBlockPos(), core.radarSet());
        ConsoleFcLive l = core.fcLive();
        BlockPos fcr = core.fireControl().fcrPos();
        if (fcr == null || !l.bound()) return p;
        int ff = FC_BOUND | (l.manual() ? FC_MAN : 0) | (l.inGate() ? FC_IN_GATE : 0)
                | ((l.locked() || l.manual()) && fcr.equals(core.getBlockPos()) && core.fireControl().ownDishControl() ? FC_OWN_LOCK : 0);
        // 0.1° / 1 m 量化：拨杆拖动时每 tick 最多一包，静止不发
        return new ConsoleRadarSyncPacket(p.pos, p.flags, p.range, p.gain, p.bright, p.azMark, p.rngMark, p.sectorCtr, p.sectorHalf, p.iffUntil,
                ff, fcr.asLong(), Math.round(l.az() * 10f) / 10f, Math.round(l.el() * 10f) / 10f, Math.round(l.gateM()), p.selected);
    }

    public static ConsoleRadarSyncPacket of(BlockPos pos, RadarSetState s) {
        int f = (s.active() ? F_ACTIVE : 0) | (s.warmingUp ? F_WARM : 0) | (s.coolingDown ? F_COOL : 0)
                | (s.tx ? F_TX : 0) | (s.mti ? F_MTI : 0) | (s.tws ? F_TWS : 0) | (s.dlink ? F_DLINK : 0);
        // 末项 = MARK 选中的目标（客户端在 PPI 上框出来；0 = 没选中）
        return new ConsoleRadarSyncPacket(pos, f, s.searchRadius, s.gain, s.bright, s.azMark, s.rngMark,
                s.sectorCtr, s.sectorHalf, s.iffUntil, 0, 0L, 0f, 0f, 0f, s.selected);
    }

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    /** 客户端缓存用的 {@code RadarSet} 视图（键同 TK-007 §4.3；{@code ConsoleCoreDisplay.of} 读）。 */
    public CompoundTag toTag() {
        CompoundTag t = new CompoundTag();
        t.putBoolean("Pwr", has(F_ACTIVE));
        t.putBoolean("Warm", has(F_WARM));
        t.putBoolean("Cool", has(F_COOL));
        t.putBoolean("Tx", has(F_TX));
        t.putInt("Range", range);
        t.putBoolean("Tws", has(F_TWS));
        t.putFloat("SecC", sectorCtr);
        t.putFloat("SecW", sectorHalf);
        t.putBoolean("DLink", has(F_DLINK));
        t.putFloat("AzM", azMark);
        t.putFloat("RngM", rngMark);
        t.putFloat("Gain", gain);
        t.putFloat("Bright", bright);
        t.putBoolean("Mti", has(F_MTI));
        t.putLong("IffU", iffUntil);
        t.putLong("Sel", selected);
        return t;
    }

    public static void encode(ConsoleRadarSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeByte(p.flags & F_ALL);
        buf.writeVarInt(Math.max(0, p.range));
        buf.writeFloat(p.gain);
        buf.writeFloat(p.bright);
        buf.writeFloat(p.azMark);
        buf.writeFloat(p.rngMark);
        buf.writeFloat(p.sectorCtr);
        buf.writeFloat(p.sectorHalf);
        buf.writeLong(p.iffUntil);
        buf.writeByte(p.fcFlags & FC_ALL);
        buf.writeLong(p.fcr);
        buf.writeFloat(p.fcAz);
        buf.writeFloat(p.fcEl);
        buf.writeFloat(p.fcGate);
        buf.writeLong(p.selected);
    }

    /** 未知标志位 / 非有限浮点 → {@link IllegalArgumentException}（坏包）。 */
    public static ConsoleRadarSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int flags = buf.readByte() & 0xFF;
        if ((flags & ~F_ALL) != 0) throw new IllegalArgumentException("console radar flags " + flags);
        int range = buf.readVarInt();
        float gain = finite(buf.readFloat()), bright = finite(buf.readFloat());
        float az = finite(buf.readFloat()), rng = finite(buf.readFloat());
        float secC = finite(buf.readFloat()), secW = finite(buf.readFloat());
        long iffU = buf.readLong();
        int ff = buf.readByte() & 0xFF;
        if ((ff & ~FC_ALL) != 0) throw new IllegalArgumentException("console fc flags " + ff);
        long fcr = buf.readLong();
        float fAz = finite(buf.readFloat()), fEl = finite(buf.readFloat()), fGate = finite(buf.readFloat());
        long sel = buf.readLong();
        return new ConsoleRadarSyncPacket(pos, flags, range, gain, bright, az, rng, secC, secW, iffU, ff, fcr, fAz, fEl, fGate, sel);
    }

    private static float finite(float v) {
        if (!Float.isFinite(v)) throw new IllegalArgumentException("console radar float " + v);
        return v;
    }

    public static void handle(ConsoleRadarSyncPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.console.ConsoleClientHooks.radarSync(p)));
        ctx.get().setPacketHandled(true);
    }
}
