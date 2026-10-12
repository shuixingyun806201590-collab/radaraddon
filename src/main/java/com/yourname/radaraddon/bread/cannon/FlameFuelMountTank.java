package com.yourname.radaraddon.bread.cannon;

import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;

/** 顶层罐：禁止挂在 {@link FlameFuel} EventBus 内部类上（Forge CNF）。 */
public final class FlameFuelMountTank extends FluidTank {

	public FlameFuelMountTank() {
		super(FlameFuel.TANK_CAP);
	}

	@Override
	public boolean isFluidValid(FluidStack stack) {
		return FlameFuel.isFuel(stack);
	}
}
