package com.yourname.radaraddon.block.entity;

import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.templates.FluidTank;

/**
 * 加注机油箱。必须独立顶层类，禁止 {@code MissileFuelerBlockEntity} 匿名 {@code FluidTank}。
 */
public final class MissileFuelerTank extends FluidTank {
	private final MissileFuelerBlockEntity be;

	public MissileFuelerTank(MissileFuelerBlockEntity be) {
		super(MissileFuelerBlockEntity.FLUID_CAP);
		this.be = be;
	}

	@Override
	public boolean isFluidValid(FluidStack stack) {
		return MissileFuelerBlockEntity.isFuelFluid(stack);
	}

	@Override
	protected void onContentsChanged() {
		be.setChanged();
	}
}
