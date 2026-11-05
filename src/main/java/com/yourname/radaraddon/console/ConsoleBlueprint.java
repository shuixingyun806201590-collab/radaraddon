package com.yourname.radaraddon.console;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * 一台操作台的"图纸"（PL-008 D6，TK-007 §17）：方块（面板/框架）、席位椅、每块面板的部件、线缆，全部<b>相对核心</b>，
 * 并记下作图时核心的朝向（{@link #coreFacing}）。三种来源归一到这里再交给 {@link ConsoleBuild} 放置：
 * 创造模板 JSON（{@link ConsoleTemplate}）、核心的"最近一次完好布局"快照、"布局记录"物品里的布局。
 * 纯数据，不碰世界；旋转按核心朝向差顺时针转（偏移、面板朝向、台面画面"上"一起转；部件格子与核心端口码是面内/朝向相对的，不变）。
 */
public final class ConsoleBlueprint {

    /** 方块种类（布局快照里按方块 ID 识别）。 */
    public enum Kind {
        WALL("console_panel_wall"), DESK("console_panel_desk"), SLANT("console_panel_slant"),
        FRAME("console_frame"), SEAT("console_seat");

        public final String path;

        Kind(String path) {
            this.path = path;
        }

        public boolean panel() {
            return this == WALL || this == DESK || this == SLANT;
        }

        public ConsoleNodeKind node() {
            return panel() ? ConsoleNodeKind.PANEL : this == FRAME ? ConsoleNodeKind.FRAME : ConsoleNodeKind.NONE;
        }

        @Nullable
        public ConsolePanelKind panelKind() {
            switch (this) {
                case WALL: return ConsolePanelKind.WALL;
                case DESK: return ConsolePanelKind.DESK;
                case SLANT: return ConsolePanelKind.SLANT;
                default: return null;
            }
        }

        @Nullable
        public static Kind byPath(String path) {
            for (Kind k : values()) if (k.path.equals(path)) return k;
            return null;
        }
    }

    /**
     * 一块方块。{@code dir}：竖板/斜台 = FACING（面法线）、台面 = ORIENTATION（画面"上"）、椅子 = FACING（坐下看的方向）、框架无（null）。
     * {@code parts} = 面板 NBT {@code Parts} 的副本（框架/椅子为空）。
     */
    public record Piece(int dx, int dy, int dz, Kind kind, @Nullable Direction dir, ListTag parts) {
        public Piece {
            parts = parts == null ? new ListTag() : parts;
        }

        /** 面板面法线（台面 = UP）。 */
        public Direction normal() {
            return kind == Kind.DESK ? Direction.UP : (dir == null ? Direction.NORTH : dir);
        }

        public boolean at(int x, int y, int z) {
            return dx == x && dy == y && dz == z;
        }
    }

    public final Direction coreFacing;
    public final List<Piece> blocks;
    public final List<Piece> seats;
    public final List<ConsoleCable> cables;

    public ConsoleBlueprint(Direction coreFacing, List<Piece> blocks, List<Piece> seats, List<ConsoleCable> cables) {
        this.coreFacing = coreFacing == null || !coreFacing.getAxis().isHorizontal() ? Direction.NORTH : coreFacing;
        this.blocks = Collections.unmodifiableList(new ArrayList<>(blocks));
        this.seats = Collections.unmodifiableList(new ArrayList<>(seats));
        this.cables = Collections.unmodifiableList(new ArrayList<>(cables));
    }

    public boolean isEmpty() {
        return blocks.isEmpty() && seats.isEmpty() && cables.isEmpty();
    }

    public int panelCount() {
        int n = 0;
        for (Piece p : blocks) if (p.kind.panel()) n++;
        return n;
    }

    public int frameCount() {
        int n = 0;
        for (Piece p : blocks) if (p.kind == Kind.FRAME) n++;
        return n;
    }

    public int partCount() {
        int n = 0;
        for (Piece p : blocks) n += p.parts.size();
        return n;
    }

    @Nullable
    public Piece blockAt(int x, int y, int z) {
        for (Piece p : blocks) if (p.at(x, y, z)) return p;
        return null;
    }

    // ------------------------------------------------------------------ 旋转

    /** 顺时针转多少个 90° 才能从 {@code from} 转到 {@code to}（自上看；水平方向）。 */
    public static int quarterTurns(Direction from, Direction to) {
        return Math.floorMod(to.get2DDataValue() - from.get2DDataValue(), 4);
    }

    public static Direction rotate(@Nullable Direction d, int turns) {
        if (d == null || !d.getAxis().isHorizontal()) return d;
        Direction r = d;
        for (int i = 0; i < (turns & 3); i++) r = r.getClockWise();
        return r;
    }

    /** 偏移 (x,z) 顺时针转 turns 个 90°（北 → 东：(x,z) → (−z,x)）。 */
    public static int[] rotateXZ(int x, int z, int turns) {
        int rx = x, rz = z;
        for (int i = 0; i < (turns & 3); i++) {
            int t = rx;
            rx = -rz;
            rz = t;
        }
        return new int[]{rx, rz};
    }

    /** 转到核心朝向为 {@code facing} 时的图纸（朝向相同返回自身）。 */
    public ConsoleBlueprint rotatedTo(Direction facing) {
        int turns = quarterTurns(coreFacing, facing);
        if (turns == 0) return this;
        List<Piece> b = new ArrayList<>();
        for (Piece p : blocks) b.add(rotate(p, turns));
        List<Piece> s = new ArrayList<>();
        for (Piece p : seats) s.add(rotate(p, turns));
        List<ConsoleCable> c = new ArrayList<>();
        for (ConsoleCable k : cables) c.add(new ConsoleCable(rotate(k.out(), turns), rotate(k.in(), turns), k.type()));
        return new ConsoleBlueprint(facing, b, s, c);
    }

    private static Piece rotate(Piece p, int turns) {
        int[] xz = rotateXZ(p.dx, p.dz, turns);
        return new Piece(xz[0], p.dy, xz[1], p.kind, rotate(p.dir, turns), p.parts.copy());
    }

    private static ConsoleCableEnd rotate(ConsoleCableEnd e, int turns) {
        if (e.core()) return e;
        int[] xz = rotateXZ(e.dx(), e.dz(), turns);
        return new ConsoleCableEnd(xz[0], e.dy(), xz[1], false, e.code(), e.port());
    }

    // ------------------------------------------------------------------ 布局 NBT（核心 Layout / 布局记录物品）

    /**
     * 核心 {@code Layout} 快照 → 图纸（TK-007 §11：{@code {V, Facing(b 2D), Time, Blocks[{DX,DY,DZ,S,Parts}], Cables, Seats[{DX,DY,DZ,F(b 2D)}](可缺)}}）。
     * 不认识的方块（不是 {@code radaraddon:console_*}）与坏线缆丢弃，计入 {@code warn}；空快照 → 空图纸。
     */
    public static ConsoleBlueprint fromLayout(@Nullable CompoundTag layout, @Nullable List<String> warn) {
        if (layout == null || layout.isEmpty()) return new ConsoleBlueprint(Direction.NORTH, List.of(), List.of(), List.of());
        Direction facing = from2D(layout.getByte("Facing"));
        List<Piece> blocks = new ArrayList<>();
        ListTag bl = layout.getList("Blocks", Tag.TAG_COMPOUND);
        for (int i = 0; i < bl.size(); i++) {
            CompoundTag b = bl.getCompound(i);
            CompoundTag s = b.getCompound("S");
            String name = s.getString("Name");
            Kind kind = name.startsWith("radaraddon:") ? Kind.byPath(name.substring("radaraddon:".length())) : null;
            if (kind == null || kind == Kind.SEAT) {
                if (warn != null) warn.add("block " + name + " ignored");
                continue;
            }
            CompoundTag props = s.getCompound("Properties");
            Direction dir = null;
            if (kind == Kind.DESK) dir = horizontal(props.getString("orientation"));
            else if (kind != Kind.FRAME) dir = horizontal(props.getString("facing"));
            if (!near(b)) {
                if (warn != null) warn.add("block too far from the core ignored");
                continue;
            }
            ListTag parts = kind.panel() ? b.getList("Parts", Tag.TAG_COMPOUND).copy() : new ListTag();
            blocks.add(new Piece(b.getInt("DX"), b.getInt("DY"), b.getInt("DZ"), kind, dir, parts));
        }
        List<Piece> seats = new ArrayList<>();
        ListTag sl = layout.getList("Seats", Tag.TAG_COMPOUND);
        for (int i = 0; i < sl.size(); i++) {
            CompoundTag t = sl.getCompound(i);
            if (!near(t)) continue;
            seats.add(new Piece(t.getInt("DX"), t.getInt("DY"), t.getInt("DZ"), Kind.SEAT, from2D(t.getByte("F")), null));
        }
        List<ConsoleCable> cables = new ArrayList<>();
        ListTag cl = layout.getList("Cables", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            ConsoleCable c = ConsoleCable.fromNbt(cl.getCompound(i));
            if (c == null) {
                if (warn != null) warn.add("cable " + i + " malformed");
                continue;
            }
            cables.add(c);
        }
        return new ConsoleBlueprint(facing, blocks, seats, cables);
    }

    /** 成员离核心 ≤ 64 步（TK-007 1.2）：更远的条目只可能来自手改的物品 NBT，不摆。 */
    private static boolean near(CompoundTag t) {
        int m = ConsoleMembers.MAX_DEPTH;
        return Math.abs(t.getInt("DX")) <= m && Math.abs(t.getInt("DY")) <= m && Math.abs(t.getInt("DZ")) <= m;
    }

    /** 席位条目（写进 {@code Layout.Seats}）。 */
    public static CompoundTag seatTag(int dx, int dy, int dz, Direction facing) {
        CompoundTag t = new CompoundTag();
        t.putInt("DX", dx);
        t.putInt("DY", dy);
        t.putInt("DZ", dz);
        t.putByte("F", (byte) (facing == null ? 2 : facing.get2DDataValue()));
        return t;
    }

    public static Direction from2D(int v) {
        switch (Math.floorMod(v, 4)) {
            case 0: return Direction.SOUTH;
            case 1: return Direction.WEST;
            case 3: return Direction.EAST;
            default: return Direction.NORTH;
        }
    }

    /** 小写方向名 → 水平方向；其他 → null。 */
    @Nullable
    public static Direction horizontal(@Nullable String name) {
        if (name == null) return null;
        switch (name) {
            case "north": return Direction.NORTH;
            case "south": return Direction.SOUTH;
            case "west": return Direction.WEST;
            case "east": return Direction.EAST;
            default: return null;
        }
    }

    public static String name(Direction d) {
        return d == null ? "" : d.name().toLowerCase(java.util.Locale.ROOT);
    }
}
