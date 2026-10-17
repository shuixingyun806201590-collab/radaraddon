package com.yourname.radaraddon.radionet;

import net.minecraft.nbt.CompoundTag;

/** Server-only assignment inside an existing radio call. Heartbeats are never restored. */
public final class RadioJointMember {
    public long ship, acceptedAt, heardAt = -1;
    public String role = "", status = "OFFERED", reason = "";
    public double homeX, homeY, homeZ;
    public int shots, rejected;
    public double protectedDamage = Double.NaN;
    /** Runtime-only delivery fence; reload must not replay an old command or its receipt. */
    public long receiptTick = -1;
    public final java.util.Set<String> receiptIds = new java.util.HashSet<>();
    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("ship", ship); t.putString("role", role); t.putString("status", status);
        t.putString("reason", reason); t.putLong("accepted", acceptedAt);
        t.putDouble("hx", homeX); t.putDouble("hy", homeY); t.putDouble("hz", homeZ);
        t.putInt("shots", shots); t.putInt("rejected", rejected); return t;
    }
    public static RadioJointMember load(CompoundTag t) {
        RadioJointMember m = new RadioJointMember(); m.ship = t.getLong("ship");
        m.role = t.getString("role"); m.status = "REJOIN_REQUIRED"; m.reason = "RELOAD";
        m.acceptedAt = t.getLong("accepted"); m.homeX = t.getDouble("hx");
        m.homeY = t.getDouble("hy"); m.homeZ = t.getDouble("hz");
        m.shots = Math.max(0, t.getInt("shots")); m.rejected = Math.max(0, t.getInt("rejected")); return m;
    }
}
