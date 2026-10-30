package com.yourname.radaraddon.ai.ship;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * OP {@code /radar_ai ship} (SH-1): the hulls the ship AI sails (the campaign's warships, and SH-3 the hulls with a player's core).
 * <ul>
 * <li>{@code ship}: the hulls flown now</li>
 * <li>{@code ship show <ship>}: mode, target, rounds left, fleet, helm output, recent decisions</li>
 * <li>{@code ship off <ship>}: back to TAOV until {@code ship on <ship>} or restart</li>
 * </ul>
 * Top-level class.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipCommands {
	private ShipCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("radar_ai")
				.requires(s -> s.hasPermission(2))
				.then(Commands.literal("ship")
						.executes(c -> list(c.getSource()))
						.then(Commands.literal("show").then(Commands.argument("ship", LongArgumentType.longArg(1L))
								.executes(c -> show(c.getSource(), LongArgumentType.getLong(c, "ship")))))
						.then(Commands.literal("off").then(Commands.argument("ship", LongArgumentType.longArg(1L))
								.executes(c -> off(c.getSource(), LongArgumentType.getLong(c, "ship")))))
						.then(Commands.literal("on").then(Commands.argument("ship", LongArgumentType.longArg(1L))
								.executes(c -> on(c.getSource(), LongArgumentType.getLong(c, "ship")))))));
	}

	private static void say(CommandSourceStack src, String msg) {
		src.sendSuccess(() -> Component.literal(msg), false);
	}

	private static int list(CommandSourceStack src) {
		List<Long> active = ShipDriver.active();
		say(src, "舰船 AI 在驾驶 " + active.size() + " 艘船（战役舰 + 玩家核心舰）" + (active.isEmpty() ? "" : "：" + active));
		say(src, ShipDepth.stats(src.getLevel())); // PERF2-T: chart probes on the server thread vs the worker
		return active.size();
	}

	private static int show(CommandSourceStack src, long sid) {
		ShipPilot p = ShipDriver.pilot(sid);
		if (p == null) {
			src.sendFailure(Component.literal("船" + sid + " 不由舰船 AI 驾驶（战役舰船，或带玩家 ship_ai_core 的船）"));
			return 0;
		}
		say(src, "船" + sid + "：" + p.describe());
		for (String line : p.recent()) say(src, "  " + line);
		return 1;
	}

	private static int off(CommandSourceStack src, long sid) {
		ShipDriver.off(src.getLevel(), sid);
		say(src, "船" + sid + " 交还 TAOV（重启或 /radar_ai ship on 前不再接管）");
		return 1;
	}

	private static int on(CommandSourceStack src, long sid) {
		say(src, ShipDriver.on(sid) ? "船" + sid + " 可再由舰船 AI 接管（战役下一拍）" : "船" + sid + " 本来就没有关闭");
		return 1;
	}
}
