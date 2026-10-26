package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 标准车轮方块实体（VW-0 原型，注册 ID {@code radaraddon:standard_wheel} 不变）。顶层类。
 * <p>
 * VW-1 起与起落架同一规则：不再有座椅 WASD 驾驶；只在顶面接入 Create 转速时驱动，
 * 刹车/转向走红石（见 {@link WheelBlockEntityBase}）。前 40% 轴距内的轮子转向。
 */
public class StandardWheelBlockEntity extends WheelBlockEntityBase {

	public StandardWheelBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.STANDARD_WHEEL_BE.get(), pos, state);
	}

	@Override
	public WheelKind kind() {
		return WheelKind.STANDARD;
	}
}
