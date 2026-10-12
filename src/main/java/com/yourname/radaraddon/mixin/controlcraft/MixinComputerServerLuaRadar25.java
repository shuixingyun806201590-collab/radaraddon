package com.yourname.radaraddon.mixin.controlcraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 控制学 2.25 {@code fromCode(ctx, code, int, long, long)} 注入 {@code radar}。
 * 仅当 {@code ServerPlantLib} 存在时由 {@link com.yourname.radaraddon.mixin.RadarMixinPlugin} 启用。
 */
@Pseudo
@Mixin(targets = "com.verr1.controlcraft.content.links.computer.ComputerServerLua", remap = false)
public abstract class MixinComputerServerLuaRadar25 {

	private static final ThreadLocal<Object> CTX = new ThreadLocal<>();

	@Inject(
			method = "fromCode(Lcom/verr1/controlcraft/content/links/computer/lua/IComputerServerContext;Ljava/lang/String;IJJ)Lcom/verr1/controlcraft/content/links/computer/ComputerServerLua;",
			at = @At("HEAD"),
			remap = false,
			require = 0)
	private static void radar$ctx5(@Coerce Object ctx, String code, int a, long b, long c, CallbackInfoReturnable<?> cir) {
		CTX.set(ctx);
	}

	@Inject(
			method = "fromCode(Lcom/verr1/controlcraft/content/links/computer/lua/IComputerServerContext;Ljava/lang/String;IJJ)Lcom/verr1/controlcraft/content/links/computer/ComputerServerLua;",
			at = @At("RETURN"),
			remap = false,
			require = 0)
	private static void radar$clear5(@Coerce Object ctx, String code, int a, long b, long c, CallbackInfoReturnable<?> cir) {
		CTX.remove();
	}

	@ModifyArg(
			method = "fromCode(Lcom/verr1/controlcraft/content/links/computer/lua/IComputerServerContext;Ljava/lang/String;IJJ)Lcom/verr1/controlcraft/content/links/computer/ComputerServerLua;",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/controlcraft/foundation/cimulink/core/components/lua/CimulinkLua;loadLuaML(Lorg/luaj/vm2/Globals;)V"),
			remap = false,
			require = 0)
	private static Object radar$libs5(@Coerce Object globals) {
		radar$install(CTX.get(), globals);
		return globals;
	}

	private static void radar$install(Object ctx, Object globals) {
		if (ctx == null || globals == null) return;
		try {
			Class.forName("com.yourname.radaraddon.compat.cc.WsoLuaInstall")
					.getMethod("installServer", Object.class, Object.class)
					.invoke(null, ctx, globals);
		} catch (Throwable ignored) {
		}
	}
}
