package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.ordnance.OrdinanceTelBlockEntity;
import com.yourname.radaraddon.ordnance.OrdinanceTelNestOps;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.ContainerData;

/**
 * 一级 Contraption 上的二级转台 GUI 同步。必须顶层类。
 */
public final class OrdinanceTelNestData implements ContainerData {

	private final OrdinanceTelBlockEntity tel;
	private final BlockPos nestLocal;

	public OrdinanceTelNestData(OrdinanceTelBlockEntity tel, BlockPos nestLocal) {
		this.tel = tel;
		this.nestLocal = nestLocal;
	}

	@Override
	public int get(int index) {
		if (tel == null || nestLocal == null) {
			return 0;
		}
		return switch (index) {
			case OrdinanceTelData.CURRENT -> OrdinanceTelData.enc(OrdinanceTelNestOps.nestCurrent(tel, nestLocal));
			case OrdinanceTelData.TARGET -> OrdinanceTelData.enc(OrdinanceTelNestOps.nestTarget(tel, nestLocal));
			case OrdinanceTelData.SLEW -> Math.round(OrdinanceTelNestOps.nestSlew(tel, nestLocal) * 10.0F);
			case OrdinanceTelData.MIN -> OrdinanceTelData.enc(OrdinanceTelNestOps.nestMin(tel, nestLocal));
			case OrdinanceTelData.MAX -> OrdinanceTelData.enc(OrdinanceTelNestOps.nestMax(tel, nestLocal));
			case OrdinanceTelData.ASSEMBLED -> OrdinanceTelNestOps.nestAssembled(tel, nestLocal) ? 1 : 0;
			// 2 = telescopic boom (PL-011): values are blocks; same slot, so the menu layout / data count are unchanged
			// 3 = boom luff hinge (degrees, labelled as luffing)
			case OrdinanceTelData.YAW_AXIS -> OrdinanceTelNestOps.nestLuff(tel, nestLocal) ? 3
					: OrdinanceTelNestOps.nestBoom(tel, nestLocal) ? 2
					: OrdinanceTelNestOps.nestYawAxis(tel, nestLocal) ? 1 : 0;
			default -> 0;
		};
	}

	@Override
	public void set(int index, int value) {
	}

	@Override
	public int getCount() {
		return OrdinanceTelData.COUNT;
	}
}
