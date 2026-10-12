package com.yourname.radaraddon.mixin.controlcraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 控制学 2.24 {@code fromCode(ctx, code)} 在 {@code loadLuaML} 之后注入 {@code radar}。
 * 2.25 的两参重载只转调五参，本 mixin 的 {@code loadLuaML} 注入点为 0（require=0）。
 * 禁止硬引用 radaraddon 游戏类。
 */
@Pseudo
@Mixin(targets = "com.verr1.controlcraft.content.links.computer.ComputerServerLua", remap = false)
public abstract class MixinComputerServerLuaRadar {

	private static final ThreadLocal<Object> CTX = new ThreadLocal<>();

	@Inject(
			method = "fromCode(Lcom/verr1/controlcraft/content/links/computer/lua/IComputerServerContext;Ljava/lang/String;)Lcom/verr1/controlcraft/content/links/computer/ComputerServerLua;",
			at = @At("HEAD"),
			remap = false,
			require = 0)
	private static void radar$ctx2(@Coerce Object ctx, String code, CallbackInfoReturnable<?> cir) {
		CTX.set(ctx);
	}

	@Inject(
			method = "fromCode(Lcom/verr1/controlcraft/content/links/computer/lua/IComputerServerContext;Ljava/lang/String;)Lcom/verr1/controlcraft/content/links/computer/ComputerServerLua;",
			at = @At("RETURN"),
			remap = false,
			require = 0)
	private static void radar$clear2(@Coerce Object ctx, String code, CallbackInfoReturnable<?> cir) {
		CTX.remove();
	}

	@ModifyArg(
			method = "fromCode(Lcom/verr1/controlcraft/content/links/computer/lua/IComputerServerContext;Ljava/lang/String;)Lcom/verr1/controlcraft/content/links/computer/ComputerServerLua;",
			at = @At(
					value = "INVOKE",
					target = "Lcom/verr1/controlcraft/foundation/cimulink/core/components/lua/CimulinkLua;loadLuaML(Lorg/luaj/vm2/Globals;)V"),
			remap = false,
			require = 0)
	private static Object radar$libs2(@Coerce Object globals) {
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
