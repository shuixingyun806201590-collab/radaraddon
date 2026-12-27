package com.yourname.radaraddon.ai.ground.debris;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** Bounded, versioned visual snapshot. Reloading it never creates a server block entity or a weapon. */
public final class TurretDebrisSnapshot {
    public static final int MAX_PARTS = 5, MAX_BLOCKS = 4096, MAX_BYTES = 262144;
    public static final double MAX_RADIUS = 32;
    private static final long MAX_EXPANDED = MAX_BYTES * 8L;
    private final List<TurretDebrisPart> parts;
    private final double[] points;
    private final double radius;
    private final CompoundTag encoded;

    /** Local effects are optional. Never loosen packet/save validation or partially detach a rejected structure. */
    static TurretDebrisSnapshot tryCapture(List<TurretDebrisPart> parts) {
        try {
            return new TurretDebrisSnapshot(parts);
        } catch (IllegalArgumentException invalidGeometryOrSize) {
            return null;
        }
    }

    public TurretDebrisSnapshot(List<TurretDebrisPart> parts) {
        this(parts, null);
    }

    private TurretDebrisSnapshot(List<TurretDebrisPart> parts, CompoundTag source) {
        if (parts.isEmpty() || parts.size() > MAX_PARTS) throw new IllegalArgumentException("turret part count");
        int cells = 0;
        for (TurretDebrisPart part : parts) {
            validFrame(part);
            cells += part.cells().size();
        }
        if (cells == 0 || cells > MAX_BLOCKS) throw new IllegalArgumentException("turret cell count");
        // Bound the physics solver independently of the number of rendered blocks. Keep global extremes.
        int stride=(cells+479)/480;
        double[] sampled = new double[(480+6)*24];
        double[] extrema=new double[18];
        double[] limits={-1e9,-1e9,-1e9,-1e9,-1e9,-1e9};
        int ordinal=0;
        int i = 0;
        double r2 = 0;
        for (TurretDebrisPart part : parts) for (TurretDebrisCell cell : part.cells()) {
            if (cell.state().isAir() || Math.abs(cell.pos().getX()) > 64 || Math.abs(cell.pos().getY()) > 64
                    || Math.abs(cell.pos().getZ()) > 64) throw new IllegalArgumentException("turret cell");
            // Conservative voxel corners: the collision body includes the entire actual barrel and shell.
            boolean sample=ordinal++%stride==0;
            for (int corner = 0; corner < 8; corner++) {
                Vec3 p = part.point(Vec3.atLowerCornerOf(cell.pos()).add(corner & 1, (corner >> 1) & 1, (corner >> 2) & 1));
                if (!finite(p) || p.lengthSqr() > MAX_RADIUS * MAX_RADIUS) throw new IllegalArgumentException("turret radius");
                if(sample){sampled[i++] = p.x; sampled[i++] = p.y; sampled[i++] = p.z;}
                if(stride>1)for(int n=0;n<6;n++){
                    double v=(n<2?p.x:n<4?p.y:p.z)*(n%2==0?1:-1);
                    if(v>limits[n]){
                        limits[n]=v;extrema[3*n]=p.x;extrema[3*n+1]=p.y;extrema[3*n+2]=p.z;
                    }
                }
                r2 = Math.max(r2, p.lengthSqr());
            }
        }
        if(stride>1){System.arraycopy(extrema,0,sampled,i,18);i+=18;}
        points=java.util.Arrays.copyOf(sampled,i);
        radius = Math.sqrt(r2);
        // Repeated Copycat slots can exceed V1 even on a small hull. Try lossless V2
        // before dropping any optional data, and never send a palette the reader rejects.
        boolean local = source == null;
        boolean reserveSmoke = local || source.contains("HullSmokeUntil");
        boolean compact = parts.size() > 4 || cells > 256 || (!local && source.getInt("Version") == 2);
        CompoundTag tag = null;
        if (fitsExpanded(parts)) {
            if (!compact) tag = encode(parts, false, reserveSmoke);
            if (tag == null) tag = encode(parts, true, reserveSmoke);
        }
        if (local && tag == null) {
            // Rare all-unique skins. Bound visual data first, then fall back to bare
            // states if the geometry itself needs more room. No cells are discarded.
            parts = trimVisuals(parts, MAX_BYTES / 2);
            tag = encode(parts, true, true);
            if (tag == null) {
                parts = trimVisuals(parts, 0);
                tag = encode(parts, true, true);
            }
        }
        if (tag == null) throw new IllegalArgumentException("turret snapshot size");
        this.parts = List.copyOf(parts);
        encoded = tag;
    }

    public List<TurretDebrisPart> parts() { return parts; }
    public double[] points() { return points.clone(); }
    public double radius() { return radius; }
    public CompoundTag save() { return encoded.copy(); }

    private static boolean fitsExpanded(List<TurretDebrisPart> parts) {
        boolean fits = true;
        for (var part : parts) {
            long expanded = 0;
            for (var cell : part.cells()) {
                int size = cell.visual().sizeInBytes();
                if (size > MAX_BYTES) return false;
                expanded += size;
            }
            if (expanded > MAX_EXPANDED) fits = false;
        }
        return fits;
    }

    private static List<TurretDebrisPart> trimVisuals(List<TurretDebrisPart> parts, int remaining) {
        var result = new ArrayList<TurretDebrisPart>(parts.size());
        for (var part : parts) {
            var cells = new ArrayList<TurretDebrisCell>(part.cells().size());
            for (var cell : part.cells()) {
                int cost = cell.visual().isEmpty() ? 0 : cell.visual().sizeInBytes();
                if (remaining >= cost) {
                    remaining -= cost;
                    cells.add(cell);
                } else cells.add(new TurretDebrisCell(cell.pos(), cell.state(), null));
            }
            result.add(new TurretDebrisPart(part.origin(), part.x(), part.y(), part.z(), cells));
        }
        return result;
    }

    private static CompoundTag encode(List<TurretDebrisPart> parts, boolean compact, boolean reserveSmoke) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Version", compact?2:1);
        ListTag list = new ListTag();
        for (TurretDebrisPart part : parts) {
            CompoundTag p = new CompoundTag();
            p.put("Origin", vector(part.origin())); p.put("X", vector(part.x()));
            p.put("Y", vector(part.y())); p.put("Z", vector(part.z()));
            if(compact){
                var ids=new java.util.LinkedHashMap<CompoundTag,Integer>();
                long[] packed=new long[part.cells().size()];
                int n=0;
                for(var cell:part.cells()){
                    CompoundTag entry=new CompoundTag();
                    entry.put("State",NbtUtils.writeBlockState(cell.state()));
                    if(!cell.visual().isEmpty())entry.put("Visual",cell.visual().copy());
                    Integer key=ids.get(entry);
                    if(key==null){key=ids.size();ids.put(entry,key);}
                    var pos=cell.pos();
                    packed[n++]=((long)key<<24)|((pos.getX()+64)<<16)|((pos.getY()+64)<<8)|(pos.getZ()+64);
                }
                ListTag palette=new ListTag();palette.addAll(ids.keySet());
                p.put("Palette",palette);p.putLongArray("Blocks",packed);
                list.add(p);continue;
            }
            ListTag cells = new ListTag();
            for (TurretDebrisCell cell : part.cells()) {
                CompoundTag c = new CompoundTag();
                c.putLong("Pos", cell.pos().asLong()); c.put("State", NbtUtils.writeBlockState(cell.state()));
                if (!cell.visual().isEmpty()) c.put("Visual", cell.visual().copy());
                cells.add(c);
            }
            p.put("Cells", cells); list.add(p);
        }
        tag.put("Parts", list);
        // ThrownTurretEntity adds one long after constructing a new wreck.
        if (reserveSmoke) tag.putLong("HullSmokeUntil", 1L);
        if (bytes(tag) > MAX_BYTES) return null;
        if (reserveSmoke) tag.remove("HullSmokeUntil");
        return tag;
    }

    public static TurretDebrisSnapshot read(CompoundTag tag) {
        if (tag == null || (tag.getInt("Version") != 1 && tag.getInt("Version") != 2) || bytes(tag) > MAX_BYTES) throw new IllegalArgumentException("turret snapshot format");
        ListTag list = tag.getList("Parts", Tag.TAG_COMPOUND);
        if (list.isEmpty() || list.size() > MAX_PARTS) throw new IllegalArgumentException("turret part count");
        List<TurretDebrisPart> parts = new ArrayList<>();
        int count = 0;
        for (int i = 0; i < list.size(); i++) {
            CompoundTag p = list.getCompound(i);
            if(tag.getInt("Version")==2){
                long[] packed=p.getLongArray("Blocks");
                ListTag palette=p.getList("Palette",Tag.TAG_COMPOUND);
                count+=packed.length;
                if(count>MAX_BLOCKS || packed.length==0 || palette.isEmpty() || palette.size()>packed.length)
                    throw new IllegalArgumentException("wreck palette size");
                var entries=new ArrayList<TurretDebrisCell>();
                for(int j=0;j<palette.size();j++){
                    CompoundTag c=palette.getCompound(j);
                    entries.add(new TurretDebrisCell(BlockPos.ZERO,NbtUtils.readBlockState(
                            BuiltInRegistries.BLOCK.asLookup(),c.getCompound("State")),c.getCompound("Visual")));
                }
                List<TurretDebrisCell> data=new ArrayList<>();
                long expanded=0;
                for(long word:packed){
                    if((word>>>24)>=entries.size())throw new IllegalArgumentException("wreck palette index");
                    var item=entries.get((int)(word>>>24));
                    expanded+=item.visual().sizeInBytes();
                    if(expanded>MAX_EXPANDED)throw new IllegalArgumentException("wreck visual size");
                    var pos=new BlockPos((int)(word>>16&255)-64,(int)(word>>8&255)-64,(int)(word&255)-64);
                    data.add(new TurretDebrisCell(pos,item.state(),item.visual()));
                }
                parts.add(new TurretDebrisPart(vector(p,"Origin"),vector(p,"X"),vector(p,"Y"),vector(p,"Z"),data));
                continue;
            }
            ListTag cells = p.getList("Cells", Tag.TAG_COMPOUND);
            count += cells.size();
            if (count > MAX_BLOCKS) throw new IllegalArgumentException("turret cell count");
            List<TurretDebrisCell> data = new ArrayList<>();
            for (int j = 0; j < cells.size(); j++) {
                CompoundTag c = cells.getCompound(j);
                data.add(new TurretDebrisCell(BlockPos.of(c.getLong("Pos")),
                        NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), c.getCompound("State")), c.getCompound("Visual")));
            }
            parts.add(new TurretDebrisPart(vector(p, "Origin"), vector(p, "X"), vector(p, "Y"), vector(p, "Z"), data));
        }
        return new TurretDebrisSnapshot(parts, tag);
    }

    /** Explicit visual fields only. Item stacks, ForgeCaps, weapon state and storage never enter a wreck. */
    public static CompoundTag visualOnly(CompoundTag source) {
        CompoundTag result = new CompoundTag();
        if (source == null) return result;
        for (String key : new String[]{"id", "Material", "material_data", "EnableCT", "Connections", "Welds", "Facing",
                "OpenProgress", "OpenDirection", "HmgYaw", "HmgPitch", "aps_yaw", "aps_yaw_t"}) {
            Tag value = source.get(key);
            if (value != null) result.put(key, value.copy());
        }
        if(result.contains("material_data",Tag.TAG_COMPOUND)) {
            CompoundTag materials=result.getCompound("material_data");
            for(String key:List.copyOf(materials.getAllKeys())) {
                CompoundTag old=materials.getCompound(key),clean=new CompoundTag();
                if(old.contains("material",Tag.TAG_COMPOUND))clean.put("material",old.getCompound("material").copy());
                clean.putBoolean("enableCT",old.getBoolean("enableCT"));
                materials.put(key,clean);
            }
        }
        // Copycats' consumedItem is unnecessary for material rendering and is deliberately absent.
        return result;
    }

    private static void validFrame(TurretDebrisPart p) {
        if (!finite(p.origin()) || !finite(p.x()) || !finite(p.y()) || !finite(p.z()) || p.cells().isEmpty())
            throw new IllegalArgumentException("turret frame");
        for (Vec3 axis : List.of(p.x(), p.y(), p.z())) if (axis.length() < .25 || axis.length() > 4)
            throw new IllegalArgumentException("turret scale");
        Vec3 x = p.x().normalize(), y = p.y().normalize(), z = p.z().normalize();
        if (Math.abs(x.dot(y)) > .001 || Math.abs(x.dot(z)) > .001 || Math.abs(y.dot(z)) > .001 || x.cross(y).dot(z) < .999)
            throw new IllegalArgumentException("turret non-rigid frame");
    }

    public static boolean finite(Vec3 p) { return p != null && Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z); }
    private static ListTag vector(Vec3 p) {
        ListTag t = new ListTag(); t.add(DoubleTag.valueOf(p.x)); t.add(DoubleTag.valueOf(p.y)); t.add(DoubleTag.valueOf(p.z)); return t;
    }
    private static Vec3 vector(CompoundTag t, String key) {
        ListTag v = t.getList(key, Tag.TAG_DOUBLE);
        if (v.size() != 3) throw new IllegalArgumentException("turret vector");
        return new Vec3(v.getDouble(0), v.getDouble(1), v.getDouble(2));
    }
    private static int bytes(CompoundTag tag) {
        // StringTag.write logs/empties an overlong UTF string instead of propagating its exception; check the
        // native in-memory size first as well, so malformed visual NBT cannot evade the payload bound that way.
        if(tag.sizeInBytes()>MAX_BYTES)return MAX_BYTES+1;
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.write(tag, new DataOutputStream(bytes));
            return bytes.size();
        } catch (IOException e) { throw new IllegalArgumentException("turret snapshot serialization", e); }
    }
}
