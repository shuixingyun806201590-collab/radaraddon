package com.yourname.radaraddon.peek;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** {@code /peek <游戏名>} 控制台/OP。顶层类，禁止内部 record。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PeekCamCommands {

	private PeekCamCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("peek")
						.requires(s -> s.hasPermission(2))
						.then(Commands.argument("name", StringArgumentType.greedyString())
								.executes(ctx -> run(ctx.getSource(), StringArgumentType.getString(ctx, "name"))))
		);
	}

	private static int run(CommandSourceStack src, String name) {
		String msg = PeekCamOps.request(src.getServer(), name);
		if (msg.startsWith("§c")) {
			src.sendFailure(Component.literal(msg));
			return 0;
		}
		src.sendSuccess(() -> Component.literal(msg), false);
		return 1;
	}
}
