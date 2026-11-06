package com.yourname.radaraddon.cannon.lance;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;

/** 挂在 CBC 炮座 BE 上的 FE 能力（新 ForgeCaps 键 radaraddon:light_lance_energy，不改 CBC 自身 NBT）。顶层类。 */
public class LanceEnergyProvider implements ICapabilitySerializable<CompoundTag> {
    final LanceEnergyStorage storage = new LanceEnergyStorage();
    final LazyOptional<IEnergyStorage> lazy = LazyOptional.of(() -> storage);

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
        return cap == ForgeCapabilities.ENERGY ? lazy.cast() : LazyOptional.empty();
    }

    @Override
    public CompoundTag serializeNBT() {
        return storage.save();
    }

    @Override
    public void deserializeNBT(CompoundTag nbt) {
        storage.load(nbt);
    }
}
