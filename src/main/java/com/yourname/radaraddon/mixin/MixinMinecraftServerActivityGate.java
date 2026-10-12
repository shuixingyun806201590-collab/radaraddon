package com.yourname.radaraddon.mixin;

import com.yourname.radaraddon.activity.ActivityOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 活动维关闭时从 {@code tickChildren} 的维度列表拿掉，整维不 tick。
 * 织进原版 MinecraftServer，可以硬引用 radaraddon。本工程 Mixin AP 不 remap，双写 official/SRG。
 */
@Mixin(MinecraftServer.class)
public abstract class MixinMinecraftServerActivityGate {

	@Redirect(
			method = "tickChildren(Ljava/util/function/BooleanSupplier;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/server/MinecraftServer;getAllLevels()Ljava/lang/Iterable;",
					remap = false
			),
			remap = false,
			require = 0
	)
	private Iterable<ServerLevel> radaraddon$filterActivityTickOff(MinecraftServer self) {
		return ActivityOps.levelsForTick(self);
	}

	@Redirect(
			method = "m_5703_(Ljava/util/function/BooleanSupplier;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/server/MinecraftServer;m_129785_()Ljava/lang/Iterable;",
					remap = false
			),
			remap = false,
			require = 0
	)
	private Iterable<ServerLevel> radaraddon$filterActivityTickSrg(MinecraftServer self) {
		return ActivityOps.levelsForTick(self);
	}
}
