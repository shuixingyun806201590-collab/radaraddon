package com.yourname.radaraddon.company;

import com.yourname.radaraddon.company.strike.StrikeContractData;
import net.minecraft.nbt.CompoundTag;

import java.util.UUID;

/** Personal, bounded display data. Server actor state is never sent in the hall snapshot. */
public final class DailyMission {
    public final UUID id;
    public final DailyMissionKind kind;
    public UUID acceptedBy;
    public int x, z, radius, endX, endZ, movingX, movingZ, cheque, rp, limitTicks, loaded, total, mask;
    public long deadline;
    public boolean ready, complete, closed, firstCueShown, vehicleCueShown;
    public String region = "", progress = "";
    public int[] marks = new int[0];
    public StrikeContractData strike;

    public DailyMission(UUID id, DailyMissionKind kind, int x, int z) {
        this.id = id;
        this.kind = kind;
        this.x = movingX = x;
        this.z = movingZ = z;
        endX = x + 1200;
        endZ = z;
        radius = kind.radius;
        cheque = kind.cheque;
        rp = kind.rp;
        limitTicks = 36000;
        total = 49;
    }

    CompoundTag save(boolean photo) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", id);
        t.putString("kind", kind.name());
        if (acceptedBy != null) t.putUUID("owner", acceptedBy);
        t.putIntArray("params", new int[]{x,z,radius,endX,endZ,movingX,movingZ,cheque,rp,limitTicks,loaded,total,mask});
        t.putLong("until", deadline);
        t.putBoolean("ready", ready);
        t.putBoolean("complete", complete);
        t.putBoolean("closed", closed);
        t.putBoolean("cue", firstCueShown);
        t.putBoolean("vehicle", vehicleCueShown);
        t.putString("region", region);
        t.putString("progress", progress);
        t.putIntArray("marks", marks);
        if (strike != null) {
            CompoundTag s = strike.save();
            if (!photo) s.remove("photo");
            t.put("strike", s);
        }
        return t;
    }

    static DailyMission load(CompoundTag t) {
        if (t == null || !t.hasUUID("id")) return null;
        int[] a = t.getIntArray("params");
        if (a.length < 13) return null;
        DailyMissionKind kind;
        try { kind = DailyMissionKind.valueOf(t.getString("kind")); }
        catch (IllegalArgumentException invalid) { return null; }
        DailyMission m = new DailyMission(t.getUUID("id"), kind, a[0], a[1]);
        if (t.hasUUID("owner")) m.acceptedBy = t.getUUID("owner");
        m.radius=a[2]; m.endX=a[3]; m.endZ=a[4]; m.movingX=a[5]; m.movingZ=a[6];
        m.cheque=a[7]; m.rp=a[8]; m.limitTicks=a[9]; m.loaded=a[10]; m.total=a[11]; m.mask=a[12];
        m.deadline = t.getLong("until");
        m.ready = t.getBoolean("ready");
        m.complete = t.getBoolean("complete");
        m.closed = t.getBoolean("closed");
        m.firstCueShown = t.getBoolean("cue");
        m.vehicleCueShown = t.getBoolean("vehicle");
        m.region = t.getString("region");
        m.progress = t.getString("progress");
        m.marks = t.getIntArray("marks");
        if (t.contains("strike")) m.strike = StrikeContractData.load(t.getCompound("strike"));
        return m;
    }
}
