package com.yourname.radaraddon.vehicle.wheel;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 起落架方块实体（VW-1，新 ID {@code radaraddon:landing_gear}，前/主/尾三种方块共用）。顶层类。
 * <p>
 * 物理与控制见 {@link WheelBlockEntityBase}；外观是 GeckoLib 模型，骨骼全部由代码按状态驱动
 * （收放、舱门、减震压缩、轮子滚转、前轮转向），见 {@code client.LandingGearRenderer}。
 */
public class LandingGearBlockEntity extends WheelBlockEntityBase implements GeoBlockEntity {
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final WheelKind kind;

	public LandingGearBlockEntity(BlockPos pos, BlockState state) {
		super(RadarAddonMod.LANDING_GEAR_BE.get(), pos, state);
		this.kind = state.getBlock() instanceof LandingGearBlock gear ? gear.kind() : WheelKind.MAIN_GEAR;
	}

	@Override
	public WheelKind kind() {
		return kind;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		// 无关键帧动画：骨骼由渲染器按实时状态驱动
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	/** 渲染剔除框：加长 3 格 + 行程向下伸，重型短舱前后各伸 2.5 格。 */
	@Override
	public net.minecraft.world.phys.AABB getRenderBoundingBox() {
		BlockPos p = getBlockPos();
		return new net.minecraft.world.phys.AABB(p.getX() - 3, p.getY() - 6, p.getZ() - 3, p.getX() + 4, p.getY() + 2, p.getZ() + 4);
	}
}
