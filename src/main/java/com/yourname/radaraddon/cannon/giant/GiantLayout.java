package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * ROT-2b: what a formed giant rotary cannon is made of, in its own grid (see {@link GiantFrame}); stored in the master casing
 * (cell (0,0,0)) and synced to clients for drawing. Built from a successful {@link GiantScan}. Top-level class.
 */
public final class GiantLayout {
    public final Direction forward;
    /** Feeder index into GiantRules.FEED_CELLS / FEED_DEG. */
    public final int feeder;
    /** Bit i = a power input in GiantRules.CORNERS[i]. */
    public final int drives;
    /** Mount adapter layer z, or -1. */
    public final int adapterZ;
    public final int spine;
    /** Bit (i - 1) = section z = -i is a clamp spine. */
    public final long clamps;
    public final List<GiantColumn> columns;
    /** A CBC cannon_mount was under the adapter when formed (P2 uses it; P1 still drives through the shafts). */
    public final boolean mounted;

    public GiantLayout(Direction forward, int feeder, int drives, int adapterZ, int spine, long clamps, List<GiantColumn> columns, boolean mounted) {
        this.forward = forward;
        this.feeder = feeder;
        this.drives = drives;
        this.adapterZ = adapterZ;
        this.spine = spine;
        this.clamps = clamps;
        this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
        this.mounted = mounted;
    }

    /** The same gun facing another way (everything else is gun-local). */
    public GiantLayout withForward(Direction f) {
        return f == forward ? this : new GiantLayout(f, feeder, drives, adapterZ, spine, clamps, columns, mounted);
    }

    public GiantFrame frame(BlockPos master) {
        return new GiantFrame(master, forward);
    }

    public int feedDeg() {
        return GiantRules.FEED_DEG[feeder];
    }

    public boolean hasDrive(int corner) {
        return (drives >> corner & 1) != 0;
    }

    public boolean clampAt(int section) {
        return section >= 1 && section <= 64 && (clamps >> (section - 1) & 1L) != 0;
    }

    public int longest() {
        int n = 0;
        for (GiantColumn c : columns) n = Math.max(n, c.length());
        return n;
    }

    /** Every cell this gun owns (loader, drives, spine, barrels, feeder, adapter): what forming changed. */
    public List<GiantCell> cells() {
        List<GiantCell> out = new ArrayList<>();
        for (int x = -1; x <= 1; x++)
            for (int y = -1; y <= 1; y++)
                for (int z = 0; z < GiantRules.RL; z++) out.add(new GiantCell(x, y, z));
        for (int i = 1; i <= spine; i++) out.add(new GiantCell(0, 0, -i));
        for (GiantColumn c : columns)
            for (int i = 1; i <= c.length(); i++) out.add(new GiantCell(GiantRules.SLOTS[c.slot()][0], GiantRules.SLOTS[c.slot()][1], -i));
        out.add(GiantRules.FEED_CELLS[feeder]);
        if (adapterZ >= 0) out.add(new GiantCell(0, GiantRules.ADAPTER_CY, adapterZ));
        return out;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putByte("Forward", (byte) forward.get3DDataValue());
        t.putByte("Feeder", (byte) feeder);
        t.putByte("Drives", (byte) drives);
        t.putByte("AdapterZ", (byte) adapterZ);
        t.putShort("Spine", (short) spine);
        t.putLong("Clamps", clamps);
        t.putBoolean("Mounted", mounted);
        ListTag cols = new ListTag();
        for (GiantColumn c : columns) {
            CompoundTag ct = new CompoundTag();
            ct.putByte("Slot", (byte) c.slot());
            ct.putByte("Kind", (byte) c.kind());
            ct.putShort("Length", (short) c.length());
            ct.putString("Barrel", c.barrel().toString());
            cols.add(ct);
        }
        t.put("Columns", cols);
        return t;
    }

    public static GiantLayout load(CompoundTag t) {
        List<GiantColumn> cols = new ArrayList<>();
        for (Tag x : t.getList("Columns", Tag.TAG_COMPOUND)) {
            CompoundTag ct = (CompoundTag) x;
            ResourceLocation id = ResourceLocation.tryParse(ct.getString("Barrel"));
            cols.add(new GiantColumn(ct.getByte("Slot"), ct.getByte("Kind"), ct.getShort("Length"), id == null ? new ResourceLocation("minecraft", "air") : id));
        }
        Direction f = Direction.from3DDataValue(t.getByte("Forward"));
        if (f.getAxis().isVertical()) f = Direction.NORTH;
        return new GiantLayout(f, Math.floorMod(t.getByte("Feeder"), 4), t.getByte("Drives") & 15, t.getByte("AdapterZ"), t.getShort("Spine"),
                t.getLong("Clamps"), cols, t.getBoolean("Mounted"));
    }
}
