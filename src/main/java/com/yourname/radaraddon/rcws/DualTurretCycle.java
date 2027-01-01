package com.yourname.radaraddon.rcws;

import java.util.function.IntPredicate;
import net.minecraft.nbt.CompoundTag;

public final class DualTurretCycle {
    private final int[] cooldown = new int[2];
    private final float[] kick = new float[2];

    public static int selection(int signal) {
        if (signal < 1 || signal > 15) return 0;
        return signal == 15 ? 3 : signal < 8 ? 1 : 2;
    }

    public void advance() {
        for (int i = 0; i < 2; i++) {
            if (cooldown[i] > 0) cooldown[i]--;
            kick[i] = recoil(i, 1);
        }
    }

    public boolean fire(int slot, DualTurretFeed feed, IntPredicate launch) {
        if (cooldown[slot] > 0 || !feed.ready(slot) || !launch.test(slot)) return false;
        feed.consume(slot);
        cooldown[slot] = slot == 0 ? 2 : 5;
        kick(slot);
        return true;
    }

    public void kick(int slot) { kick[slot] = slot == 0 ? .65f : 1.65f; }

    public float recoil(int slot, float partialTick) {
        return Math.max(0, kick[slot] - partialTick * (slot == 0 ? .4f : .38f));
    }

    public void save(CompoundTag t) {
        t.putInt("mgDelay", cooldown[0]);
        t.putInt("glDelay", cooldown[1]);
    }

    public void load(CompoundTag t) {
        cooldown[0] = Math.max(0, Math.min(2, t.getInt("mgDelay")));
        cooldown[1] = Math.max(0, Math.min(5, t.getInt("glDelay")));
    }
}
