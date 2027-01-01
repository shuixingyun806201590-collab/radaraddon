package com.yourname.radaraddon.company;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MissionSpawnLedger {
    public final UUID missionId, owner;
    public final int x, z;
    public final long start;
    public final List<MissionEntityRecord> records = new ArrayList<>();
    public long retired = -1, lastSync, lastAudit, lastSalvo;
    public boolean photo, failed, cleaned;
    public int cursor;
    public boolean approach, warming;

    public MissionSpawnLedger(UUID missionId, UUID owner, int x, int z, long start) {
        this.missionId = missionId;
        this.owner = owner;
        this.x = x;
        this.z = z;
        this.start = start;
    }

    public void add(String role, double dx, double y, double dz) {
        records.add(new MissionEntityRecord(UUID.randomUUID(), role, new Vec3(x + dx, y, z + dz)));
    }

    public int dead(String prefix) {
        int n = 0;
        for (var r : records) if (r.dead() && r.role.startsWith(prefix)) n++;
        return n;
    }

    public boolean conflicts(int px, int pz) {
        return Math.hypot((double)x - px, (double)z - pz) < 300;
    }

    CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putUUID("mission", missionId);
        t.putUUID("owner", owner);
        t.putInt("x", x); t.putInt("z", z);
        t.putLong("start", start);
        t.putLong("retired", retired);
        t.putLong("salvo", lastSalvo);
        t.putBoolean("photo", photo);
        t.putBoolean("failed", failed);
        t.putBoolean("cleaned", cleaned);
        ListTag a = new ListTag();
        for (var r : records) a.add(r.save());
        t.put("records", a);
        return t;
    }

    static MissionSpawnLedger load(CompoundTag t) {
        MissionSpawnLedger b = new MissionSpawnLedger(t.getUUID("mission"), t.getUUID("owner"),
                t.getInt("x"), t.getInt("z"), t.getLong("start"));
        b.retired = t.getLong("retired");
        b.lastSalvo = t.getLong("salvo");
        b.photo = t.getBoolean("photo");
        b.failed = t.getBoolean("failed");
        b.cleaned = t.getBoolean("cleaned");
        for (Tag entry : t.getList("records", Tag.TAG_COMPOUND)) b.records.add(MissionEntityRecord.load((CompoundTag)entry));
        return b;
    }
}
