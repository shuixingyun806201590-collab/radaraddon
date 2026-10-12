package com.yourname.radaraddon.airborne;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** 精确制导（JDAM / 航弹 / 巡航 / AGM / ARM）攻击任务。服务端权威，S2C 同步同一结构。 */
public final class AirbornePgMission {

    public static final byte TYPE_PG = 1;
    public static final byte EDIT = 0;
    public static final byte ACTIVE = 1;
    public static final byte PAUSED = 2;
    public static final byte DONE = 3;

    public static final byte LEG_PLAN = 0;
    public static final byte LEG_AIR = 1;
    public static final byte LEG_HIT = 2;

    public static final int MAX_MISSIONS = 4;
    public static final int MAX_LEGS = 24;

    public byte id;
    public byte status = EDIT;
    public boolean autoDrop;
    public final List<Leg> legs = new ArrayList<>();

    public AirbornePgMission() {}

    public AirbornePgMission(byte id) {
        this.id = id;
    }

    public int plannedCount() {
        int n = 0;
        for (Leg l : legs) if (l.state == LEG_PLAN) n++;
        return n;
    }

    public int releasedCount() {
        int n = 0;
        for (Leg l : legs) if (l.state != LEG_PLAN) n++;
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
    public Leg nextInRing() {
        for (Leg l : legs) {
            if (l.state == LEG_PLAN && l.inRing) return l;
        }
        return null;
    }

    @Nullable
    public Leg findByRack(BlockPos rack) {
        if (rack == null) return null;
        for (Leg l : legs) {
            if (rack.equals(l.rack)) return l;
        }
        return null;
    }

    public boolean usesRack(BlockPos rack) {
        return findByRack(rack) != null;
    }

    public void refreshDone() {
        if (legs.isEmpty()) {
            if (status == ACTIVE) status = EDIT;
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

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putByte("id", id);
        t.putByte("st", status);
        t.putBoolean("auto", autoDrop);
        ListTag list = new ListTag();
        for (Leg l : legs) list.add(l.save());
        t.put("legs", list);
        return t;
    }

    public static AirbornePgMission load(CompoundTag t) {
        AirbornePgMission m = new AirbornePgMission(t.getByte("id"));
        m.status = t.getByte("st");
        m.autoDrop = t.getBoolean("auto");
        ListTag list = t.getList("legs", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && m.legs.size() < MAX_LEGS; i++) {
            Leg l = Leg.load(list.getCompound(i));
            if (l.state == LEG_AIR) l.state = LEG_HIT;
            l.munitionId = 0;
            m.legs.add(l);
        }
        m.refreshDone();
        return m;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeByte(id);
        buf.writeByte(status);
        buf.writeBoolean(autoDrop);
        buf.writeByte(Math.min(MAX_LEGS, legs.size()));
        for (int i = 0; i < legs.size() && i < MAX_LEGS; i++) legs.get(i).encode(buf);
    }

    public static AirbornePgMission decode(FriendlyByteBuf buf) {
        AirbornePgMission m = new AirbornePgMission(buf.readByte());
        m.status = buf.readByte();
        m.autoDrop = buf.readBoolean();
        int n = buf.readUnsignedByte();
        int lim = Math.min(MAX_LEGS, n);
        for (int i = 0; i < lim; i++) m.legs.add(Leg.decode(buf));
        for (int i = lim; i < n; i++) Leg.decode(buf);
        return m;
    }

    public static final class Leg {
        public BlockPos rack = BlockPos.ZERO;
        public byte kind;
        public Vec3 aim = Vec3.ZERO;
        public long shipId;
        @Nullable
        public BlockPos emitter;
        public byte state;
        public int munitionId;
        public Vec3 munPos = Vec3.ZERO;
        public float etaSec;
        public boolean inRing;
        public float ringR;

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("rx", rack.getX());
            t.putInt("ry", rack.getY());
            t.putInt("rz", rack.getZ());
            t.putByte("k", kind);
            t.putDouble("ax", aim.x);
            t.putDouble("ay", aim.y);
            t.putDouble("az", aim.z);
            t.putLong("sid", shipId);
            if (emitter != null) {
                t.putInt("ex", emitter.getX());
                t.putInt("ey", emitter.getY());
                t.putInt("ez", emitter.getZ());
            }
            t.putByte("st", state == LEG_AIR ? LEG_HIT : state);
            return t;
        }

        public static Leg load(CompoundTag t) {
            Leg l = new Leg();
            l.rack = new BlockPos(t.getInt("rx"), t.getInt("ry"), t.getInt("rz"));
            l.kind = t.getByte("k");
            l.aim = new Vec3(t.getDouble("ax"), t.getDouble("ay"), t.getDouble("az"));
            l.shipId = t.getLong("sid");
            if (t.contains("ex")) l.emitter = new BlockPos(t.getInt("ex"), t.getInt("ey"), t.getInt("ez"));
            l.state = t.getByte("st");
            return l;
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeBlockPos(rack);
            buf.writeByte(kind);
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
            buf.writeBoolean(inRing);
            buf.writeFloat(ringR);
        }

        public static Leg decode(FriendlyByteBuf buf) {
            Leg l = new Leg();
            l.rack = buf.readBlockPos();
            l.kind = buf.readByte();
            l.aim = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            l.shipId = buf.readLong();
            l.state = buf.readByte();
            l.munitionId = buf.readVarInt();
            l.munPos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            l.etaSec = buf.readFloat();
            l.inRing = buf.readBoolean();
            l.ringR = buf.readFloat();
            return l;
        }
    }
}
