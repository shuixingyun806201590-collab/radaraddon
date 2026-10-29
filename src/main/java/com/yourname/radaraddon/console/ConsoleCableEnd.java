package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * 线缆端点（TK-007 §3.7 {@code Cables} 条目的一半）。坐标是<b>相对核心的偏移</b>（§11 建议，D2b 采纳：VS 组装后绝对坐标全变，
 * 偏移不变；带数据的核心放回原处或别处都能对上）。
 *
 * @param dx,dy,dz 端点方块相对核心的偏移（部件端 = 面板；核心端 = 0,0,0）
 * @param core     true = 核心端口座，{@code code} = face*16+cell；false = 部件，{@code code} = 部件左下格 cell
 * @param port     端口 ID（部件内唯一 / 核心 {@code set.*}、{@code out.*}）；存档接口，不改名
 */
public record ConsoleCableEnd(int dx, int dy, int dz, boolean core, int code, String port) {

    /** 成员离核心 ≤ 64 步（TK-007 1.2），偏移绝对值不会超过这个数。 */
    public static final int MAX_OFFSET = ConsoleMembers.MAX_DEPTH;
    public static final int PORT_ID_MAX = 24;

    public ConsoleCableEnd {
        port = port == null ? "" : port;
    }

    public static ConsoleCableEnd part(BlockPos corePos, BlockPos panelPos, int cell, String port) {
        return new ConsoleCableEnd(panelPos.getX() - corePos.getX(), panelPos.getY() - corePos.getY(),
                panelPos.getZ() - corePos.getZ(), false, cell, port);
    }

    public static ConsoleCableEnd core(int face, int cell, String port) {
        return new ConsoleCableEnd(0, 0, 0, true, ConsoleCorePorts.code(face, cell), port);
    }

    /** 端点所在方块（面板 / 核心）的绝对坐标。 */
    public BlockPos pos(BlockPos corePos) {
        return core ? corePos : corePos.offset(dx, dy, dz);
    }

    /** 同一个部件 / 同一核心的不同端口共用一个"节点"（图里的顶点）。 */
    public boolean sameOwner(ConsoleCableEnd o) {
        return o != null && core == o.core && dx == o.dx && dy == o.dy && dz == o.dz && (core || code == o.code);
    }

    /** 部件端是否落在偏移为 (dx,dy,dz) 的面板上。 */
    public boolean onPanel(int px, int py, int pz) {
        return !core && dx == px && dy == py && dz == pz;
    }

    /** 节点键：部件 = 面板偏移 + 左下格；核心端的键只区分核心（端口座不是图的节点）。 */
    public long ownerKey() {
        long k = ((long) (dx & 0xFF) << 40) | ((long) (dy & 0xFF) << 32) | ((long) (dz & 0xFF) << 24) | (core ? 1L << 16 : (code & 0xFF));
        return k;
    }

    public boolean valid() {
        if (Math.abs(dx) > MAX_OFFSET || Math.abs(dy) > MAX_OFFSET || Math.abs(dz) > MAX_OFFSET) return false;
        if (core) {
            if (dx != 0 || dy != 0 || dz != 0) return false;
            if (!ConsoleCorePorts.validCode(code)) return false;
        } else if (!ConsoleHit.validCell(code)) {
            return false;
        }
        return validPortId(port);
    }

    public static boolean validPortId(@Nullable String id) {
        if (id == null || id.isEmpty() || id.length() > PORT_ID_MAX) return false;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '.')) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ NBT（TK-007 §3.7：AX,AY,AZ,AC,AP,AK / BX…）

    public void toNbt(CompoundTag t, String prefix) {
        t.putInt(prefix + "X", dx);
        t.putInt(prefix + "Y", dy);
        t.putInt(prefix + "Z", dz);
        t.putByte(prefix + "C", (byte) code);
        t.putString(prefix + "P", port);
        t.putByte(prefix + "K", (byte) (core ? 1 : 0));
    }

    /** 坏条目 → null（调用方丢弃并 warnOnce）。 */
    @Nullable
    public static ConsoleCableEnd fromNbt(CompoundTag t, String prefix) {
        if (t == null) return null;
        int kind = t.getByte(prefix + "K");
        if (kind != 0 && kind != 1) return null;
        ConsoleCableEnd e = new ConsoleCableEnd(t.getInt(prefix + "X"), t.getInt(prefix + "Y"), t.getInt(prefix + "Z"),
                kind == 1, t.getByte(prefix + "C") & 0xFF, t.getString(prefix + "P"));
        return e.valid() ? e : null;
    }

    // ------------------------------------------------------------------ 网络（包 3）

    public void write(FriendlyByteBuf buf) {
        buf.writeByte(dx);
        buf.writeByte(dy);
        buf.writeByte(dz);
        buf.writeBoolean(core);
        buf.writeByte(code);
        if (!core) buf.writeUtf(port, PORT_ID_MAX);
    }

    /** 非法端点抛 {@link IllegalArgumentException}（包解码器拒收）。核心端的端口 ID 由 code 还原。 */
    public static ConsoleCableEnd read(FriendlyByteBuf buf) {
        int dx = buf.readByte(), dy = buf.readByte(), dz = buf.readByte();
        boolean core = buf.readBoolean();
        int code = buf.readByte() & 0xFF;
        String port;
        if (core) {
            ConsoleCorePorts.Spec spec = ConsoleCorePorts.byCode(code);
            if (spec == null) throw new IllegalArgumentException("console cable core port " + code);
            port = spec.id();
        } else {
            port = buf.readUtf(PORT_ID_MAX);
        }
        ConsoleCableEnd e = new ConsoleCableEnd(dx, dy, dz, core, code, port);
        if (!e.valid()) throw new IllegalArgumentException("console cable end " + e);
        return e;
    }

    @Override
    public String toString() {
        return (core ? "core" : "part") + "(" + dx + "," + dy + "," + dz + ")#" + code + "." + port;
    }
}
