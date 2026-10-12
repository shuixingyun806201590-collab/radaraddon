package com.yourname.radaraddon.bread.cannon;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 顶层 cap：禁止 {@code FlameFuel$MountTankProvider}（EventBus 内部类 CNF）。
 * 已不再挂到火炮底座（会抢走 FLUID_HANDLER，其它 mod 的 CC 火控读不到底座）。
 */
public final class FlameFuelMountTankProvider implements ICapabilitySerializable<CompoundTag> {

	private final FlameFuelMountTank tank = new FlameFuelMountTank();
	private LazyOptional<IFluidHandler> opt = LazyOptional.of(() -> tank);

	@NotNull
	@Override
	public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
		return cap == ForgeCapabilities.FLUID_HANDLER ? opt.cast() : LazyOptional.empty();
	}

	@Override
	public CompoundTag serializeNBT() {
		return tank.writeToNBT(new CompoundTag());
	}

	@Override
	public void deserializeNBT(CompoundTag nbt) {
		if (nbt != null) {
			tank.readFromNBT(nbt);
		}
	}

	public void invalidate() {
		opt.invalidate();
	}
}
