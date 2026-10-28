package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.util.StringRepresentable;

/**
 * CT-1 汽车轮胎装在车的哪一侧（以车头 FACING 为前）：轮胎朝这一侧伸出，另一侧（内侧）接 Create 传动杆。
 * 方块状态 {@code side}。顶层枚举（常量不带方法体，别处不 switch 本枚举）。
 */
public enum TireSide implements StringRepresentable {
	LEFT("left"),
	RIGHT("right");

	private final String name;

	TireSide(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	public TireSide opposite() {
		return this == LEFT ? RIGHT : LEFT;
	}
}
