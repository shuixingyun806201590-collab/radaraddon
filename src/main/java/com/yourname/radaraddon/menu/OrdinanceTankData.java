package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.ordnance.OrdinanceTankBlockEntity;
import net.minecraft.world.inventory.ContainerData;

/**
 * 油箱 GUI 同步数据。必须独立顶层类：匿名 {@code ContainerData} 会变成
 * {@code OrdinanceTankMenu$1}，开 GUI 被 Forge {@code ModuleClassLoader} CNF。
 */
public final class OrdinanceTankData implements ContainerData {

	private final OrdinanceTankBlockEntity tank;

	public OrdinanceTankData(OrdinanceTankBlockEntity tank) {
		this.tank = tank;
	}

	@Override
	public int get(int index) {
		if (tank == null) {
			return 0;
		}
		if (index == 0) {
			return tank.configured() ? tank.dieselQuota() : 5000;
		}
		if (index == 1) {
			return tank.configured() ? tank.heQuota() : 5000;
		}
		if (index == 2) {
			return tank.dieselFilled();
		}
		if (index == 3) {
			return tank.configured() ? 1 : 0;
		}
		return 0;
	}

	@Override
	public void set(int index, int value) {
	}

	@Override
	public int getCount() {
		return 4;
	}
}
