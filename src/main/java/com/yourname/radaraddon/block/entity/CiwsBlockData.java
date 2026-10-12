package com.yourname.radaraddon.block.entity;

import net.minecraft.world.inventory.ContainerData;

/**
 * 近防炮 GUI 同步槽。必须独立顶层类，禁止 {@code CiwsBlockEntity} 匿名 {@code ContainerData}。
 */
public final class CiwsBlockData implements ContainerData {
	private final CiwsBlockEntity be;

	public CiwsBlockData(CiwsBlockEntity be) {
		this.be = be;
	}

	@Override
	public int get(int index) {
		return be.dataGet(index);
	}

	@Override
	public void set(int index, int value) {
		be.dataSet(index, value);
	}

	@Override
	public int getCount() {
		return CiwsBlockEntity.DATA_COUNT;
	}
}
