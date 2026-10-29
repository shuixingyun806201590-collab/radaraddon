package com.yourname.radaraddon.console;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * 面板上的一个部件实例，键 {@code (panelPos, cell)}（左下格）。
 * 面板 NBT {@code Parts[i] = {Cell(b), Type(s), W(b), H(b), State(compound), Label(s)}}（TK-007 §2 / §3.7）。
 */
public final class ConsolePart {

    public static final int LABEL_MAX = ConsolePartField.TEXT_MAX;
    public static final int TYPE_ID_MAX = 32;

    public final int cell;
    public final ConsolePartType type;
    public final int w, h;
    public final CompoundTag state;
    public final String label;

    public ConsolePart(int cell, ConsolePartType type, int w, int h, CompoundTag state, @Nullable String label) {
        this.cell = cell;
        this.type = type;
        this.w = w;
        this.h = h;
        this.state = state == null ? new CompoundTag() : state;
        this.label = ConsolePartType.clampText(label);
    }

    public int cx() {
        return ConsoleHit.cx(cell);
    }

    public int cy() {
        return ConsoleHit.cy(cell);
    }

    /** 这个部件是否覆盖格子 (x,y)。 */
    public boolean covers(int x, int y) {
        int cx = cx(), cy = cy();
        return x >= cx && x < cx + w && y >= cy && y < cy + h;
    }

    public boolean overlaps(int ocx, int ocy, int ow, int oh) {
        int cx = cx(), cy = cy();
        return cx < ocx + ow && ocx < cx + w && cy < ocy + oh && ocy < cy + h;
    }

    // ------------------------------------------------------------------ NBT

    public CompoundTag toNbt() {
        CompoundTag t = new CompoundTag();
        t.putByte("Cell", (byte) cell);
        t.putString("Type", type.id);
        t.putByte("W", (byte) w);
        t.putByte("H", (byte) h);
        t.put("State", state.copy());
        if (!label.isEmpty()) t.putString("Label", label);
        return t;
    }

    /** 未注册的类型 / 非法格子尺寸 → null（调用方 warnOnce 并丢弃，不崩）。 */
    @Nullable
    public static ConsolePart fromNbt(CompoundTag t) {
        if (t == null) return null;
        ConsolePartType type = ConsolePartTypes.byId(t.getString("Type"));
        if (type == null) return null;
        int cell = t.getByte("Cell");
        int w = t.getByte("W"), h = t.getByte("H");
        if (w <= 0 || h <= 0) {
            w = type.w;
            h = type.h;
        }
        if (!ConsoleHit.validCell(cell) || !type.allowsSize(w, h)) return null;
        if (!ConsolePanelParts.inBounds(ConsoleHit.cx(cell), ConsoleHit.cy(cell), w, h)) return null;
        CompoundTag state = t.getCompound("State").copy();
        return new ConsolePart(cell, type, w, h, state, t.getString("Label"));
    }

    // ------------------------------------------------------------------ 网络（全量同步用）

    public void write(FriendlyByteBuf buf) {
        buf.writeByte(cell);
        buf.writeUtf(type.id, TYPE_ID_MAX);
        buf.writeByte(w);
        buf.writeByte(h);
        buf.writeUtf(label, LABEL_MAX * 4);
        type.encodeState(buf, state);
    }

    /** 解码失败抛 {@link IllegalArgumentException}（未知类型、尺寸非法）。 */
    public static ConsolePart read(FriendlyByteBuf buf) {
        int cell = buf.readByte();
        String id = buf.readUtf(TYPE_ID_MAX);
        int w = buf.readByte(), h = buf.readByte();
        String label = buf.readUtf(LABEL_MAX * 4);
        ConsolePartType type = ConsolePartTypes.byId(id);
        if (type == null) throw new IllegalArgumentException("unknown console part " + id);
        if (!ConsoleHit.validCell(cell) || !type.allowsSize(w, h)
                || !ConsolePanelParts.inBounds(ConsoleHit.cx(cell), ConsoleHit.cy(cell), w, h)) {
            throw new IllegalArgumentException("bad console part geometry " + id + " cell=" + cell + " " + w + "x" + h);
        }
        CompoundTag state = type.decodeState(buf);
        return new ConsolePart(cell, type, w, h, state, label);
    }

    @Override
    public String toString() {
        return type.id + "@" + cx() + "," + cy() + "(" + w + "x" + h + ")";
    }
}
