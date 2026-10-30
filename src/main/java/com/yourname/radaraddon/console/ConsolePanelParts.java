package com.yourname.radaraddon.console;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * 一块面板 4×4 格上的部件集合（面板 BE 的 {@code Parts}）。纯容器：放置规则（边界、占格冲突）、按格查找、NBT/网络编解码。
 * 台级上限（128 部件 / 6 CRT）不在这里，由 {@link ConsolePartCensus} 跨面板统计。
 */
public final class ConsolePanelParts {

    public static final int MAX_PARTS = ConsoleFaceFrame.CELLS * ConsoleFaceFrame.CELLS;

    private final List<ConsolePart> parts = new ArrayList<>();

    public List<ConsolePart> list() {
        return Collections.unmodifiableList(parts);
    }

    public int size() {
        return parts.size();
    }

    public boolean isEmpty() {
        return parts.isEmpty();
    }

    public void clear() {
        parts.clear();
    }

    public static boolean inBounds(int cx, int cy, int w, int h) {
        return cx >= 0 && cy >= 0 && w >= 1 && h >= 1
                && cx + w <= ConsoleFaceFrame.CELLS && cy + h <= ConsoleFaceFrame.CELLS;
    }

    /** 覆盖格子 (cx,cy) 的部件（多格部件任意一格都算）。 */
    @Nullable
    public ConsolePart at(int cx, int cy) {
        for (ConsolePart p : parts) if (p.covers(cx, cy)) return p;
        return null;
    }

    @Nullable
    public ConsolePart atCell(int cell) {
        return ConsoleHit.validCell(cell) ? at(ConsoleHit.cx(cell), ConsoleHit.cy(cell)) : null;
    }

    /** 左下格正好是 cell 的部件（操作包用 cell 定位时允许任意覆盖格，见 {@link #atCell}）。 */
    @Nullable
    public ConsolePart anchored(int cell) {
        for (ConsolePart p : parts) if (p.cell == cell) return p;
        return null;
    }

    /** 占格冲突、超出面板边界、尺寸不被类型允许 → false（TK-007 §2 "拒绝放置"）。 */
    public boolean canPlace(ConsolePartType type, int cx, int cy, int w, int h) {
        if (type == null || !type.allowsSize(w, h) || !inBounds(cx, cy, w, h)) return false;
        for (ConsolePart p : parts) if (p.overlaps(cx, cy, w, h)) return false;
        return true;
    }

    /** @return 放好的实例；不能放 → null */
    @Nullable
    public ConsolePart place(ConsolePartType type, int cx, int cy, int w, int h, @Nullable String label) {
        if (!canPlace(type, cx, cy, w, h)) return null;
        CompoundTag state = new CompoundTag();
        type.initState(state);
        if ("label".equals(type.id) || "annunciator".equals(type.id)) state.putString("Text", ConsolePartType.clampText(label));
        ConsolePart part = new ConsolePart(ConsoleHit.cell(cx, cy), type, w, h, state, label);
        parts.add(part);
        return part;
    }

    /** 拆下覆盖该格的部件。 */
    @Nullable
    public ConsolePart remove(int cx, int cy) {
        ConsolePart p = at(cx, cy);
        if (p != null) parts.remove(p);
        return p;
    }

    /** 整体替换（客户端收全量同步）。 */
    public void replaceAll(List<ConsolePart> fresh) {
        parts.clear();
        for (ConsolePart p : fresh) {
            if (p != null && canPlace(p.type, p.cx(), p.cy(), p.w, p.h)) parts.add(p);
        }
    }

    // ------------------------------------------------------------------ NBT

    public ListTag toNbt() {
        ListTag list = new ListTag();
        for (ConsolePart p : parts) list.add(p.toNbt());
        return list;
    }

    /**
     * 读档：未注册类型 / 坏几何 / 占格冲突的条目丢弃并经 {@code warn} 报告一次（调用方做 warnOnce），不崩（TK-007 §3.7）。
     */
    public void fromNbt(@Nullable ListTag list, @Nullable Consumer<String> warn) {
        parts.clear();
        if (list == null) return;
        for (int i = 0; i < list.size(); i++) {
            Tag raw = list.get(i);
            if (!(raw instanceof CompoundTag t)) continue;
            ConsolePart p = ConsolePart.fromNbt(t);
            if (p == null) {
                if (warn != null) warn.accept("part type=" + t.getString("Type") + " cell=" + t.getByte("Cell") + " dropped");
                continue;
            }
            if (!canPlace(p.type, p.cx(), p.cy(), p.w, p.h)) {
                if (warn != null) warn.accept("part " + p + " overlaps, dropped");
                continue;
            }
            parts.add(p);
        }
    }

    // ------------------------------------------------------------------ 网络

    public void write(FriendlyByteBuf buf) {
        int n = Math.min(parts.size(), MAX_PARTS);
        buf.writeByte(n);
        for (int i = 0; i < n; i++) parts.get(i).write(buf);
    }

    /** 超过 16 个 / 非法部件 → {@link IllegalArgumentException}。 */
    public static List<ConsolePart> read(FriendlyByteBuf buf) {
        int n = buf.readByte();
        if (n < 0 || n > MAX_PARTS) throw new IllegalArgumentException("console part count " + n);
        List<ConsolePart> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(ConsolePart.read(buf));
        return out;
    }
}
