package com.yourname.radaraddon.mixin.mapsyncer;

import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.mapsyncer.server.ServerSyncHandlerLogic", remap = false)
public abstract class MixinMapSyncerApplyLimit {

	@Inject(method = "applySpeedLimit", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
	private static void radaraddon$drain(int bytesSent, ServerPlayer player, UUID playerId, CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValue() == null || !cir.getReturnValue()) {
			return;
		}
		if (!radaraddon$writable(player)) {
			cir.setReturnValue(false);
		}
	}

	@Unique
	private static boolean radaraddon$writable(ServerPlayer player) {
		try {
			Method m = Class.forName("com.yourname.radaraddon.mapsyncer.MapSyncerBandwidth", true, radaraddon$cl())
					.getMethod("waitUntilWritable", ServerPlayer.class);
			Object r = m.invoke(null, player);
			return !Boolean.FALSE.equals(r);
		} catch (Throwable t) {
			return true;
		}
	}

	@Unique
	private static ClassLoader radaraddon$cl() {
		try {
			Object inst = net.minecraftforge.fml.ModList.get()
					.getModContainerById("radaraddon")
					.map(net.minecraftforge.fml.ModContainer::getMod)
					.orElse(null);
			if (inst != null) {
				return inst.getClass().getClassLoader();
			}
		} catch (Throwable ignored) {
		}
		return Thread.currentThread().getContextClassLoader();
	}
}
