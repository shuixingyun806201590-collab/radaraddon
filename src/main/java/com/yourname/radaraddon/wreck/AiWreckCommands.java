package com.yourname.radaraddon.wreck;

import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** {@code /aiwreck clear} 与 {@code /残骸清理}。顶层类。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AiWreckCommands {

	private AiWreckCommands() {}

	@SubscribeEvent
	public static void onRegister(RegisterCommandsEvent event) {
		event.getDispatcher().register(
				Commands.literal("aiwreck")
						.requires(s -> s.hasPermission(2))
						.then(Commands.literal("clear").executes(AiWreckCommands::run)));
		event.getDispatcher().register(
				Commands.literal("残骸清理")
						.requires(s -> s.hasPermission(2))
						.executes(AiWreckCommands::run));
	}

	private static int run(CommandContext<CommandSourceStack> ctx) {
		CommandSourceStack src = ctx.getSource();
		String msg = AiWreckOps.clearNow(src.getServer(), src.getLevel(), BlockPos.containing(src.getPosition()));
		src.sendSuccess(() -> Component.literal(msg), true);
		return 1;
	}
}
