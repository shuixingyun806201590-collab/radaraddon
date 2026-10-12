package com.yourname.radaraddon.bread.cannon;

import com.yourname.radaraddon.block.entity.MissileFuelerBlockEntity;
import com.yourname.radaraddon.bread.block.entity.FlamelauncherBlockEntity;
import net.minecraftforge.fluids.FluidStack;

/**
 * 喷火燃料识别（喷射器本体罐仍可读）。底座不再挂流体 cap，避免挡住其它 mod 的 CC 火控。
 */
public final class FlameFuel {

	public static final int MB_PER_BURST = 12;
	public static final int TANK_CAP = 8000;

	private FlameFuel() {}

	public static boolean isFuel(FluidStack stack) {
		return MissileFuelerBlockEntity.isFuelFluid(stack);
	}

	public static void pullInto(FlamelauncherBlockEntity be) {
		if (be == null || !(be.getLevel() instanceof net.minecraft.server.level.ServerLevel sl)) {
			return;
		}
		be.pullFromNeighbors(sl);
	}
}
