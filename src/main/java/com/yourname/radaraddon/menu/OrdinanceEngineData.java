package com.yourname.radaraddon.menu;

import com.yourname.radaraddon.ordnance.OrdinanceEngineBlockEntity;
import net.minecraft.world.inventory.ContainerData;

/**
 * 发动机 GUI 同步数据。必须独立顶层类：挂在 {@link OrdinanceEngineMenu} 上的匿名
 * {@code ContainerData} 会变成 {@code OrdinanceEngineMenu$1}，Forge 开 GUI 直接 CNF 崩服。
 */
public final class OrdinanceEngineData implements ContainerData {

	private final OrdinanceEngineBlockEntity eng;

	public OrdinanceEngineData(OrdinanceEngineBlockEntity eng) {
		this.eng = eng;
	}

	@Override
	public int get(int index) {
		if (eng == null) {
			return 0;
		}
		if (index == 0) {
			return Math.round(eng.midAccel() * 100.0F);
		}
		if (index == 1) {
			return Math.round(eng.termAccel() * 100.0F);
		}
		return 0;
	}

	@Override
	public void set(int index, int value) {
	}

	@Override
	public int getCount() {
		return 2;
	}
}
