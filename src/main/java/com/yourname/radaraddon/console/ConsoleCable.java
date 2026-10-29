package com.yourname.radaraddon.console;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * 一条线缆 = {@code OUT 端口 → IN 端口}，同类型（TK-007 §3.3）。核心 NBT {@code Cables[i]}：
 * {@code {AX,AY,AZ,AC,AP,AK（A = OUT 端）, BX,BY,BZ,BC,BP,BK（B = IN 端）, T(b 信号类型)}}。
 */
public record ConsoleCable(ConsoleCableEnd out, ConsoleCableEnd in, ConsoleSignal type) {

    public boolean touches(ConsoleCableEnd end) {
        return out.equals(end) || in.equals(end);
    }

    /** 任一端落在这个部件 / 核心节点上。 */
    public boolean touchesOwner(ConsoleCableEnd owner) {
        return out.sameOwner(owner) || in.sameOwner(owner);
    }

    public boolean touchesPanel(int dx, int dy, int dz) {
        return out.onPanel(dx, dy, dz) || in.onPanel(dx, dy, dz);
    }

    public CompoundTag toNbt() {
        CompoundTag t = new CompoundTag();
        out.toNbt(t, "A");
        in.toNbt(t, "B");
        t.putByte("T", type.toByte());
        return t;
    }

    /** 坏条目（端点非法 / 类型未知或不可接线 / 两端同为核心端）→ null。 */
    @Nullable
    public static ConsoleCable fromNbt(CompoundTag t) {
        if (t == null) return null;
        ConsoleCableEnd a = ConsoleCableEnd.fromNbt(t, "A");
        ConsoleCableEnd b = ConsoleCableEnd.fromNbt(t, "B");
        ConsoleSignal type = ConsoleSignal.byCode(t.getByte("T"));
        if (a == null || b == null || !ConsoleSignal.connectable(type) || a.equals(b)) return null;
        return new ConsoleCable(a, b, type);
    }

    public void write(FriendlyByteBuf buf) {
        out.write(buf);
        in.write(buf);
        buf.writeByte(type.toByte());
    }

    public static ConsoleCable read(FriendlyByteBuf buf) {
        ConsoleCableEnd a = ConsoleCableEnd.read(buf);
        ConsoleCableEnd b = ConsoleCableEnd.read(buf);
        ConsoleSignal type = ConsoleSignal.byCode(buf.readByte());
        if (!ConsoleSignal.connectable(type) || a.equals(b)) throw new IllegalArgumentException("console cable " + a + "->" + b);
        return new ConsoleCable(a, b, type);
    }

    @Override
    public String toString() {
        return out + " -> " + in + " [" + type.code + "]";
    }
}
