package com.yourname.radaraddon.mixin.cbc;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.yourname.radaraddon.cannon.naval.NavalCannonJoin;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import rbasamoyai.createbigcannons.cannons.CannonBehavior;

/**
 * 螺闩开合、焊枪、{@code onPlace} 都会 {@code setConnectedFace(true)}。
 * 巨炮对面是非法闩时直接取消，避免 CBC 钢速射闩接到身管上。
 */
@Mixin(value = CannonBehavior.class, remap = false)
public abstract class MixinCannonBehaviorNavalJoin {

	@Inject(method = "setConnectedFace", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$navalJoin(Direction face, boolean isConnected, CallbackInfo ci) {
		if (!radaraddon$illegalNavalJoin(face, isConnected)) {
			return;
		}
		ci.cancel();
	}

	@Inject(method = "setWelded", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void radaraddon$navalWeld(Direction face, boolean welded, CallbackInfo ci) {
		if (!radaraddon$illegalNavalJoin(face, welded)) {
			return;
		}
		ci.cancel();
	}

	@Unique
	private boolean radaraddon$illegalNavalJoin(Direction face, boolean joining) {
		if (!joining || face == null) {
			return false;
		}
		CannonBehavior self = (CannonBehavior) (Object) this;
		SmartBlockEntity be = self.blockEntity;
		if (be == null) {
			return false;
		}
		Level level = be.getLevel();
		if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
			return false;
		}
		try {
			return !NavalCannonJoin.allows(
					be.getBlockState().getBlock(),
					level.getBlockState(be.getBlockPos().relative(face)).getBlock());
		} catch (Throwable ignored) {
			return false;
		}
	}
}
