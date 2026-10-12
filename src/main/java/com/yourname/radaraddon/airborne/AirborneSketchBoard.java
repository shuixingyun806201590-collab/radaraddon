package com.yourname.radaraddon.airborne;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * 武器官 GPS 图示意笔迹：直线 / 箭头 / 圆 / 叉，红绿蓝。
 */
public final class AirborneSketchBoard {

    public static final byte LINE = 0;
    public static final byte ARROW = 1;
    public static final byte CIRCLE = 2;
    public static final byte CROSS = 3;

    public static final byte RED = 0;
    public static final byte GREEN = 1;
    public static final byte BLUE = 2;

    public static final int MAX = 48;
    public static final byte OP_ADD = 0;
    public static final byte OP_UNDO = 1;
    public static final byte OP_CLEAR = 2;

    public record Mark(byte type, byte color, float x0, float z0, float x1, float z1) {
        public Mark {
            if (type < LINE || type > CROSS) type = LINE;
            if (color < RED || color > BLUE) color = RED;
        }

        public void write(FriendlyByteBuf buf) {
            buf.writeByte(type);
            buf.writeByte(color);
            buf.writeFloat(x0);
            buf.writeFloat(z0);
            buf.writeFloat(x1);
            buf.writeFloat(z1);
        }

        public static Mark read(FriendlyByteBuf buf) {
            return new Mark(buf.readByte(), buf.readByte(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putByte("t", type);
            t.putByte("c", color);
            t.putFloat("x0", x0);
            t.putFloat("z0", z0);
            t.putFloat("x1", x1);
            t.putFloat("z1", z1);
            return t;
        }

        public static Mark load(CompoundTag t) {
            return new Mark(t.getByte("t"), t.getByte("c"),
                    t.getFloat("x0"), t.getFloat("z0"), t.getFloat("x1"), t.getFloat("z1"));
        }
    }

    private final List<Mark> marks = new ArrayList<>();

    public List<Mark> marks() {
        return marks;
    }

    public boolean add(Mark m) {
        if (m == null) return false;
        if (marks.size() >= MAX) marks.remove(0);
        marks.add(m);
        return true;
    }

    public boolean undo() {
        if (marks.isEmpty()) return false;
        marks.remove(marks.size() - 1);
        return true;
    }

    public boolean clear() {
        if (marks.isEmpty()) return false;
        marks.clear();
        return true;
    }

    public int fingerprint() {
        return marks.hashCode();
    }

    public void writeList(FriendlyByteBuf buf) {
        int n = Math.min(MAX, marks.size());
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) marks.get(i).write(buf);
    }

    public static List<Mark> readList(FriendlyByteBuf buf) {
        int n = Math.min(MAX, Math.max(0, buf.readVarInt()));
        List<Mark> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(Mark.read(buf));
        return out;
    }

    public void save(CompoundTag root) {
        ListTag list = new ListTag();
        for (Mark m : marks) list.add(m.save());
        root.put("fcr_ink", list);
    }

    public void load(CompoundTag root) {
        marks.clear();
        if (!root.contains("fcr_ink", Tag.TAG_LIST)) return;
        ListTag list = root.getList("fcr_ink", Tag.TAG_COMPOUND);
        int n = Math.min(MAX, list.size());
        for (int i = 0; i < n; i++) marks.add(Mark.load(list.getCompound(i)));
    }
}
