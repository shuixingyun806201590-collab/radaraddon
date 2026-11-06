package com.yourname.radaraddon.cannon.lance;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraftforge.energy.EnergyStorage;

/** 光矛按炮座记的 FE 缓存（服务端内存、不存档、不作为能力暴露给别的模组）。顶层类。 */
public class LanceEnergyStorage extends EnergyStorage {
    public LanceEnergyStorage() {
        super(LanceTuning.BUFFER_FE, LanceTuning.MAX_RECEIVE_FE, 0);
    }

    /** 光矛内部用：不受 maxExtract=0 限制，一次取够才取。 */
    public boolean takeExact(long amount) {
        if (amount <= 0) return true;
        if (amount > energy) return false;
        energy -= (int) amount;
        return true;
    }

    public int room() {
        return capacity - energy;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("fe", energy);
        return t;
    }

    public void load(Tag tag) {
        if (tag instanceof CompoundTag t) {
            energy = Math.max(0, Math.min(capacity, t.getInt("fe")));
        }
    }
}
