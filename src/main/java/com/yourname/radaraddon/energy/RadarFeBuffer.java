package com.yourname.radaraddon.energy;

import net.minecraft.util.Mth;
import net.minecraftforge.energy.EnergyStorage;

/**
 * 可回写能量缓冲。必须独立顶层类：挂在 BE 上的 {@code FeBuffer} 匿名子类会 CNF。
 */
public final class RadarFeBuffer extends EnergyStorage {
	private final Runnable onChange;

	public RadarFeBuffer(int capacity, int maxReceive, int maxExtract, Runnable onChange) {
		super(capacity, maxReceive, maxExtract);
		this.onChange = onChange;
	}

	public void setStored(int v) {
		this.energy = Mth.clamp(v, 0, capacity);
	}

	@Override
	public int receiveEnergy(int maxReceive, boolean simulate) {
		int n = super.receiveEnergy(maxReceive, simulate);
		if (n > 0 && !simulate && onChange != null) {
			onChange.run();
		}
		return n;
	}
}
