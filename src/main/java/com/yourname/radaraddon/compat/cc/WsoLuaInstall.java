package com.yourname.radaraddon.compat.cc;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * 控制学电脑服务端 Lua 入口（由 mixin 反射调用，mixin 目标类不硬引用本类）。
 *
 * <pre>
 * -- server（vscontrolcraft:computer）
 * Network.set("wso", radar.snapshot())
 * -- client
 * local wso = Network.peek("wso")
 * -- 再用 RenderLib.drawText / drawRect 画武器官 HUD
 * </pre>
 */
public final class WsoLuaInstall {

	private WsoLuaInstall() {}

	public static void installServer(Object context, Object globals) {
		if (globals == null) return;
		WsoQuery q = queryOf(context);
		if (q == null) return;
		try {
			Class.forName("com.yourname.radaraddon.compat.cc.WsoRadarLib")
					.getMethod("install", WsoQuery.class, Object.class)
					.invoke(null, q, globals);
		} catch (Throwable t) {
			RadarAddonMod.LOGGER.warn("[radaraddon] controlcraft radar lib skipped: {}", t.toString());
		}
	}

	static WsoQuery queryOf(Object context) {
		if (context == null) return null;
		Level level = null;
		BlockPos pos = null;
		if (context instanceof BlockEntity be) {
			level = be.getLevel();
			pos = be.getBlockPos();
		} else {
			pos = invokePos(context);
			level = invokeLevel(context);
		}
		return WsoQuery.of(level, pos);
	}

	private static BlockPos invokePos(Object context) {
		try {
			Object v = context.getClass().getMethod("getBlockPos").invoke(context);
			if (v instanceof BlockPos p) return p;
		} catch (Throwable ignored) {
		}
		try {
			Object v = context.getClass().getMethod("m_58899_").invoke(context);
			if (v instanceof BlockPos p) return p;
		} catch (Throwable ignored) {
		}
		return null;
	}

	private static Level invokeLevel(Object context) {
		try {
			Object v = context.getClass().getMethod("getLevel").invoke(context);
			if (v instanceof Level l) return l;
		} catch (Throwable ignored) {
		}
		try {
			Object v = context.getClass().getMethod("m_58904_").invoke(context);
			if (v instanceof Level l) return l;
		} catch (Throwable ignored) {
		}
		return null;
	}
}
