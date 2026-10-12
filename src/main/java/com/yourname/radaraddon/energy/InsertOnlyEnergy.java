package com.yourname.radaraddon.energy;

import net.minecraftforge.energy.IEnergyStorage;

/**
 * 对外只收不抽。必须独立顶层类，禁止 BE 匿名 {@code IEnergyStorage}。
 */
public final class InsertOnlyEnergy implements IEnergyStorage {
	private final IEnergyStorage inner;

	public InsertOnlyEnergy(IEnergyStorage inner) {
		this.inner = inner;
	}

	@Override
	public int receiveEnergy(int maxReceive, boolean simulate) {
		return inner.receiveEnergy(maxReceive, simulate);
	}

	@Override
	public int extractEnergy(int maxExtract, boolean simulate) {
		return 0;
	}

	@Override
	public int getEnergyStored() {
		return inner.getEnergyStored();
	}

	@Override
	public int getMaxEnergyStored() {
		return inner.getMaxEnergyStored();
	}

	@Override
	public boolean canExtract() {
		return false;
	}

	@Override
	public boolean canReceive() {
		return true;
	}
}
