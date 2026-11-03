package com.yourname.radaraddon.eventveh;

import net.minecraft.nbt.CompoundTag;

/**
 * PL-010 固定召唤区：维度 + 中心区块，范围 5×5 区块。顶层类。
 */
public final class EventVehZone {

    public boolean set;
    public String dim = "";
    public int cx, cz;

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putBoolean("Set", set);
        t.putString("Dim", dim == null ? "" : dim);
        t.putInt("CX", cx);
        t.putInt("CZ", cz);
        return t;
    }

    public static EventVehZone load(CompoundTag t) {
        EventVehZone z = new EventVehZone();
        if (t == null) return z;
        z.dim = t.getString("Dim");
        z.set = t.getBoolean("Set") && !z.dim.isEmpty() && z.dim.length() <= EventVehRules.MAX_DIM;
        z.cx = t.getInt("CX");
        z.cz = t.getInt("CZ");
        return z;
    }

    public boolean contains(String playerDim, int playerCx, int playerCz) {
        return set && dim.equals(playerDim) && EventVehRules.inFixedZone(cx, cz, playerCx, playerCz);
    }
}
