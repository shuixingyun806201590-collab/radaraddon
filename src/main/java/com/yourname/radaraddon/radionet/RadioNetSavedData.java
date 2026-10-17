package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** 每维一份：标记 + 呼叫，约 15 分钟过期。 */
public final class RadioNetSavedData extends SavedData {

    public static final String NAME = "radaraddon_radio_net";
    public static final long TTL_TICKS = 15L * 60L * 20L;
    public static final int MAX_MARKS_PER_PLAYER = 3;
    public static final int MAX_CALLS = 64;

    public int nextCallId = 1;
    public final List<RadioMarkSnap> marks = new ArrayList<>();
    public final List<RadioCallSnap> calls = new ArrayList<>();

    public static RadioNetSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(RadioNetSavedData::load, RadioNetSavedData::new, NAME);
    }

    public static RadioNetSavedData load(CompoundTag tag) {
        RadioNetSavedData d = new RadioNetSavedData();
        d.nextCallId = Math.max(1, tag.getInt("next"));
        ListTag ml = tag.getList("marks", Tag.TAG_COMPOUND);
        for (int i = 0; i < ml.size(); i++) {
            CompoundTag t = ml.getCompound(i);
            RadioMarkSnap m = new RadioMarkSnap();
            m.owner = t.hasUUID("o") ? t.getUUID("o") : new UUID(0, 0);
            m.ownerName = t.getString("n");
            m.iff = t.getInt("i");
            m.code = t.getInt("c");
            m.x = t.getDouble("x");
            m.y = t.getDouble("y");
            m.z = t.getDouble("z");
            m.createdTick = t.getLong("t");
            m.affiliation = t.getByte("af");
            m.function = t.getByte("fn");
            m.source = t.getByte("src");
            d.marks.add(m);
        }
        ListTag cl = tag.getList("calls", Tag.TAG_COMPOUND);
        for (int i = 0; i < cl.size(); i++) {
            CompoundTag t = cl.getCompound(i);
            RadioCallSnap c = new RadioCallSnap();
            c.id = t.getInt("id");
            c.iff = t.getInt("i");
            c.from = t.hasUUID("f") ? t.getUUID("f") : new UUID(0, 0);
            c.fromName = t.getString("fn");
            c.fromCallsign = t.getString("fc");
            c.fromRadio = BlockPos.of(t.getLong("fr"));
            c.toRadio = BlockPos.of(t.getLong("tr"));
            c.toCallsign = t.getString("tc");
            c.mission = t.getInt("m");
            c.phrases = t.getString("p");
            c.remark = t.getString("r");
            c.markCodes = t.getString("mc");
            c.status = t.getInt("s");
            c.createdTick = t.getLong("t");
            c.phase = t.contains("ph") ? t.getInt("ph") : c.status;
            c.mto = t.getString("mto");
            if (t.contains("joint", Tag.TAG_COMPOUND)) c.joint = RadioJointTask.load(t.getCompound("joint"));
            d.calls.add(c);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putInt("next", nextCallId);
        ListTag ml = new ListTag();
        for (RadioMarkSnap m : marks) {
            CompoundTag t = new CompoundTag();
            t.putUUID("o", m.owner == null ? new UUID(0, 0) : m.owner);
            t.putString("n", m.ownerName == null ? "" : m.ownerName);
            t.putInt("i", m.iff);
            t.putInt("c", m.code);
            t.putDouble("x", m.x);
            t.putDouble("y", m.y);
            t.putDouble("z", m.z);
            t.putLong("t", m.createdTick);
            t.putByte("af", m.affiliation);
            t.putByte("fn", m.function);
            t.putByte("src", m.source);
            ml.add(t);
        }
        tag.put("marks", ml);
        ListTag cl = new ListTag();
        for (RadioCallSnap c : calls) {
            CompoundTag t = new CompoundTag();
            t.putInt("id", c.id);
            t.putInt("i", c.iff);
            t.putUUID("f", c.from == null ? new UUID(0, 0) : c.from);
            t.putString("fn", c.fromName == null ? "" : c.fromName);
            t.putString("fc", c.fromCallsign == null ? "" : c.fromCallsign);
            t.putLong("fr", (c.fromRadio == null ? BlockPos.ZERO : c.fromRadio).asLong());
            t.putLong("tr", (c.toRadio == null ? BlockPos.ZERO : c.toRadio).asLong());
            t.putString("tc", c.toCallsign == null ? "" : c.toCallsign);
            t.putInt("m", c.mission);
            t.putString("p", c.phrases == null ? "" : c.phrases);
            t.putString("r", c.remark == null ? "" : c.remark);
            t.putString("mc", c.markCodes == null ? "" : c.markCodes);
            t.putInt("s", c.status);
            t.putLong("t", c.createdTick);
            t.putInt("ph", c.phase);
            t.putString("mto", c.mto == null ? "" : c.mto);
            if (c.joint != null) t.put("joint", c.joint.save());
            cl.add(t);
        }
        tag.put("calls", cl);
        return tag;
    }

    public void prune(long gameTime) {
        boolean dirty = false;
        Iterator<RadioMarkSnap> mi = marks.iterator();
        while (mi.hasNext()) {
            RadioMarkSnap m = mi.next();
            if (gameTime - m.createdTick > TTL_TICKS) {
                mi.remove();
                dirty = true;
            }
        }
        Iterator<RadioCallSnap> ci = calls.iterator();
        while (ci.hasNext()) {
            RadioCallSnap c = ci.next();
            if (gameTime - c.createdTick > TTL_TICKS) {
                ci.remove();
                dirty = true;
            }
        }
        if (dirty) setDirty();
    }
}
