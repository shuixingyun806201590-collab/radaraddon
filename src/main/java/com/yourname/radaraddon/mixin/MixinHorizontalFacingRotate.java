package com.yourname.radaraddon.mixin;

import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 有的装饰方块继承了水平朝向，状态定义里却没有 facing。
 * 船坞旋转、VS 组装都会走这里，缺属性时整次操作失败。
 */
@Mixin(HorizontalDirectionalBlock.class)
public abstract class MixinHorizontalFacingRotate {

	@Inject(method = {"rotate", "m_6843_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radar$skipMissingFacing(BlockState state, Rotation rotation, CallbackInfoReturnable<BlockState> cir) {
		if (state != null && !state.hasProperty(HorizontalDirectionalBlock.FACING)) {
			cir.setReturnValue(state);
		}
	}

	@Inject(method = {"mirror", "m_6943_"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radar$skipMissingFacingMirror(BlockState state, Mirror mirror, CallbackInfoReturnable<BlockState> cir) {
		if (state != null && !state.hasProperty(HorizontalDirectionalBlock.FACING)) {
			cir.setReturnValue(state);
		}
	}
}
