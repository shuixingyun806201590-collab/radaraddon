package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * Create 座椅等实体停在未加载船坞时，tick 里 {@code getBlockState} 会生成主世界
 * Aquifer（C2ME 下标溢出）。先拦下来，逻辑在 {@link FarCoordEntityGuard}。
 * 织进原版 Level，可以硬引用 radaraddon。不要内部类。
 */
@Mixin(value = Level.class, priority = 2000)
public abstract class MixinLevelGuardEntityTick {

	@Inject(
			method = {
					"guardEntityTick(Ljava/util/function/Consumer;Lnet/minecraft/world/entity/Entity;)V",
					"m_46653_(Ljava/util/function/Consumer;Lnet/minecraft/world/entity/Entity;)V"
			},
			at = @At("HEAD"),
			cancellable = true,
			remap = false,
			require = 0
	)
	private void radaraddon$skipFarOrUnloadedShipyard(Consumer<?> consumer, Entity entity, CallbackInfo ci) {
		if (FarCoordEntityGuard.interceptTick((Level) (Object) this, entity)) {
			ci.cancel();
		}
	}
}
