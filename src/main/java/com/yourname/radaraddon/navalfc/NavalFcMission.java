package com.yourname.radaraddon.navalfc;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** 舰载射击计划。服务端权威。 */
public final class NavalFcMission {

    public static final byte EDIT = 0;
    public static final byte ACTIVE = 1;
    public static final byte PAUSED = 2;
    public static final byte DONE = 3;

    public static final byte LEG_PLAN = 0;
    public static final byte LEG_AIR = 1;
    public static final byte LEG_HIT = 2;

    public static final int MAX_MISSIONS = 4;
    public static final int MAX_LEGS = 24;
    public static final int MAX_QTY = 64;
    public static final String ANY_SHELL = "*";
    public static final byte PATTERN_POINT = 0;
    /** 覆盖：A–B 方框内逐格铺满。 */
    public static final byte PATTERN_BOX = 1;
    /** 真徐进：从 A 挨个炸到 B。 */
    public static final byte PATTERN_CREEP = 2;

    public byte id;
    public byte status = EDIT;
    public boolean autoFire;
    public final List<Leg> legs = new ArrayList<>();
    /** 齐射次数（每发间隔 intervalTicks）。 */
    public int qty = 1;
    public int intervalTicks = 10;
    public int delayTicks;
    public boolean creeping;
    public Vec3 aimB = Vec3.ZERO;
    public int fired;
    public int waitTicks;
    public boolean armed;
    /** true=齐射（所选管同时打），false=顺序（一管一发）。 */
    public boolean salvo = true;
    /** 顺序模式管与管之间的间隔。 */
    public int staggerTicks = 20;
    public byte rippleIndex;
    /** 空=该炮组全部管。 */
    public final List<BlockPos> pylons = new ArrayList<>();
    /** {@link #PATTERN_POINT} / {@link #PATTERN_BOX} / {@link #PATTERN_CREEP}。 */
    public byte pattern = PATTERN_POINT;

    public NavalFcMission() {}

    public NavalFcMission(byte id) {
        this.id = id;
    }

    public int plannedCount() {
        int n = 0;
        for (Leg l : legs) if (l.state == LEG_PLAN) n++;
        return n;
    }

    @Nullable
    public Leg nextPlanned() {
        for (Leg l : legs) {
            if (l.state == LEG_PLAN) return l;
        }
        return null;
    }

    @Nullable
    public Leg findByBank(BlockPos bank) {
        if (bank == null) return null;
        for (Leg l : legs) {
            if (bank.equals(l.bank)) return l;
        }
        return null;
    }

    public boolean usesBank(BlockPos bank) {
        return findByBank(bank) != null;
    }

    public boolean needsB() {
        return pattern == PATTERN_BOX || pattern == PATTERN_CREEP;
    }

    public void setPattern(byte p) {
        if (p != PATTERN_BOX && p != PATTERN_CREEP) p = PATTERN_POINT;
        pattern = p;
        creeping = needsB();
        if (!creeping) aimB = Vec3.ZERO;
    }

    public Vec3 creepAim(Vec3 a) {
        return patternAim(a);
    }

    public Vec3 patternAim(Vec3 a) {
        if (a == null) a = Vec3.ZERO;
        if (!needsB() || aimB == null || aimB.lengthSqr() < 1 || qty <= 1) return a;
        if (pattern == PATTERN_CREEP) {
            double t = Mth.clamp(fired / (double) Math.max(1, qty - 1), 0, 1);
            return a.lerp(aimB, t);
        }
        return boxCell(a, aimB, fired, qty);
    }

    public static Vec3 boxCell(Vec3 a, Vec3 b, int index, int qty) {
        if (a == null) a = Vec3.ZERO;
        if (b == null) return a;
        int n = Math.max(1, qty);
        int cols = Math.max(1, (int) Math.ceil(Math.sqrt(n)));
        int rows = Math.max(1, (n + cols - 1) / cols);
        int i = Math.floorMod(Math.max(0, index), n);
        int c = i % cols;
        int r = i / cols;
        double u = (c + 0.5) / cols;
        double v = rows <= 1 ? 0.0 : ((r + 0.5) / rows - 0.5);
        double dx = b.x - a.x;
        double dz = b.z - a.z;
        double len = Math.hypot(dx, dz);
        if (len < 1) return a;
        double nx = -dz / len;
        double nz = dx / len;
        double halfW = Math.max(16.0, len * 0.08);
        double y = a.y + (b.y - a.y) * u;
        return new Vec3(a.x + dx * u + nx * v * 2 * halfW, y, a.z + dz * u + nz * v * 2 * halfW);
    }

    public void refreshDone() {
        if (armed && fired < Math.max(1, qty) && (status == ACTIVE || status == PAUSED)) return;
        if (legs.isEmpty()) {
            if (status == ACTIVE && !armed) status = EDIT;
            return;
        }
        if (plannedCount() == 0 && status == ACTIVE) {
            boolean anyAir = false;
            for (Leg l : legs) {
                if (l.state == LEG_AIR) {
                    anyAir = true;
                    break;
                }
            }
            if (!anyAir) status = DONE;
        }
    }

    public boolean pylonOn(BlockPos p) {
        if (p == null || BlockPos.ZERO.equals(p)) return false;
        if (pylons.isEmpty()) return true;
        for (BlockPos s : pylons) {
            if (p.equals(s)) return true;
        }
        return false;
    }

    public void togglePylon(BlockPos p, List<BlockPos> known) {
        if (p == null || BlockPos.ZERO.equals(p)) return;
        // 空表=全管点亮。第一次点某管 → 只留这一管；再点则加减。
        if (pylons.isEmpty()) {
            pylons.add(p.immutable());
            return;
        }
        boolean removed = pylons.removeIf(p::equals);
        if (!removed && pylons.size() < NavalFcPylonView.MAX) {
            pylons.add(p.immutable());
        }
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putByte("id", id);
        t.putByte("st", status);
        t.putBoolean("auto", autoFire);
        t.putByte("qty", (byte) qty);
        t.putShort("intv", (short) intervalTicks);
        t.putShort("dly", (short) delayTicks);
        t.putBoolean("creep", creeping);
        t.putDouble("bx", aimB == null ? 0 : aimB.x);
        t.putDouble("by", aimB == null ? 0 : aimB.y);
        t.putDouble("bz", aimB == null ? 0 : aimB.z);
        t.putByte("fired", (byte) fired);
        t.putBoolean("salvo", salvo);
        t.putShort("stg", (short) staggerTicks);
        ListTag py = new ListTag();
        for (BlockPos p : pylons) {
            CompoundTag q = new CompoundTag();
            q.putInt("x", p.getX());
            q.putInt("y", p.getY());
            q.putInt("z", p.getZ());
            py.add(q);
        }
        t.put("pyl", py);
        t.putByte("pat", pattern);
        ListTag list = new ListTag();
        for (Leg l : legs) list.add(l.save());
        t.put("legs", list);
        return t;
    }

    public static NavalFcMission load(CompoundTag t) {
        NavalFcMission m = new NavalFcMission(t.getByte("id"));
        m.status = t.getByte("st");
        m.autoFire = t.getBoolean("auto");
        m.qty = t.contains("qty") ? Mth.clamp(t.getByte("qty") & 0xFF, 1, MAX_QTY) : 1;
        if (t.contains("intv")) m.intervalTicks = Math.max(1, t.getShort("intv"));
        m.delayTicks = Math.max(0, t.getShort("dly"));
        m.creeping = t.getBoolean("creep");
        if (t.contains("pat")) {
            m.setPattern(t.getByte("pat"));
        } else if (m.creeping) {
            m.setPattern(PATTERN_BOX);
        }
        m.aimB = new Vec3(t.getDouble("bx"), t.getDouble("by"), t.getDouble("bz"));
        m.fired = t.getByte("fired");
        m.armed = false;
        m.waitTicks = m.delayTicks;
        ListTag list = t.getList("legs", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && m.legs.size() < MAX_LEGS; i++) {
            Leg l = Leg.load(list.getCompound(i));
            if (l.state == LEG_AIR) l.state = LEG_PLAN;
            l.munitionId = 0;
            m.legs.add(l);
        }
        if (t.contains("salvo")) m.salvo = t.getBoolean("salvo");
        if (t.contains("stg")) m.staggerTicks = Math.max(0, t.getShort("stg"));
        ListTag py = t.getList("pyl", Tag.TAG_COMPOUND);
        for (int i = 0; i < py.size() && m.pylons.size() < NavalFcPylonView.MAX; i++) {
            CompoundTag q = py.getCompound(i);
            m.pylons.add(new BlockPos(q.getInt("x"), q.getInt("y"), q.getInt("z")));
        }
        m.refreshDone();
        return m;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(id);
        buf.writeByte(status);
        buf.writeBoolean(autoFire);
        buf.writeByte(Math.min(MAX_LEGS, legs.size()));
        for (int i = 0; i < legs.size() && i < MAX_LEGS; i++) legs.get(i).encode(buf);
        buf.writeByte(Mth.clamp(qty, 1, MAX_QTY));
        buf.writeShort(Mth.clamp(intervalTicks, 1, 400));
        buf.writeShort(Mth.clamp(delayTicks, 0, 1200));
        buf.writeBoolean(creeping);
        buf.writeDouble(aimB == null ? 0 : aimB.x);
        buf.writeDouble(aimB == null ? 0 : aimB.y);
        buf.writeDouble(aimB == null ? 0 : aimB.z);
        buf.writeByte(Mth.clamp(fired, 0, MAX_QTY));
        buf.writeShort(Mth.clamp(waitTicks, 0, 1200));
        buf.writeBoolean(armed);
        buf.writeBoolean(salvo);
        buf.writeShort(Mth.clamp(staggerTicks, 0, 400));
        buf.writeByte(rippleIndex);
        int pn = Math.min(NavalFcPylonView.MAX, pylons.size());
        buf.writeByte(pn);
        for (int i = 0; i < pn; i++) buf.writeBlockPos(pylons.get(i));
        buf.writeByte(pattern);
    }

    public static NavalFcMission decode(FriendlyByteBuf buf) {
        NavalFcMission m = new NavalFcMission(buf.readByte());
        m.status = buf.readByte();
        m.autoFire = buf.readBoolean();
        int n = buf.readUnsignedByte();
        int lim = Math.min(MAX_LEGS, n);
        for (int i = 0; i < lim; i++) m.legs.add(Leg.decode(buf));
        for (int i = lim; i < n; i++) Leg.decode(buf);
        m.qty = Mth.clamp(buf.readUnsignedByte(), 1, MAX_QTY);
        m.intervalTicks = Math.max(1, buf.readShort());
        m.delayTicks = Math.max(0, buf.readShort());
        m.creeping = buf.readBoolean();
        m.aimB = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        m.fired = Mth.clamp(buf.readUnsignedByte(), 0, MAX_QTY);
        m.waitTicks = Math.max(0, buf.readShort());
        m.armed = buf.readBoolean();
        m.salvo = buf.readBoolean();
        m.staggerTicks = Math.max(0, buf.readShort());
        m.rippleIndex = buf.readByte();
        int pn = buf.readUnsignedByte();
        int plim = Math.min(NavalFcPylonView.MAX, pn);
        for (int i = 0; i < plim; i++) m.pylons.add(buf.readBlockPos());
        for (int i = plim; i < pn; i++) buf.readBlockPos();
        m.setPattern(buf.readByte());
        return m;
    }

    public static final class Leg {
        public BlockPos bank = BlockPos.ZERO;
        public String shell = ANY_SHELL;
        public Vec3 aim = Vec3.ZERO;
        public long shipId;
        public byte state;
        public int munitionId;
        public Vec3 munPos = Vec3.ZERO;
        public float etaSec;
        public boolean green;
        public boolean maxRange;
        public String status = "";
        public int fireTick = -1;
        public int expireTick = -1;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("bx", bank.getX());
            t.putInt("by", bank.getY());
            t.putInt("bz", bank.getZ());
            t.putString("sh", shell == null ? ANY_SHELL : shell);
            t.putDouble("ax", aim.x);
            t.putDouble("ay", aim.y);
            t.putDouble("az", aim.z);
            t.putLong("sid", shipId);
            t.putByte("st", state == LEG_AIR ? LEG_PLAN : state);
            return t;
        }

        public static Leg load(CompoundTag t) {
            Leg l = new Leg();
            l.bank = new BlockPos(t.getInt("bx"), t.getInt("by"), t.getInt("bz"));
            l.shell = t.getString("sh");
            if (l.shell == null || l.shell.isEmpty()) l.shell = ANY_SHELL;
            l.aim = new Vec3(t.getDouble("ax"), t.getDouble("ay"), t.getDouble("az"));
            l.shipId = t.getLong("sid");
            l.state = t.getByte("st");
            return l;
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(bank);
            buf.writeUtf(shell == null ? ANY_SHELL : shell, 64);
            buf.writeDouble(aim.x);
            buf.writeDouble(aim.y);
            buf.writeDouble(aim.z);
            buf.writeLong(shipId);
            buf.writeByte(state);
            buf.writeVarInt(munitionId);
            buf.writeDouble(munPos.x);
            buf.writeDouble(munPos.y);
            buf.writeDouble(munPos.z);
            buf.writeFloat(etaSec);
            buf.writeBoolean(green);
            buf.writeBoolean(maxRange);
            buf.writeUtf(status == null ? "" : status, 48);
        }

        public static Leg decode(FriendlyByteBuf buf) {
            Leg l = new Leg();
            l.bank = buf.readBlockPos();
            l.shell = buf.readUtf(64);
            l.aim = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            l.shipId = buf.readLong();
            l.state = buf.readByte();
            l.munitionId = buf.readVarInt();
            l.munPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            l.etaSec = buf.readFloat();
            l.green = buf.readBoolean();
            l.maxRange = buf.readBoolean();
            l.status = buf.readUtf(48);
            return l;
        }
    }
}
