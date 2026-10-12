package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.activity.ActivityOps;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/**
 * {@link MixinMinecraftServerActivityGate} 没织上时的兜底：活动维关闭则跳过 {@code ServerLevel.tick}。
 */
@Mixin(ServerLevel.class)
public abstract class MixinServerLevelActivityGate {

	@Inject(
			method = {
					"tick(Ljava/util/function/BooleanSupplier;)V",
					"m_8793_(Ljava/util/function/BooleanSupplier;)V"
			},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$skipDisabledActivity(BooleanSupplier haveTime, CallbackInfo ci) {
		if (ActivityOps.shouldSkipTick((ServerLevel) (Object) this)) {
			ci.cancel();
		}
	}
}
