package com.yourname.radaraddon.blueprint;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * 船坞图纸标注（俯视/侧视）：折线笔迹、圆圈、短字、橡皮。
 * 坐标为预览像素空间 0..PREVIEW_W / 0..PREVIEW_H。
 */
public final class BlueprintSchematicNotes {

    public static final int MAX_STROKES = 96;
    public static final int MAX_POINTS = 48;
    public static final int MAX_TEXT = 24;
    public static final int MAX_BYTES = 12_000;

    public static final int VIEW_TOP = 0;
    public static final int VIEW_SIDE = 1;

    public static final int TOOL_PEN = 0;
    public static final int TOOL_CIRCLE = 1;
    public static final int TOOL_TEXT = 2;
    public static final int TOOL_ERASE = 3;

    /** 8 色：红橙黄绿蓝紫黑白 */
    public static final int[] PALETTE = {
            0xFFE53935, 0xFFFF9800, 0xFFFDD835, 0xFF43A047,
            0xFF1E88E5, 0xFF8E24AA, 0xFF212121, 0xFFF5F5F5
    };

    public final List<Stroke> strokes = new ArrayList<>();

    public static final class Stroke {
        public byte view;
        public byte tool;
        public byte color;
        public final List<short[]> points = new ArrayList<>(); // {x,y}
        public String text = "";

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putByte("v", view);
            t.putByte("t", tool);
            t.putByte("c", color);
            if (text != null && !text.isEmpty()) t.putString("s", text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) : text);
            int n = Math.min(MAX_POINTS, points.size());
            int[] xy = new int[n * 2];
            for (int i = 0; i < n; i++) {
                short[] p = points.get(i);
                xy[i * 2] = p[0] & 0xFFFF;
                xy[i * 2 + 1] = p[1] & 0xFFFF;
            }
            t.putIntArray("p", xy);
            return t;
        }

        public static Stroke load(CompoundTag t) {
            if (t == null) return null;
            Stroke s = new Stroke();
            s.view = t.getByte("v");
            s.tool = t.getByte("t");
            s.color = (byte) (t.getByte("c") & 7);
            s.text = t.contains("s") ? t.getString("s") : "";
            int[] xy = t.getIntArray("p");
            for (int i = 0; i + 1 < xy.length && s.points.size() < MAX_POINTS; i += 2) {
                s.points.add(new short[]{(short) xy[i], (short) xy[i + 1]});
            }
            return s;
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        int n = Math.min(MAX_STROKES, strokes.size());
        for (int i = 0; i < n; i++) list.add(strokes.get(i).save());
        tag.put("strokes", list);
        return tag;
    }

    public static BlueprintSchematicNotes load(CompoundTag tag) {
        BlueprintSchematicNotes notes = new BlueprintSchematicNotes();
        if (tag == null || tag.isEmpty()) return notes;
        ListTag list = tag.getList("strokes", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && notes.strokes.size() < MAX_STROKES; i++) {
            Stroke s = Stroke.load(list.getCompound(i));
            if (s != null && !s.points.isEmpty()) notes.strokes.add(s);
        }
        return notes;
    }

    public boolean isEmpty() {
        return strokes.isEmpty();
    }

    public void clear() {
        strokes.clear();
    }

    public void addStroke(Stroke s) {
        if (s == null || s.points.isEmpty()) return;
        if (s.tool == TOOL_ERASE) {
            eraseNear(s);
            return;
        }
        while (strokes.size() >= MAX_STROKES) strokes.remove(0);
        strokes.add(s);
    }

    /** 橡皮：删掉与轨迹接近的笔迹 */
    public void eraseNear(Stroke eraser) {
        if (eraser == null || eraser.points.isEmpty()) return;
        float r2 = 7.5f * 7.5f;
        Iterator<Stroke> it = strokes.iterator();
        while (it.hasNext()) {
            Stroke s = it.next();
            if (s.view != eraser.view) continue;
            boolean hit = false;
            outer:
            for (short[] ep : eraser.points) {
                for (short[] p : s.points) {
                    float dx = (ep[0] & 0xFFFF) - (p[0] & 0xFFFF);
                    float dy = (ep[1] & 0xFFFF) - (p[1] & 0xFFFF);
                    if (dx * dx + dy * dy <= r2) {
                        hit = true;
                        break outer;
                    }
                }
                // 字条：整块命中
                if (s.tool == TOOL_TEXT && !s.points.isEmpty()) {
                    short[] a = s.points.get(0);
                    float dx = (ep[0] & 0xFFFF) - (a[0] & 0xFFFF);
                    float dy = (ep[1] & 0xFFFF) - (a[1] & 0xFFFF);
                    if (dx * dx + dy * dy <= 14f * 14f) {
                        hit = true;
                        break;
                    }
                }
            }
            if (hit) it.remove();
        }
    }

    /** 撤销最后一笔（非橡皮操作留下的笔迹）。 */
    public boolean undoLast() {
        if (strokes.isEmpty()) return false;
        strokes.remove(strokes.size() - 1);
        return true;
    }

    public byte[] toCompressedBytes() {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(256);
            DataOutputStream dos = new DataOutputStream(bos);
            int n = Math.min(MAX_STROKES, strokes.size());
            dos.writeShort(n);
            for (int i = 0; i < n; i++) {
                Stroke s = strokes.get(i);
                dos.writeByte(s.view);
                dos.writeByte(s.tool);
                dos.writeByte(s.color);
                String tx = s.text == null ? "" : s.text;
                if (tx.length() > MAX_TEXT) tx = tx.substring(0, MAX_TEXT);
                dos.writeUTF(tx);
                int pn = Math.min(MAX_POINTS, s.points.size());
                dos.writeByte(pn);
                for (int j = 0; j < pn; j++) {
                    short[] p = s.points.get(j);
                    dos.writeShort(p[0]);
                    dos.writeShort(p[1]);
                }
            }
            dos.flush();
            byte[] raw = bos.toByteArray();
            Deflater def = new Deflater(Deflater.BEST_SPEED);
            def.setInput(raw);
            def.finish();
            ByteArrayOutputStream packed = new ByteArrayOutputStream(raw.length / 2 + 32);
            byte[] chunk = new byte[512];
            while (!def.finished()) {
                int k = def.deflate(chunk);
                if (k > 0) packed.write(chunk, 0, k);
                else break;
            }
            def.end();
            byte[] out = packed.toByteArray();
            if (out.length > MAX_BYTES) {
                while (strokes.size() > 1 && out.length > MAX_BYTES) {
                    strokes.remove(0);
                    return toCompressedBytes();
                }
                return new byte[0];
            }
            return out;
        } catch (Exception e) {
            return new byte[0];
        }
    }

    public static BlueprintSchematicNotes fromCompressedBytes(byte[] packed) {
        BlueprintSchematicNotes notes = new BlueprintSchematicNotes();
        if (packed == null || packed.length == 0) return notes;
        try {
            Inflater inf = new Inflater();
            inf.setInput(packed);
            byte[] raw = new byte[MAX_BYTES * 2];
            int n = inf.inflate(raw);
            inf.end();
            if (n <= 0) return notes;
            DataInputStream dis = new DataInputStream(new ByteArrayInputStream(raw, 0, n));
            int count = dis.readUnsignedShort();
            for (int i = 0; i < count && notes.strokes.size() < MAX_STROKES; i++) {
                Stroke s = new Stroke();
                s.view = dis.readByte();
                s.tool = dis.readByte();
                s.color = (byte) (dis.readByte() & 7);
                s.text = dis.readUTF();
                int pn = dis.readUnsignedByte();
                for (int j = 0; j < pn && j < MAX_POINTS; j++) {
                    s.points.add(new short[]{dis.readShort(), dis.readShort()});
                }
                if (!s.points.isEmpty()) notes.strokes.add(s);
            }
        } catch (Exception ignored) {
        }
        return notes;
    }

    public void writeNet(FriendlyByteBuf buf) {
        byte[] data = toCompressedBytes();
        buf.writeVarInt(data.length);
        if (data.length > 0) buf.writeBytes(data);
    }

    public static BlueprintSchematicNotes readNet(FriendlyByteBuf buf) {
        int len = buf.readVarInt();
        if (len <= 0 || len > MAX_BYTES + 512) return new BlueprintSchematicNotes();
        byte[] data = new byte[len];
        buf.readBytes(data);
        return fromCompressedBytes(data);
    }

    public BlueprintSchematicNotes copy() {
        return fromCompressedBytes(toCompressedBytes());
    }
}
