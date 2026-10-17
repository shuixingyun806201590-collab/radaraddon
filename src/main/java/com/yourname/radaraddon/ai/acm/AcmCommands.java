package com.yourname.radaraddon.ai.acm;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * OP {@code /radar_acm on|off|status|aggression <0..1>|tier rookie|veteran|ace|mixed}: switches FighterAirPilot's
 * air-to-air between the old paths (off, default) and the ACM brain; tier picks the pilot persona difficulty
 * (default mixed). Stored in {@link AcmSavedData}. Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AcmCommands {

	private AcmCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_acm")
				.requires(s -> s.hasPermission(2))
				.executes(c -> status(c.getSource()))
				.then(Commands.literal("on").executes(c -> set(c.getSource(), true)))
				.then(Commands.literal("off").executes(c -> set(c.getSource(), false)))
				.then(Commands.literal("status").executes(c -> status(c.getSource())))
				.then(Commands.literal("aggression")
						.then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0, 1.0))
								.executes(c -> aggression(c.getSource(), DoubleArgumentType.getDouble(c, "value")))))
				.then(Commands.literal("tier")
						.then(Commands.literal("rookie").executes(c -> tier(c.getSource(), AcmTier.ROOKIE)))
						.then(Commands.literal("veteran").executes(c -> tier(c.getSource(), AcmTier.VETERAN)))
						.then(Commands.literal("ace").executes(c -> tier(c.getSource(), AcmTier.ACE)))
						.then(Commands.literal("mixed").executes(c -> tier(c.getSource(), AcmTier.MIXED)))));
	}

	private static int set(CommandSourceStack src, boolean on) {
		AcmSavedData.get(src.getServer()).setEnabled(on);
		AcmToggle.refresh(src.getServer());
		src.sendSuccess(() -> Component.literal("ACM 空战大脑：" + (on ? "开" : "关")
				+ (on ? "（空空交战改走公平感知 + 包线开火；对地/直升机/轰炸不变）" : "（恢复旧空战逻辑）")), true);
		return 1;
	}

	private static int aggression(CommandSourceStack src, double value) {
		AcmSavedData.get(src.getServer()).setAggression(value);
		AcmToggle.refresh(src.getServer());
		return status(src);
	}

	private static int tier(CommandSourceStack src, int tier) {
		AcmSavedData.get(src.getServer()).setTier(tier);
		AcmToggle.refresh(src.getServer());
		return status(src);
	}

	private static int status(CommandSourceStack src) {
		AcmSavedData data = AcmSavedData.get(src.getServer());
		AcmWez wez = AcmWez.shared();
		String msg = "ACM：" + (data.enabled() ? "开" : "关") + "，激进度 " + data.aggression()
				+ "，难度 " + AcmTier.name(data.tier())
				+ "，包线表 " + (wez.isFallback() ? "内置保守表(资源缺失)" : "wez.json")
				+ "，机动插件 " + (AcmManeuvers.get() == null ? "无" : "已挂");
		src.sendSuccess(() -> Component.literal(msg), false);
		return 1;
	}
}
