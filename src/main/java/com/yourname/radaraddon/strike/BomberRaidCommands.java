package com.yourname.radaraddon.strike;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * {@code /bomberraid spawn} 立刻刷菱形编队（OP）。顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BomberRaidCommands {

	private BomberRaidCommands() {
	}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("bomberraid")
						.executes(ctx -> status(ctx.getSource()))
						.then(Commands.literal("spawn")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> spawn(ctx.getSource())))
						.then(Commands.literal("clear")
								.requires(s -> s.hasPermission(2))
								.executes(ctx -> clear(ctx.getSource())))
		);
	}

	private static int status(CommandSourceStack src) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		src.sendSuccess(() -> Component.literal(BomberRaidOps.statusLine(sl)), false);
		return 1;
	}

	private static int spawn(CommandSourceStack src) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		ServerPlayer who = null;
		try {
			who = src.getPlayerOrException();
		} catch (Throwable ignored) {
		}
		String msg = BomberRaidOps.forceSpawnAhead(sl, who);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static int clear(CommandSourceStack src) {
		ServerLevel sl = overworld(src);
		if (sl == null) {
			src.sendFailure(Component.literal("§c没有主世界"));
			return 0;
		}
		String msg = BomberRaidOps.clear(sl);
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}

	private static ServerLevel overworld(CommandSourceStack src) {
		if (src.getServer() == null) {
			return null;
		}
		ServerLevel sl = src.getServer().overworld();
		if (sl != null) {
			return sl;
		}
		if (src.getLevel() != null && src.getLevel().dimension() == Level.OVERWORLD) {
			return src.getLevel();
		}
		return null;
	}
}
