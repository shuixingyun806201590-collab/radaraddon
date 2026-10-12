package com.yourname.radaraddon.ops;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * OP {@code /clearshells} / {@code /清炮弹}。顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClearCbcShellsCommands {

	private ClearCbcShellsCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		var tree = Commands.literal("clearshells")
				.requires(s -> s.hasPermission(2))
				.executes(ctx -> run(ctx.getSource()));
		event.getDispatcher().register(tree);
		event.getDispatcher().register(
				Commands.literal("清炮弹")
						.requires(s -> s.hasPermission(2))
						.executes(ctx -> run(ctx.getSource())));
	}

	private static int run(CommandSourceStack src) {
		String msg = ClearCbcShellsOps.run(src.getServer());
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}
}
